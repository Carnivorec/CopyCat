use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant};

use copycat_crypto::{DeviceId, DeviceIdentity, random};
use copycat_transport::relay_client::{self, AuthMode, RelayAddr, RelayEvent, RelayHandle};
use copycat_transport::tls::{PathPref, Tuning};
use tokio::sync::{Notify, mpsc};
use tracing::{debug, info};

const BACKOFF_MIN: Duration = Duration::from_secs(1);
const BACKOFF_MAX: Duration = Duration::from_secs(60);
const SHORT_SESSION: Duration = Duration::from_secs(90);

#[derive(Default)]
struct Retry {
    short_quic: u8,
    backoff: Duration,
}

impl Retry {
    fn path(&self, configured: PathPref) -> PathPref {
        if configured == PathPref::Auto && self.short_quic >= 2 { PathPref::TcpOnly } else { configured }
    }

    fn disconnected(&mut self, quic: bool, elapsed: Duration, quic_timed_out: bool) {
        self.short_quic =
            if quic && (quic_timed_out || elapsed < SHORT_SESSION) { self.short_quic.saturating_add(1) } else { 0 };
        self.backoff =
            if elapsed < BACKOFF_MIN { (self.backoff * 2).clamp(BACKOFF_MIN, BACKOFF_MAX) } else { Duration::ZERO };
    }
}

pub(crate) enum RelayIn {
    Connected(RelayHandle, Vec<DeviceId>),
    Event(RelayEvent),
    Disconnected(String),
}

pub(crate) struct Supervisor {
    pub relay: RelayAddr,
    pub tuning: Tuning,
    pub identity: Arc<DeviceIdentity>,
    pub roster: Arc<Mutex<Vec<Vec<u8>>>>,
    pub generation: u64,
    pub out: mpsc::Sender<(u64, RelayIn)>,
    pub kick: Arc<Notify>,
    pub stop: Arc<AtomicBool>,
}

fn jitter(d: Duration) -> Duration {
    let ms = d.as_millis() as u64;
    let spread = (ms * 3 / 10).max(1);
    let r = random::u64().unwrap_or(0) % (2 * spread);
    Duration::from_millis(ms.saturating_sub(spread) + r)
}

impl Supervisor {
    async fn send(&self, m: RelayIn) -> bool {
        self.out.send((self.generation, m)).await.is_ok()
    }

    pub async fn run(self) {
        let mut retry = Retry::default();
        loop {
            if self.stop.load(Ordering::Relaxed) || self.out.is_closed() {
                return;
            }
            let mut tuning = self.tuning.clone();
            tuning.path = retry.path(tuning.path);
            let roster_ops = self.roster.lock().unwrap_or_else(|p| p.into_inner()).clone();
            let auth = AuthMode::Device { identity: self.identity.clone(), roster_ops };
            let result = tokio::select! {
                biased;
                _ = self.out.closed() => return,
                _ = self.kick.notified() => {
                    retry = Retry::default();
                    continue;
                }
                r = relay_client::connect(&self.relay, &tuning, auth) => r,
            };
            match result {
                Ok((handle, mut rx, sess)) => {
                    let since = Instant::now();
                    info!(quic = sess.quic, "已连接中转服务器");
                    if self.stop.load(Ordering::Relaxed)
                        || !self.send(RelayIn::Connected(handle.clone(), sess.online)).await
                    {
                        handle.close();
                        return;
                    }
                    let reason = loop {
                        tokio::select! {
                            _ = self.out.closed() => {
                                handle.close();
                                return;
                            }
                            ev = rx.recv() => match ev {
                                Some(RelayEvent::Closed(r)) => break Some(r),
                                Some(ev) => {
                                    if !self.send(RelayIn::Event(ev)).await {
                                        handle.close();
                                        return;
                                    }
                                }
                                None => break Some("连接结束".to_owned()),
                            },
                            _ = self.kick.notified() => {
                                handle.close();
                                break None;
                            }
                        }
                    };
                    let reason = if let Some(reason) = reason {
                        retry.disconnected(sess.quic, since.elapsed(), handle.quic_timed_out());
                        reason
                    } else {
                        retry = Retry::default();
                        "网络变化".into()
                    };
                    if !self.send(RelayIn::Disconnected(reason)).await {
                        return;
                    }
                }
                Err(e) => {
                    debug!(error = %e, "连接中转服务器失败");
                    if !self.send(RelayIn::Disconnected(e.to_string())).await {
                        return;
                    }
                    if tuning.path != self.tuning.path {
                        retry = Retry::default();
                    } else {
                        retry.backoff = (retry.backoff * 2).clamp(BACKOFF_MIN, BACKOFF_MAX);
                    }
                }
            }
            if self.stop.load(Ordering::Relaxed) {
                return;
            }
            if !retry.backoff.is_zero() {
                tokio::select! {
                    _ = self.out.closed() => return,
                    _ = tokio::time::sleep(jitter(retry.backoff)) => {}
                    _ = self.kick.notified() => retry = Retry::default(),
                }
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn only_consecutive_short_quic_sessions_override_auto() {
        let mut r = Retry::default();
        let short = Duration::from_secs(30);
        r.disconnected(true, short, false);
        assert_eq!(r.path(PathPref::Auto), PathPref::Auto);
        r.disconnected(true, SHORT_SESSION, false);
        assert_eq!(r.backoff, Duration::ZERO);
        r.disconnected(true, short, false);
        r.disconnected(true, short, false);
        assert_eq!(r.path(PathPref::Auto), PathPref::TcpOnly);
        assert_eq!(r.path(PathPref::QuicOnly), PathPref::QuicOnly);
        r.disconnected(false, short, false);
        assert_eq!(r.path(PathPref::Auto), PathPref::Auto);
        assert_eq!(r.path(PathPref::TcpOnly), PathPref::TcpOnly);
    }

    #[test]
    fn consecutive_quic_silent_timeouts_fallback_to_tcp_even_past_short_session() {
        let mut r = Retry::default();
        let long = SHORT_SESSION + Duration::from_secs(15);
        r.disconnected(true, long, true);
        assert_eq!(r.path(PathPref::Auto), PathPref::Auto);
        r.disconnected(true, long, true);
        assert_eq!(r.path(PathPref::Auto), PathPref::TcpOnly);
    }

    #[tokio::test]
    async fn kick_interrupts_dial_and_replaces_udp_socket() {
        let udp = tokio::net::UdpSocket::bind("127.0.0.1:0").await.unwrap();
        let (out, _rx) = mpsc::channel(1);
        let kick = Arc::new(Notify::new());
        let stop = Arc::new(AtomicBool::new(false));
        let s = Supervisor {
            relay: RelayAddr { addr: udp.local_addr().unwrap().to_string(), key: [0; 32] },
            tuning: Tuning {
                path: PathPref::QuicOnly,
                quic_connect_timeout: Duration::from_secs(30),
                ..Tuning::mobile()
            },
            identity: Arc::new(DeviceIdentity::generate().unwrap()),
            roster: Default::default(),
            generation: 1,
            out,
            kick: kick.clone(),
            stop: stop.clone(),
        };
        let task = tokio::spawn(s.run());
        tokio::time::timeout(Duration::from_secs(3), async {
            let mut buf = [0; 1500];
            let (_, old) = udp.recv_from(&mut buf).await.unwrap();
            kick.notify_one();
            while udp.recv_from(&mut buf).await.unwrap().1 == old {}
            stop.store(true, Ordering::Relaxed);
            kick.notify_one();
            task.await.unwrap();
        })
        .await
        .expect("切网或停止没有打断正在进行的握手");
    }
}
