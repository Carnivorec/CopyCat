use std::path::{Path, PathBuf};
use std::time::{Duration, Instant};

use copycat_core::{DeviceId, NodeStatus};
use serde::Serialize;

use crate::dto::platform_str;
use crate::transfer::{self, TransferDto};
use crate::{Host, Res, Service, parse_transfer_id};

const SEND_WAIT: Duration = Duration::from_secs(3);
const POLL: Duration = Duration::from_millis(200);

#[derive(Serialize, Clone, Debug, PartialEq, Eq)]
pub struct AgentDevice {
    pub id: String,
    pub name: String,
    pub platform: &'static str,
    pub link: &'static str,
    pub max_file_bytes: Option<u64>,
}

#[derive(Serialize, Clone, Debug, PartialEq, Eq)]
pub struct AgentTransfer {
    pub id: String,
    pub device: String,
    pub state: &'static str,
    pub file_count: usize,
    pub total_bytes: u64,
    pub done_bytes: u64,
    pub error: Option<String>,
}

impl From<TransferDto> for AgentTransfer {
    fn from(t: TransferDto) -> Self {
        Self {
            id: t.id,
            device: t.device,
            state: t.state,
            file_count: t.count,
            total_bytes: t.total,
            done_bytes: t.done,
            error: t.error,
        }
    }
}

fn size(bytes: u64) -> String {
    const MB: f64 = 1024.0 * 1024.0;
    match bytes {
        b if b < 1024 * 1024 => format!("{} KB", b.div_ceil(1024)),
        b if b < 1024 * 1024 * 1024 => format!("{:.1} MB", b as f64 / MB),
        b => format!("{:.2} GB", b as f64 / MB / 1024.0),
    }
}

impl AgentTransfer {
    pub fn summary(&self) -> String {
        let what = format!("{} 个文件，共 {}", self.file_count, size(self.total_bytes));
        match self.state {
            "done" => format!("已送达「{}」：{what}。", self.device),
            "failed" => format!("发送到「{}」失败：{}", self.device, self.error.as_deref().unwrap_or("传输中断")),
            "cancelled" => format!("发送到「{}」已取消。", self.device),
            state => {
                let now = match state {
                    "asking" => "等对方确认接收".to_owned(),
                    "active" if self.total_bytes > 0 => {
                        format!("已传 {}%", self.done_bytes.saturating_mul(100) / self.total_bytes)
                    }
                    _ => "准备中".to_owned(),
                };
                format!(
                    "正在后台发送到「{}」：{what}，{now}。完成或失败时 CopyCat 会通知用户，你不需要等待或查询进度，可以直接告诉用户已开始发送。传输 ID：{}",
                    self.device, self.id
                )
            }
        }
    }
}

const NO_DEVICE: &str = "没有可用的设备：目标设备要在线，并在 CopyCat 设置中打开“接受 AI 通过 MCP 发送的文件”";

fn pick_device<'a>(devices: &'a [AgentDevice], wanted: Option<&str>) -> Res<&'a AgentDevice> {
    let Some(wanted) = wanted.map(str::trim).filter(|w| !w.is_empty()) else {
        return match devices {
            [] => Err(NO_DEVICE.to_owned()),
            [one] => Ok(one),
            _ => {
                let names: Vec<&str> = devices.iter().map(|d| d.name.as_str()).collect();
                Err(format!("有多台设备可用，请指定 device：{}", names.join("、")))
            }
        };
    };
    let mut hits = devices.iter().filter(|d| d.id.eq_ignore_ascii_case(wanted) || d.name.eq_ignore_ascii_case(wanted));
    match (hits.next(), hits.next()) {
        (Some(d), None) => Ok(d),
        (Some(_), Some(_)) => Err(format!("有多台设备都叫 {wanted}，请改用设备 ID")),
        (None, _) if devices.is_empty() => Err(NO_DEVICE.to_owned()),
        (None, _) => {
            let names: Vec<&str> = devices.iter().map(|d| d.name.as_str()).collect();
            Err(format!(
                "{wanted} 不可用（可能不在线或没有打开“接受 AI 通过 MCP 发送的文件”）。可用的设备：{}",
                names.join("、")
            ))
        }
    }
}

pub(crate) fn check_limit(status: &NodeStatus, peer: DeviceId, device: &str, largest: u64) -> Res<()> {
    let Some(p) = status.peers.iter().find(|p| p.id == peer) else { return Ok(()) };
    match p.max_file() {
        Some(max) if largest > max => {
            let link = if p.lan { "局域网" } else { "中转" };
            Err(format!("有文件超过 {device} 的{link}接收上限（{} MB），可以在该设备的设置中调整", max / (1024 * 1024)))
        }
        _ => Ok(()),
    }
}

impl<H: Host> Service<H> {
    pub async fn agent_devices(&self) -> Res<Vec<AgentDevice>> {
        let status = self.node().await?.status().await.map_err(|e| e.to_string())?;
        let members = self.members();
        Ok(status
            .peers
            .iter()
            .filter(|p| p.agent && (p.lan || p.relay))
            .map(|p| {
                let rec = members.iter().find(|m| m.id == p.id);
                AgentDevice {
                    id: p.id.to_string(),
                    name: rec.map_or_else(|| p.id.short(), |r| r.name.clone()),
                    platform: rec.map_or("other", |r| platform_str(r.platform)),
                    link: if p.lan { "lan" } else { "relay" },
                    max_file_bytes: p.max_file(),
                }
            })
            .collect())
    }

    pub async fn agent_send(&self, device: Option<&str>, paths: Vec<PathBuf>) -> Res<AgentTransfer> {
        if paths.is_empty() {
            return Err("paths 不能为空".to_owned());
        }
        if let Some(p) = paths.iter().find(|p| !Path::is_absolute(p)) {
            return Err(format!("请使用本机的绝对路径：{}", p.display()));
        }
        let devices = self.agent_devices().await?;
        let target = pick_device(&devices, device)?;
        let peer = crate::parse_device_id(&target.id)?;
        let (files, _, largest) =
            tokio::task::spawn_blocking(move || transfer::collect_files(&paths)).await.map_err(|e| e.to_string())??;
        let node = self.node().await?;
        let status = node.status().await.map_err(|e| e.to_string())?;
        check_limit(&status, peer, &target.name, largest)?;
        let id = hex::encode(node.send_agent_files(peer, files).await.map_err(|e| e.to_string())?);

        let start = Instant::now();
        loop {
            let t = self.agent_transfer(&id).await.map_err(|e| format!("传输 {id} 已发起，但查不到结果：{e}"))?;
            if matches!(t.state, "done" | "failed" | "cancelled") || start.elapsed() >= SEND_WAIT {
                return Ok(t);
            }
            tokio::time::sleep(POLL).await;
        }
    }

    pub async fn agent_transfer(&self, id: &str) -> Res<AgentTransfer> {
        let id = hex::encode(parse_transfer_id(id)?);
        self.transfers()
            .await?
            .into_iter()
            .find(|t| t.id == id && t.outgoing && t.kind == "agent")
            .map(AgentTransfer::from)
            .ok_or_else(|| "传输不存在（记录可能已被清除）".to_owned())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn dev(id: &str, name: &str) -> AgentDevice {
        AgentDevice { id: id.into(), name: name.into(), platform: "android", link: "lan", max_file_bytes: None }
    }

    #[test]
    fn picks_target() {
        let one = [dev("AAA", "手机")];
        assert_eq!(pick_device(&one, None).unwrap().id, "AAA");
        assert_eq!(pick_device(&one, Some(" ")).unwrap().id, "AAA");
        assert!(pick_device(&[], None).unwrap_err().contains("接受 AI"));
        assert!(pick_device(&[], Some("手机")).unwrap_err().contains("接受 AI"));

        let two = [dev("AAA", "手机"), dev("BBB", "Laptop")];
        assert!(pick_device(&two, None).unwrap_err().contains("手机、Laptop"));
        assert_eq!(pick_device(&two, Some("laptop")).unwrap().id, "BBB");
        assert_eq!(pick_device(&two, Some("aaa")).unwrap().id, "AAA");
        assert!(pick_device(&two, Some("平板")).unwrap_err().contains("手机、Laptop"));

        let same = [dev("AAA", "手机"), dev("BBB", "手机")];
        assert!(pick_device(&same, Some("手机")).unwrap_err().contains("设备 ID"));
        assert_eq!(pick_device(&same, Some("BBB")).unwrap().id, "BBB");
    }

    #[test]
    fn summaries() {
        let mut t = AgentTransfer {
            id: "ab12".into(),
            device: "手机".into(),
            state: "active",
            file_count: 2,
            total_bytes: 200 * 1024 * 1024,
            done_bytes: 50 * 1024 * 1024,
            error: None,
        };
        let s = t.summary();
        assert!(s.contains("200.0 MB") && s.contains("25%") && s.contains("不需要等待") && s.contains("ab12"), "{s}");
        t.state = "done";
        assert_eq!(t.summary(), "已送达「手机」：2 个文件，共 200.0 MB。");
        t.state = "failed";
        t.error = Some("对方拒绝".into());
        assert_eq!(t.summary(), "发送到「手机」失败：对方拒绝");
        assert_eq!(size(1), "1 KB");
        assert_eq!(size(3 * 1024 * 1024 * 1024), "3.00 GB");
    }
}
