use std::path::PathBuf;
use std::time::Duration;

use copycat_app::lang::{localize, pick};
use rmcp::handler::server::wrapper::Parameters;
use rmcp::model::{CallToolResult, ContentBlock, Implementation, ServerCapabilities, ServerConfig};
use rmcp::{ServerHandler, ServiceExt, schemars, tool, tool_handler, tool_router};
use serde::{Deserialize, Serialize};
use serde_json::Value;
use tokio::io::{AsyncBufReadExt, AsyncReadExt, AsyncWriteExt, BufReader};
use tokio::net::windows::named_pipe::{ClientOptions, NamedPipeServer, ServerOptions};

use crate::host::Service;

const MAX_REQUEST: u64 = 1024 * 1024;
const ERROR_PIPE_BUSY: i32 = 231;

fn pipe_name() -> String {
    let user = std::env::var("USERNAME").unwrap_or_default().to_lowercase();
    format!(r"\\.\pipe\copycat-mcp-{user}")
}

#[derive(Serialize, Deserialize, Debug, PartialEq)]
#[serde(tag = "method", rename_all = "snake_case")]
enum Request {
    ListDevices,
    SendFiles { device: Option<String>, paths: Vec<PathBuf> },
    GetTransfer { id: String },
}

#[derive(Serialize, Deserialize, Debug, PartialEq)]
#[serde(rename_all = "snake_case")]
enum Response {
    Ok(Value),
    Error(String),
}

pub async fn serve(svc: Service) {
    let name = pipe_name();
    let mut server = match ServerOptions::new().first_pipe_instance(true).reject_remote_clients(true).create(&name) {
        Ok(s) => s,
        Err(e) => {
            tracing::warn!(error = %e, "MCP 管道创建失败，AI 暂时无法发送文件");
            return;
        }
    };
    loop {
        let connected = server.connect().await;
        if let Err(e) = &connected {
            tracing::warn!(error = %e, "MCP 管道连接失败");
            tokio::time::sleep(Duration::from_secs(1)).await;
        }
        let next = loop {
            match ServerOptions::new().reject_remote_clients(true).create(&name) {
                Ok(s) => break s,
                Err(e) => {
                    tracing::warn!(error = %e, "MCP 管道创建失败，稍后重试");
                    tokio::time::sleep(Duration::from_secs(5)).await;
                }
            }
        };
        let conn = std::mem::replace(&mut server, next);
        if connected.is_ok() {
            tauri::async_runtime::spawn(handle(conn, svc.clone()));
        }
    }
}

async fn handle(conn: NamedPipeServer, svc: Service) {
    let (read, mut write) = tokio::io::split(conn);
    let mut line = String::new();
    if BufReader::new(read.take(MAX_REQUEST)).read_line(&mut line).await.is_err() {
        return;
    }
    let reply = match serde_json::from_str::<Request>(&line) {
        Ok(req) => match run(&svc, req).await {
            Ok(v) => Response::Ok(v),
            Err(e) => Response::Error(localize(&e)),
        },
        Err(e) => Response::Error(pick(format!("请求无效：{e}"), format!("Invalid request: {e}"))),
    };
    let mut out = serde_json::to_vec(&reply).expect("可序列化");
    out.push(b'\n');
    if write.write_all(&out).await.is_ok() {
        let _ = write.flush().await;
    }
}

async fn run(svc: &Service, req: Request) -> copycat_app::Res<Value> {
    let json = |e: serde_json::Error| e.to_string();
    match req {
        Request::ListDevices => serde_json::to_value(svc.agent_devices().await?).map_err(json),
        Request::SendFiles { device, paths } => {
            let t = svc.agent_send(device.as_deref(), paths).await?;
            tracing::info!(id = %t.id, device = %t.device, files = t.file_count, "AI 发送文件");
            Ok(Value::String(t.summary()))
        }
        Request::GetTransfer { id } => Ok(Value::String(svc.agent_transfer(&id).await?.summary())),
    }
}

fn connection_error(e: std::io::Error) -> String {
    pick(format!("连接 CopyCat 失败：{e}"), format!("Couldn’t connect to CopyCat: {e}"))
}

async fn call(req: &Request) -> Result<Value, String> {
    crate::init_helper_language();
    let name = pipe_name();
    let conn = {
        let mut tries = 0;
        loop {
            match ClientOptions::new().open(&name) {
                Ok(c) => break c,
                Err(e) if e.raw_os_error() == Some(ERROR_PIPE_BUSY) && tries < 40 => {
                    tries += 1;
                    tokio::time::sleep(Duration::from_millis(50)).await;
                }
                Err(e) if e.kind() == std::io::ErrorKind::NotFound => {
                    return Err(pick(
                        "CopyCat 桌面应用没有运行，请先启动它",
                        "The CopyCat desktop app isn’t running. Start it first.",
                    )
                    .to_owned());
                }
                Err(e) => return Err(connection_error(e)),
            }
        }
    };
    let (read, mut write) = tokio::io::split(conn);
    let mut out = serde_json::to_vec(req).map_err(|e| e.to_string())?;
    out.push(b'\n');
    write.write_all(&out).await.map_err(connection_error)?;
    write.flush().await.map_err(connection_error)?;
    let mut line = String::new();
    BufReader::new(read).read_line(&mut line).await.map_err(connection_error)?;
    match serde_json::from_str(&line)
        .map_err(|_| pick("CopyCat 没有返回有效的结果", "CopyCat returned an invalid response").to_owned())?
    {
        Response::Ok(v) => Ok(v),
        Response::Error(e) => Err(e),
    }
}

fn result(r: Result<Value, String>) -> CallToolResult {
    match r {
        Ok(Value::String(s)) => CallToolResult::success(vec![ContentBlock::text(s)]),
        Ok(v) => CallToolResult::success(vec![ContentBlock::text(v.to_string())]),
        Err(e) => CallToolResult::error(vec![ContentBlock::text(e)]),
    }
}

#[derive(Deserialize, schemars::JsonSchema)]
struct SendFilesArgs {
    paths: Vec<String>,
    device: Option<String>,
}

#[derive(Deserialize, schemars::JsonSchema)]
struct GetTransferArgs {
    id: String,
}

#[derive(Clone)]
struct Tools;

#[tool_router]
impl Tools {
    #[tool(
        name = "list_devices",
        description = pick("列出可以接收文件的设备（手机或其他电脑）：只包含在线且在 CopyCat 中打开了“接受 AI 通过 MCP 发送的文件”的设备。max_file_bytes 是当前线路下单个文件的上限，null 表示不限。", "List phones and other PCs that can receive files. Only online devices with “Accept files sent by AI via MCP” turned on in CopyCat are included. max_file_bytes is the per-file limit for the current connection. A null value means no limit."),
        annotations(read_only_hint = true)
    )]
    async fn list_devices(&self) -> CallToolResult {
        result(call(&Request::ListDevices).await)
    }

    #[tool(
        name = "send_files",
        description = pick("把这台电脑上的文件或文件夹发给用户的一台设备，保存在对方接收目录下的 AI 文件夹。几秒内返回；大文件在后台继续传，完成或失败时 CopyCat 会通知用户，调用返回后任务就算完成，不要等待、轮询或 sleep。只有一台设备可用时 device 可以不填；有多台时报错会列出设备名。", "Send files or folders from this PC to one of the user’s devices. Files go into the AI subfolder of its receive folder. Returns within seconds. Large transfers continue in the background. CopyCat notifies the user on completion or failure. Once the call returns, the task is complete. Don’t wait, poll or sleep. Omit device if only one is available. If there are several, the error lists their names.")
    )]
    async fn send_files(&self, Parameters(a): Parameters<SendFilesArgs>) -> CallToolResult {
        let paths = a.paths.into_iter().map(PathBuf::from).collect();
        result(call(&Request::SendFiles { device: a.device, paths }).await)
    }

    #[tool(
        name = "get_transfer",
        description = pick("查询 send_files 发起的某次传输是否完成。只在用户主动问起时使用，不要用它等待传输结束。", "Check whether a transfer started by send_files has finished. Use only when the user asks. Don’t use it to wait for completion."),
        annotations(read_only_hint = true)
    )]
    async fn get_transfer(&self, Parameters(a): Parameters<GetTransferArgs>) -> CallToolResult {
        result(call(&Request::GetTransfer { id: a.id }).await)
    }
}

#[tool_handler(router = Self::tool_router())]
impl ServerHandler for Tools {
    fn get_info(&self) -> ServerConfig {
        ServerConfig::new(ServerCapabilities::builder().enable_tools().build())
            .with_server_info(Implementation::new("copycat", env!("CARGO_PKG_VERSION")))
            .with_instructions(
                pick("CopyCat：把这台电脑上的文件或文件夹发到用户的手机或其他电脑，用户说“发到手机”“传给我”时使用。直接调用 send_files；有多台设备时它会报错并列出设备名，带上 device 重试即可。send_files 返回后告诉用户已发送或已开始发送就行，不要等待或轮询。", "CopyCat sends files or folders from this PC to the user’s phone or another computer. Use it for requests like “send to my phone” or “send it to me”. Call send_files directly. If multiple devices are available, the error lists their names. Retry with device set. When send_files returns, tell the user the files were sent or the transfer has started. Don’t wait or poll."),
            )
    }
}

pub fn cli() -> Option<i32> {
    if std::env::args().nth(1).as_deref() != Some("--mcp") {
        return None;
    }
    crate::init_helper_language();
    let Ok(rt) = tokio::runtime::Builder::new_current_thread().enable_all().build() else { return Some(1) };
    Some(rt.block_on(async {
        let Ok(service) = Tools.serve(rmcp::transport::stdio()).await else { return 1 };
        i32::from(service.waiting().await.is_err())
    }))
}

pub fn client_config() -> copycat_app::Res<String> {
    let exe = std::env::current_exe().map_err(|e| e.to_string())?;
    let config = serde_json::json!({
        "mcpServers": { "copycat": { "command": exe, "args": ["--mcp"] } }
    });
    serde_json::to_string_pretty(&config).map_err(|e| e.to_string())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn request_wire_format() {
        let req = Request::SendFiles { device: None, paths: vec![PathBuf::from(r"C:\a b\照片.jpg")] };
        let line = serde_json::to_string(&req).unwrap();
        assert_eq!(serde_json::from_str::<Request>(&line).unwrap(), req);
        assert_eq!(serde_json::from_str::<Request>(r#"{"method":"list_devices"}"#).unwrap(), Request::ListDevices);
        assert!(serde_json::from_str::<Request>(r#"{"method":"delete_all"}"#).is_err());
        let ok = serde_json::to_string(&Response::Error("x".into())).unwrap();
        assert_eq!(serde_json::from_str::<Response>(&ok).unwrap(), Response::Error("x".into()));
    }
}
