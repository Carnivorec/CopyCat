use std::collections::HashMap;
use std::time::{Duration, Instant};

use copycat_crypto::{DeviceId, random};
use copycat_proto::app::{self, AppMessage, app_message::Body as A};
use copycat_proto::relay::{self, client_message::Body as C};
use tracing::info;

use super::files::CHUNK;
use super::flow::{Flow, Stamp};
use super::{Actor, CAP_SPEED};
use crate::{CoreError, NodeEvent, Result, SpeedInfo, SpeedPhase, SpeedTarget};

const PINGS: usize = 5;
const WARMUP: Duration = Duration::from_secs(1);
const MEASURE: Duration = Duration::from_secs(5);
const SILENCE: Duration = Duration::from_secs(5);
const PULL_WAIT: Duration = Duration::from_secs(3);
const TICK: Duration = Duration::from_millis(100);
const REPORT_EVERY: Duration = Duration::from_millis(250);
const SERVE_MAX: Duration = Duration::from_secs(12);
const SERVE_FOR: Duration = Duration::from_millis(7500);
const RELAY_FLOOR: u64 = 2 * 1024 * 1024;
const RELAY_CAP: u64 = 8 * 1024 * 1024;
const FRAME_MIN: u64 = 64 * 1024;
const FRAME_SPAN: f64 = 0.05;
const PING_TAG: u64 = 0x5eed << 48;

#[derive(Default)]
pub(super) struct Speed {
    test: Option<Test>,
    serve: Option<Serve>,
    pub(super) wake: Option<Instant>,
}

#[derive(Clone, Copy, PartialEq, Eq, Debug)]
enum Phase {
    Ping,
    Up,
    Down,
}

struct Test {
    id: [u8; 16],
    target: SpeedTarget,
    lan: bool,
    phase: Phase,
    phase_at: Instant,
    rtts: Vec<Duration>,
    ping: Option<(u64, Instant)>,
    seq: u64,
    inflight: HashMap<u64, (u64, Stamp)>,
    flow: Option<Flow>,
    first: Option<Instant>,
    counted: u64,
    total: u64,
    last_rx: Instant,
    sample: (Instant, u64),
    rate: f64,
    reported: Instant,
    latency: Option<Duration>,
    up: Option<u64>,
    down: Option<u64>,
    note: Option<String>,
}

impl Test {
    fn new(id: [u8; 16], target: SpeedTarget, lan: bool, flow: Option<Flow>) -> Self {
        let now = Instant::now();
        Self {
            id,
            target,
            lan,
            phase: Phase::Ping,
            phase_at: now,
            rtts: Vec::new(),
            ping: None,
            seq: 0,
            inflight: HashMap::new(),
            flow,
            first: None,
            counted: 0,
            total: 0,
            last_rx: now,
            sample: (now, 0),
            rate: 0.0,
            reported: now - REPORT_EVERY,
            latency: None,
            up: None,
            down: None,
            note: None,
        }
    }

    fn peer(&self) -> Option<DeviceId> {
        match self.target {
            SpeedTarget::Device(p) => Some(p),
            SpeedTarget::Relay => None,
        }
    }

    fn next_seq(&mut self) -> u64 {
        self.seq += 1;
        self.seq
    }

    fn measure_from(&self) -> Option<Instant> {
        match self.phase {
            Phase::Ping => None,
            Phase::Up => Some(self.phase_at + WARMUP),
            Phase::Down => self.first.map(|t| t + WARMUP),
        }
    }

    fn sending(&self, now: Instant) -> bool {
        match self.phase {
            Phase::Ping => false,
            Phase::Up => now < self.phase_at + WARMUP + MEASURE,
            Phase::Down => self.peer().is_none() && self.measure_from().is_none_or(|m| now < m + MEASURE),
        }
    }

    fn count(&mut self, len: u64, now: Instant) {
        self.last_rx = now;
        if self.first.is_none() {
            self.first = Some(now);
        }
        self.total += len;
        if let Some(m) = self.measure_from()
            && now >= m
            && now <= m + MEASURE
        {
            self.counted += len;
        }
    }

    fn enter(&mut self, phase: Phase, now: Instant) {
        self.phase = phase;
        self.phase_at = now;
        self.inflight.clear();
        self.first = None;
        self.counted = 0;
        self.total = 0;
        self.last_rx = now;
        self.sample = (now, 0);
        self.rate = 0.0;
    }

    fn progress(&self, now: Instant) -> f32 {
        let span = (WARMUP + MEASURE).as_secs_f32();
        let frac = |from: Instant| (now.saturating_duration_since(from).as_secs_f32() / span).min(1.0);
        match self.phase {
            Phase::Ping => 0.05 * self.rtts.len() as f32 / PINGS as f32,
            Phase::Up => 0.05 + 0.475 * frac(self.phase_at),
            Phase::Down => 0.525 + 0.475 * self.first.map_or(0.0, frac),
        }
    }

    fn info(&self, phase: SpeedPhase, now: Instant) -> SpeedInfo {
        let progress = if phase == SpeedPhase::Done { 1.0 } else { self.progress(now) };
        SpeedInfo {
            target: self.target,
            phase,
            lan: self.lan,
            latency: self.latency,
            up: self.up,
            down: self.down,
            rate: self.rate as u64,
            progress,
            note: self.note.clone(),
        }
    }
}

struct Serve {
    peer: DeviceId,
    id: [u8; 16],
    until: Instant,
    seq: u64,
    inflight: HashMap<u64, (u64, Stamp, bool)>,
}

fn test_id(raw: &[u8]) -> Option<[u8; 16]> {
    raw.try_into().ok()
}

fn probe_addr(seq: u64) -> Vec<u8> {
    let mut to = relay::SPEED_PROBE_PREFIX.to_vec();
    to.extend_from_slice(&(seq as u32).to_be_bytes());
    to
}

fn median(v: &mut [Duration]) -> Option<Duration> {
    v.sort();
    v.get(v.len() / 2).copied()
}

fn frame_size(rate: f64, max: u64) -> u64 {
    ((rate * FRAME_SPAN) as u64).clamp(FRAME_MIN, max)
}

fn rate_of(bytes: u64) -> u64 {
    (bytes as f64 / MEASURE.as_secs_f64()) as u64
}

impl Actor {
    pub(super) async fn start_speed_test(&mut self, target: SpeedTarget) -> Result<()> {
        let lan = match target {
            SpeedTarget::Relay => {
                if self.relay.is_none() {
                    return Err(CoreError::InvalidState("没有连上中转服务器"));
                }
                false
            }
            SpeedTarget::Device(peer) => {
                self.check_target(peer)?;
                if !self.peer_up(&peer) {
                    return Err(CoreError::InvalidState("对方不在线"));
                }
                if !self.peer_has(&peer, CAP_SPEED) {
                    return Err(CoreError::InvalidState("对方的 CopyCat 版本较旧，不支持测速"));
                }
                if self.speed.serve.as_ref().is_some_and(|s| s.peer == peer && Instant::now() < s.until) {
                    return Err(CoreError::InvalidState("对方正在和本机测速，请稍后再试"));
                }
                self.lan_up(&peer)
            }
        };
        self.stop_speed_test(SpeedPhase::Cancelled).await;
        let flow = matches!(target, SpeedTarget::Relay).then(|| Flow::new(RELAY_FLOOR, RELAY_CAP, Instant::now()));
        info!(?target, lan, "开始测速");
        self.speed.test = Some(Test::new(random::bytes::<16>()?, target, lan, flow));
        self.speed_ping().await;
        self.speed_report(true).await;
        self.speed_schedule();
        Ok(())
    }

    pub(super) async fn cancel_speed_test(&mut self) {
        self.stop_speed_test(SpeedPhase::Cancelled).await;
        self.speed_schedule();
    }

    async fn stop_speed_test(&mut self, phase: SpeedPhase) {
        let Some(t) = self.speed.test.take() else { return };
        if let (Some(peer), Phase::Down) = (t.peer(), t.phase) {
            let end = AppMessage::new(A::SpeedEnd(app::SpeedEnd { test_id: t.id.to_vec(), reason: String::new() }));
            self.send_app(peer, end).await;
        }
        match &phase {
            SpeedPhase::Failed(e) => info!(target = ?t.target, error = %e, "测速失败"),
            SpeedPhase::Done => info!(target = ?t.target, latency = ?t.latency, up = t.up, down = t.down, "测速完成"),
            _ => {}
        }
        self.emit(NodeEvent::Speed(t.info(phase, Instant::now()))).await;
    }

    async fn speed_fail(&mut self, reason: &str) {
        self.stop_speed_test(SpeedPhase::Failed(reason.to_owned())).await;
    }

    pub(super) fn speed_inflight(&self, peer: &DeviceId) -> u64 {
        let test = self
            .speed
            .test
            .as_ref()
            .filter(|t| t.peer() == Some(*peer))
            .map_or(0, |t| t.inflight.values().map(|f| f.0).sum());
        let serve =
            self.speed.serve.as_ref().filter(|s| s.peer == *peer).map_or(0, |s| s.inflight.values().map(|f| f.0).sum());
        test + serve
    }

    fn speed_schedule(&mut self) {
        let busy = self.speed.test.is_some() || self.speed.serve.is_some();
        self.speed.wake = busy.then(|| Instant::now() + TICK);
    }

    async fn speed_report(&mut self, force: bool) {
        let now = Instant::now();
        let Some(t) = self.speed.test.as_mut() else { return };
        if !force && now.duration_since(t.reported) < REPORT_EVERY {
            return;
        }
        let dt = now.duration_since(t.sample.0).as_secs_f64();
        if dt > 0.0 && t.phase != Phase::Ping {
            let inst = t.total.saturating_sub(t.sample.1) as f64 / dt;
            t.rate = if t.rate == 0.0 { inst } else { 0.5 * t.rate + 0.5 * inst };
        }
        t.sample = (now, t.total);
        t.reported = now;
        let phase = match t.phase {
            Phase::Ping => SpeedPhase::Latency,
            Phase::Up => SpeedPhase::Upload,
            Phase::Down => SpeedPhase::Download,
        };
        let info = t.info(phase, now);
        self.emit(NodeEvent::Speed(info)).await;
    }

    pub(super) async fn speed_tick(&mut self) {
        let now = Instant::now();
        if let Some(s) = &self.speed.serve
            && (now >= s.until + SILENCE || (now >= s.until && s.inflight.is_empty()) || !self.peer_up(&s.peer))
        {
            self.speed.serve = None;
        }
        self.speed_serve_pump().await;
        if let Some(t) = &self.speed.test {
            if let Some(reason) = self.speed_broken(t) {
                self.speed_fail(reason).await;
            } else if now.duration_since(t.last_rx) > SILENCE && !(t.phase == Phase::Down && t.peer().is_none()) {
                let reason = if t.peer().is_some() { "对方没有回应" } else { "中转服务器没有回应" };
                self.speed_fail(reason).await;
            } else {
                self.speed_advance(now).await;
            }
        }
        self.speed_report(false).await;
        self.speed_schedule();
    }

    fn speed_broken(&self, t: &Test) -> Option<&'static str> {
        match t.target {
            SpeedTarget::Relay if self.relay.is_none() => Some("与中转服务器的连接断开了"),
            SpeedTarget::Device(p) if !self.peer_up(&p) => Some("对方已离线"),
            SpeedTarget::Device(p) if self.lan_up(&p) != t.lan => Some("测速期间线路发生了变化，请重试"),
            _ => None,
        }
    }

    async fn speed_advance(&mut self, now: Instant) {
        let Some(t) = self.speed.test.as_mut() else { return };
        let ended = t.measure_from().is_some_and(|m| now >= m + MEASURE);
        match t.phase {
            Phase::Ping => {}
            Phase::Up if ended => {
                t.up = Some(rate_of(t.counted));
                t.enter(Phase::Down, now);
                if let Some(peer) = t.peer() {
                    let req = AppMessage::new(A::SpeedRequest(app::SpeedRequest {
                        test_id: t.id.to_vec(),
                        millis: SERVE_FOR.as_millis() as u32,
                    }));
                    self.send_app(peer, req).await;
                }
                self.speed_report(true).await;
            }
            Phase::Down if ended => {
                t.down = Some(rate_of(t.counted));
                return self.stop_speed_test(SpeedPhase::Done).await;
            }
            Phase::Down if t.peer().is_none() && t.first.is_none() && now.duration_since(t.phase_at) > PULL_WAIT => {
                t.note = Some("中转服务器版本较旧，升级后才能测下载速度".to_owned());
                return self.stop_speed_test(SpeedPhase::Done).await;
            }
            Phase::Down if t.peer().is_some() && t.first.is_none() && now.duration_since(t.phase_at) > SILENCE => {
                return self.speed_fail("对方没有发来测速数据").await;
            }
            Phase::Up | Phase::Down => {}
        }
        self.speed_pump().await;
    }

    async fn speed_ping(&mut self) {
        let now = Instant::now();
        let Some(t) = self.speed.test.as_mut() else { return };
        if t.rtts.len() >= PINGS {
            t.latency = median(&mut t.rtts);
            t.ping = None;
            t.enter(Phase::Up, now);
            self.speed_report(true).await;
            return self.speed_pump().await;
        }
        let seq = t.next_seq();
        t.ping = Some((seq, now));
        let (id, target) = (t.id, t.target);
        match target {
            SpeedTarget::Device(peer) => {
                let m = AppMessage::new(A::SpeedData(app::SpeedData { test_id: id.to_vec(), seq, data: Vec::new() }));
                self.send_app(peer, m).await;
            }
            SpeedTarget::Relay => {
                if let Some(r) = self.relay.clone() {
                    let _ = r.send(C::Ping(relay::Ping { nonce: PING_TAG | seq })).await;
                }
            }
        }
    }

    async fn speed_pong(&mut self, seq: u64) {
        let now = Instant::now();
        let Some(t) = self.speed.test.as_mut().filter(|t| t.phase == Phase::Ping) else { return };
        let Some((_, at)) = t.ping.filter(|p| p.0 == seq) else { return };
        t.last_rx = now;
        t.rtts.push(now.duration_since(at));
        self.speed_ping().await;
        self.speed_report(false).await;
    }

    async fn speed_pump(&mut self) {
        let now = Instant::now();
        let Some(t) = self.speed.test.as_ref() else { return };
        if !t.sending(now) {
            return;
        }
        match t.target {
            SpeedTarget::Device(peer) => {
                let lan = t.lan;
                loop {
                    let flow = self.flow(peer, lan);
                    let (window, len) = (flow.window(), frame_size(flow.rate(), u64::from(CHUNK)));
                    let inflight = self.inflight_to(&peer);
                    if inflight > 0 && inflight + len > window {
                        break;
                    }
                    let stamp = self.flow(peer, lan).stamp(now);
                    let Some(t) = self.speed.test.as_mut() else { return };
                    let seq = t.next_seq();
                    t.inflight.insert(seq, (len, stamp));
                    let data = vec![0u8; len as usize];
                    let m = AppMessage::new(A::SpeedData(app::SpeedData { test_id: t.id.to_vec(), seq, data }));
                    self.send_app(peer, m).await;
                }
            }
            SpeedTarget::Relay => {
                let Some(r) = self.relay.clone() else { return };
                loop {
                    let Some(t) = self.speed.test.as_mut() else { return };
                    let flow = t.flow.as_mut().expect("中转测速必有窗口估计");
                    let inflight: u64 = t.inflight.values().map(|f| f.0).sum();
                    let len = frame_size(flow.rate(), u64::from(relay::SPEED_MAX));
                    if inflight > 0 && inflight + len > flow.window() {
                        break;
                    }
                    let stamp = flow.stamp(now);
                    let seq = t.next_seq();
                    t.inflight.insert(seq, (len, stamp));
                    let msg = match t.phase {
                        Phase::Up => C::Send(relay::Send { to: probe_addr(seq), payload: vec![0u8; len as usize] }),
                        _ => C::SpeedPull(relay::SpeedPull { seq, size: len as u32 }),
                    };
                    if r.send(msg).await.is_err() {
                        return;
                    }
                }
            }
        }
    }

    async fn speed_acked(&mut self, seq: u64, len: Option<u64>) {
        let now = Instant::now();
        let Some(t) = self.speed.test.as_mut() else { return };
        let Some((sent, stamp)) = t.inflight.remove(&seq) else { return };
        let len = len.unwrap_or(sent);
        t.count(len, now);
        match t.target {
            SpeedTarget::Relay => {
                if let Some(f) = t.flow.as_mut() {
                    f.on_ack(len, stamp, now);
                }
            }
            SpeedTarget::Device(peer) => {
                let lan = t.lan;
                self.flow(peer, lan).on_ack(len, stamp, now);
            }
        }
        self.speed_pump().await;
        self.speed_report(false).await;
    }

    pub(super) async fn on_speed_relay(&mut self, ev: &copycat_transport::relay_client::RelayEvent) -> bool {
        use copycat_transport::relay_client::RelayEvent as E;
        let relay_test = self.speed.test.as_ref().is_some_and(|t| t.target == SpeedTarget::Relay);
        match ev {
            E::Pong(n) if n & PING_TAG == PING_TAG => {
                if relay_test {
                    self.speed_pong(n & !PING_TAG).await;
                }
                true
            }
            E::SpeedData { seq, len } => {
                if relay_test {
                    self.speed_acked(*seq, Some(*len as u64)).await;
                }
                true
            }
            E::Error { code: relay::error_code::PEER_OFFLINE, context, .. }
                if context.starts_with(relay::SPEED_PROBE_PREFIX) =>
            {
                if relay_test && let Ok(seq) = <[u8; 4]>::try_from(&context[relay::SPEED_PROBE_PREFIX.len()..]) {
                    self.speed_acked(u64::from(u32::from_be_bytes(seq)), None).await;
                }
                true
            }
            _ => false,
        }
    }

    pub(super) async fn on_speed_msg(&mut self, peer: DeviceId, body: A) {
        match body {
            A::SpeedData(d) => {
                let Some(id) = test_id(&d.test_id) else { return };
                let now = Instant::now();
                if let Some(t) = self.speed.test.as_mut().filter(|t| t.id == id && t.peer() == Some(peer))
                    && t.phase == Phase::Down
                {
                    t.count(d.data.len() as u64, now);
                }
                let ack = AppMessage::new(A::SpeedAck(app::SpeedAck { test_id: d.test_id, seq: d.seq }));
                self.send_app(peer, ack).await;
                self.speed_report(false).await;
            }
            A::SpeedAck(a) => {
                let Some(id) = test_id(&a.test_id) else { return };
                if let Some(s) = self.speed.serve.as_mut().filter(|s| s.id == id && s.peer == peer) {
                    if let Some((len, stamp, lan)) = s.inflight.remove(&a.seq) {
                        self.flow(peer, lan).on_ack(len, stamp, Instant::now());
                    }
                    return self.speed_serve_pump().await;
                }
                let Some(t) = self.speed.test.as_ref().filter(|t| t.id == id && t.peer() == Some(peer)) else {
                    return;
                };
                if t.phase == Phase::Ping {
                    self.speed_pong(a.seq).await;
                } else {
                    self.speed_acked(a.seq, None).await;
                }
            }
            A::SpeedRequest(r) => {
                let Some(id) = test_id(&r.test_id) else { return };
                let now = Instant::now();
                let busy = if self.speed.test.as_ref().is_some_and(|t| t.peer() == Some(peer)) {
                    Some("对方也在和本机测速，请稍后再试")
                } else if self.speed.serve.as_ref().is_some_and(|s| s.peer != peer && now < s.until) {
                    Some("对方正在为其他设备测速，请稍后再试")
                } else {
                    None
                };
                if let Some(reason) = busy {
                    let end =
                        AppMessage::new(A::SpeedEnd(app::SpeedEnd { test_id: r.test_id, reason: reason.to_owned() }));
                    return self.send_app(peer, end).await;
                }
                let span = Duration::from_millis(u64::from(r.millis)).min(SERVE_MAX);
                info!(peer = %peer.short(), "为对方的下载测速发送数据");
                self.speed.serve = Some(Serve { peer, id, until: now + span, seq: 0, inflight: HashMap::new() });
                self.speed_serve_pump().await;
                self.speed_schedule();
            }
            A::SpeedEnd(e) => {
                let Some(id) = test_id(&e.test_id) else { return };
                if self.speed.serve.as_ref().is_some_and(|s| s.id == id && s.peer == peer) {
                    self.speed.serve = None;
                }
                if self.speed.test.as_ref().is_some_and(|t| t.id == id && t.peer() == Some(peer)) {
                    let reason = if e.reason.is_empty() {
                        "对方结束了测速".to_owned()
                    } else {
                        e.reason.chars().take(200).collect()
                    };
                    self.speed_fail(&reason).await;
                }
                self.speed_schedule();
            }
            _ => {}
        }
    }

    async fn speed_serve_pump(&mut self) {
        let now = Instant::now();
        let Some(s) = &self.speed.serve else { return };
        let peer = s.peer;
        if now >= s.until || !self.peer_up(&peer) {
            return;
        }
        let lan = self.lan_up(&peer);
        loop {
            let flow = self.flow(peer, lan);
            let (window, len) = (flow.window(), frame_size(flow.rate(), u64::from(CHUNK)));
            let inflight = self.inflight_to(&peer);
            if inflight > 0 && inflight + len > window {
                break;
            }
            let stamp = self.flow(peer, lan).stamp(now);
            let Some(s) = self.speed.serve.as_mut() else { return };
            s.seq += 1;
            let seq = s.seq;
            s.inflight.insert(seq, (len, stamp, lan));
            let data = vec![0u8; len as usize];
            let m = AppMessage::new(A::SpeedData(app::SpeedData { test_id: s.id.to_vec(), seq, data }));
            self.send_app(peer, m).await;
        }
    }
}
