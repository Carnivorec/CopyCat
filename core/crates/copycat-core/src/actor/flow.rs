use std::collections::VecDeque;
use std::time::{Duration, Instant};

const BW_WINDOW: Duration = Duration::from_secs(2);
const GAIN: f64 = 2.0;
pub(super) const IDLE_RESET: Duration = Duration::from_secs(60);

#[derive(Clone, Copy, Debug)]
pub(super) struct Stamp {
    at: Instant,
    delivered: u64,
    delivered_at: Instant,
}

pub(super) struct Flow {
    floor: u64,
    cap: u64,
    window: u64,
    delivered: u64,
    delivered_at: Instant,
    min_rtt: Option<Duration>,
    samples: VecDeque<(Instant, f64)>,
    pub(super) used_at: Instant,
}

impl Flow {
    pub(super) fn new(floor: u64, cap: u64, now: Instant) -> Self {
        Self {
            floor,
            cap,
            window: floor,
            delivered: 0,
            delivered_at: now,
            min_rtt: None,
            samples: VecDeque::new(),
            used_at: now,
        }
    }

    pub(super) fn window(&self) -> u64 {
        self.window
    }

    pub(super) fn rate(&self) -> f64 {
        self.samples.iter().map(|s| s.1).fold(0.0, f64::max)
    }

    pub(super) fn stamp(&mut self, now: Instant) -> Stamp {
        self.used_at = now;
        Stamp { at: now, delivered: self.delivered, delivered_at: self.delivered_at }
    }

    pub(super) fn on_ack(&mut self, len: u64, s: Stamp, now: Instant) {
        self.used_at = now;
        self.delivered += len;
        self.delivered_at = now;
        let rtt = now.saturating_duration_since(s.at);
        if self.min_rtt.is_none_or(|m| rtt < m) {
            self.min_rtt = Some(rtt);
        }
        if s.delivered >= self.delivered {
            return;
        }
        let dt = now.saturating_duration_since(s.delivered_at).max(Duration::from_millis(1));
        let rate = (self.delivered - s.delivered) as f64 / dt.as_secs_f64();
        self.samples.push_back((now, rate));
        while self.samples.len() > 1 && self.samples.front().is_some_and(|f| now.duration_since(f.0) > BW_WINDOW) {
            self.samples.pop_front();
        }
        let rtt = self.min_rtt.unwrap_or_default().as_secs_f64();
        let bdp = (GAIN * self.rate() * rtt) as u64;
        self.window = bdp.clamp(self.floor, self.cap);
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn simulate(bw: f64, rtt: Duration, floor: u64, cap: u64, chunk: u64) -> (u64, f64) {
        let t0 = Instant::now();
        let mut f = Flow::new(floor, cap, t0);
        let mut link_free = t0;
        let mut inflight: VecDeque<(Instant, u64, Stamp)> = VecDeque::new();
        let mut now = t0;
        let mut acked_after_5s = 0u64;
        let end = t0 + Duration::from_secs(10);
        while now < end {
            let sent: u64 = inflight.iter().map(|x| x.1).sum();
            if sent + chunk <= f.window() || inflight.is_empty() {
                let start = link_free.max(now);
                link_free = start + Duration::from_secs_f64(chunk as f64 / bw);
                inflight.push_back((link_free + rtt, chunk, f.stamp(now)));
                continue;
            }
            let (at, len, s) = inflight.pop_front().unwrap();
            now = at;
            f.on_ack(len, s, now);
            if now > t0 + Duration::from_secs(5) {
                acked_after_5s += len;
            }
        }
        (f.window(), acked_after_5s as f64 / 5.0)
    }

    #[test]
    fn fills_a_fat_long_pipe() {
        let (window, rate) = simulate(100e6, Duration::from_millis(80), 1 << 20, 64 << 20, 1 << 20);
        assert!(rate > 90e6, "吞吐只有 {rate}");
        assert!(window <= 24 << 20, "窗口 {window} 远超带宽时延积");
    }

    #[test]
    fn stays_small_on_a_slow_link() {
        let (window, rate) = simulate(2e6, Duration::from_millis(40), 1 << 20, 64 << 20, 1 << 20);
        assert!(window <= 3 << 20, "窗口 {window}");
        assert!(rate > 1.8e6, "吞吐只有 {rate}");
    }

    #[test]
    fn stamp_from_a_replaced_flow_is_harmless() {
        let t0 = Instant::now();
        let mut old = Flow::new(1 << 20, 16 << 20, t0);
        for _ in 0..10 {
            let s = old.stamp(t0);
            old.on_ack(1 << 20, s, t0 + Duration::from_millis(10));
        }
        let stale = old.stamp(t0);
        let mut new = Flow::new(1 << 20, 16 << 20, t0);
        new.on_ack(1 << 20, stale, t0 + Duration::from_millis(20));
        assert_eq!(new.window(), 1 << 20);
    }

    #[test]
    fn respects_the_cap() {
        let (window, _) = simulate(1e9, Duration::from_millis(200), 1 << 20, 16 << 20, 1 << 20);
        assert_eq!(window, 16 << 20);
    }
}
