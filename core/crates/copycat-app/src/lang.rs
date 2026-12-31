use std::sync::atomic::{AtomicBool, Ordering};

#[derive(Clone, Copy, Debug, PartialEq, Eq, serde::Serialize)]
#[serde(rename_all = "lowercase")]
pub enum Lang {
    Zh,
    En,
}

static ENGLISH: AtomicBool = AtomicBool::new(false);

pub fn current() -> Lang {
    if ENGLISH.load(Ordering::Relaxed) { Lang::En } else { Lang::Zh }
}

pub fn set(lang: Lang) {
    ENGLISH.store(lang == Lang::En, Ordering::Relaxed);
}

pub fn resolve(pref: &str, system: &str) -> Lang {
    match pref {
        "zh" => Lang::Zh,
        "en" => Lang::En,
        _ if system.split(['-', '_']).next().is_some_and(|tag| tag.eq_ignore_ascii_case("zh")) => Lang::Zh,
        _ => Lang::En,
    }
}

pub fn pick<T>(zh: T, en: T) -> T {
    match current() {
        Lang::Zh => zh,
        Lang::En => en,
    }
}

pub fn localize(msg: &str) -> String {
    match current() {
        Lang::Zh => msg.to_owned(),
        Lang::En => english(msg, MAX_NESTING),
    }
}

const MAX_NESTING: usize = 4;

fn english(msg: &str, depth: usize) -> String {
    if let Some((_, en)) = MESSAGES.iter().find(|(zh, _)| *zh == msg) {
        return (*en).to_owned();
    }
    if depth == 0 {
        return msg.to_owned();
    }
    for &(zh, en) in TEMPLATES {
        if let Some(text) = render(msg, zh, en, false, depth - 1) {
            return text;
        }
    }
    for &(zh, en) in FILE_TEMPLATES {
        if let Some(text) = render(msg, zh, en, true, depth - 1) {
            return text;
        }
    }
    msg.to_owned()
}

fn render(msg: &str, zh: &str, en: &str, first_is_name: bool, depth: usize) -> Option<String> {
    let (prefix, tail) = zh.split_once("{}")?;
    let rest = msg.strip_prefix(prefix)?;
    let (first, second) = match tail.split_once("{}") {
        Some((middle, suffix)) => {
            let rest = rest.strip_suffix(suffix)?;
            let (a, b) = if first_is_name { rest.rsplit_once(middle) } else { rest.split_once(middle) }?;
            (a, Some(b))
        }
        None => (rest.strip_suffix(tail)?, None),
    };
    let mut parts = en.split("{}");
    let mut text = parts.next()?.to_owned();
    if first_is_name {
        text.push_str(first);
    } else {
        text.push_str(&english(first, depth));
    }
    text.push_str(parts.next()?);
    if let Some(second) = second {
        text.push_str(&english(second, depth));
        text.push_str(parts.next()?);
    }
    Some(text)
}

const MESSAGES: &[(&str, &str)] = &[
    ("条目 ID 无效", "Invalid item ID"),
    ("传输 ID 无效", "Invalid transfer ID"),
    ("设备 ID 无效", "Invalid device ID"),
    ("还没有加入设备组", "You haven’t joined a device group yet"),
    ("本机还没有加入设备组", "This device hasn’t joined a device group yet"),
    ("正在更改设备组", "A device group change is in progress"),
    ("这不是有效的 CopyCat 配对码", "Invalid CopyCat pairing code"),
    (
        "配对码无效或已过期，请在已加入的设备上重新生成",
        "This pairing code is invalid or has expired. Generate a new one on a device in the group",
    ),
    ("这条记录已不存在", "This item no longer exists"),
    ("这条内容在本机不可用（同步图片已关闭）", "This item is unavailable on this device because image sync is off"),
    ("没有可发送的文件（文件夹是空的）", "There are no files to send. The folder is empty"),
    ("文件数量不合适", "Invalid number of files"),
    ("已暂停中转", "Relay paused"),
    ("还没有配置中转服务器", "No relay server is set up"),
    ("中转配置已更改", "Relay settings changed"),
    ("本机已被移出设备组", "This device was removed from the device group"),
    (
        "没有可用的连接方式：未连上中转服务器，也没有局域网地址",
        "No connection available. The relay server is disconnected and there’s no LAN address",
    ),
    ("没有待确认的配对请求", "There’s no pending pairing request"),
    ("已拒绝", "Rejected"),
    (
        "中转服务器地址应为“域名或 IP:端口”，例如 relay.example.com:8443",
        "The relay server address must be “domain or IP:port”, e.g. relay.example.com:8443",
    ),
    ("连接已断开", "Disconnected"),
    ("等待对方响应超时", "Timed out waiting for the other device to respond"),
    ("服务器未建立配对通道", "The server didn’t open a pairing channel"),
    ("配对通道指向了错误的设备", "The pairing channel leads to the wrong device"),
    ("对方拒绝了配对", "The other device rejected the pairing request"),
    ("收到意外的消息", "Received an unexpected message"),
    ("名册为空", "The device list is empty"),
    ("收到的名册中不包含本机", "This device is missing from the received device list"),
    ("配对码中既没有局域网地址，也没有中转服务器", "The pairing code has neither a LAN address nor a relay server"),
    (
        "连不上邀请方：请确认两台设备连着同一个局域网（Wi-Fi 未开启访客隔离），或先在邀请方配置中转服务器",
        "Can’t reach the inviting device. Connect both devices to the same LAN with Wi-Fi guest isolation off, or set up a relay server on the inviting device first",
    ),
    ("本机尚未加入设备组", "This device hasn’t joined a device group yet"),
    ("本机已经加入了设备组", "This device already belongs to a device group"),
    ("节点已停止", "The sync service has stopped"),
    ("未能生成中转密钥", "Couldn’t generate the relay key"),
    ("握手公钥与名册不符", "The handshake public key doesn’t match the device list"),
    ("对端不在名册中", "The other device isn’t on the device list"),
    ("未在握手中", "No handshake is in progress"),
    ("连接结束", "Connection ended"),
    ("网络变化", "Network changed"),
    ("签名无效", "Invalid signature"),
    ("密钥格式无效", "Invalid key format"),
    ("解密或认证失败", "Decryption or authentication failed"),
    ("消息过大", "Message too large"),
    ("设备不在名册中", "The device isn’t on the device list"),
    ("设备已被吊销", "Device access was revoked"),
    ("配对邀请已过期", "The pairing invitation has expired"),
    ("系统随机数源不可用", "The system random number generator is unavailable"),
    ("protobuf 解码失败", "Couldn’t decode the Protobuf message"),
    ("设备 ID 长度错误", "Invalid device ID length"),
    ("缺少 Curve25519 实现", "Curve25519 support is missing"),
    ("Noise 参数无效", "Invalid Noise parameters"),
    ("发送方与上下文不符", "The sender doesn’t match the expected sender"),
    ("接收方与上下文不符", "The recipient doesn’t match the expected recipient"),
    ("局域网地址过多", "Too many LAN addresses"),
    ("不是 CopyCat 配对码", "This isn’t a CopyCat pairing code"),
    ("配对码字段格式错误", "Invalid field format in the pairing code"),
    ("配对码字段重复", "Duplicate field in the pairing code"),
    ("配对码版本不支持", "Unsupported pairing code version"),
    ("配对码缺少字段", "A field is missing from the pairing code"),
    ("配对码字段编码错误", "Invalid field encoding in the pairing code"),
    ("配对码中的设备 ID 与公钥不符", "The device ID in the pairing code doesn’t match the public key"),
    ("配对码缺少过期时间", "The pairing code has no expiration time"),
    ("中转地址与公钥必须同时出现", "The relay address and public key must be provided together"),
    ("地址格式错误", "Invalid address format"),
    ("邀请方记录与二维码不符", "The inviting device’s record doesn’t match the QR code"),
    ("设备记录不完整", "Incomplete device record"),
    ("设备记录与握手公钥不符", "The device record doesn’t match the handshake public key"),
    ("设备名含非法字符或过长", "The device name is too long or contains invalid characters"),
    ("操作哈希长度错误", "Invalid operation hash length"),
    ("名册操作缺少内容", "The change to the device list has no content"),
    ("创世记录不属于本机", "The initial record doesn’t belong to this device"),
    ("缺少创世操作", "The initial operation is missing"),
    ("创世操作必须是 Add", "The initial operation must be Add"),
    ("创世操作格式错误", "Invalid initial operation format"),
    ("缺少对端静态公钥", "The other device’s static public key is missing"),
    ("握手哈希长度异常", "Unexpected handshake hash length"),
    ("主密钥不正确或数据已损坏", "The master key is incorrect or the data is damaged"),
    ("身份长度", "Identity length"),
    ("身份", "Identity"),
    ("条目", "Item"),
    ("条目主键不符", "The item’s primary key doesn’t match"),
    ("同步状态", "Sync state"),
    ("hlc.node 与来源不符", "The clock’s device ID (hlc.node) doesn’t match the source"),
    ("reps 数量", "Content format count"),
    ("内联内容与哈希不符", "The embedded content doesn’t match its hash"),
    ("超时", "Timed out"),
    ("无法导出通道绑定值", "Couldn’t export the channel binding"),
    ("未收到挑战", "No authentication challenge received"),
    ("配对对端 ID 无效", "Invalid device ID for pairing"),
    ("认证响应异常", "Unexpected authentication response"),
    ("连接已关闭", "Connection closed"),
    (
        "长时间没有收到服务器的任何消息，连接可能已失效",
        "The server hasn’t sent any messages for a long time. The connection may have been lost",
    ),
    ("接收端已关闭", "The receiving end closed the connection"),
    ("服务器关闭了连接", "The server closed the connection"),
    ("中转密钥格式错误（应为 ccr1- 开头的一行文本）", "Invalid relay key. Enter a single line starting with ccr1-"),
    ("同时拉取的内容太多", "Too many items are being fetched at once"),
    ("同时下载的内容太多，请稍后再试", "Too many downloads in progress. Try again later"),
    ("下载的内容校验失败", "The downloaded content failed verification"),
    ("不需要这些内容", "This content isn’t needed"),
    ("对方无法保存", "The other device couldn’t save the content"),
    ("读取下载的内容失败", "Couldn’t read the downloaded content"),
    ("没有在线设备能提供这条内容", "No online device has this item"),
    ("分块大小不合法", "Invalid chunk size"),
    ("文件数量不合法", "Invalid number of files"),
    ("文件哈希不合法", "Invalid file hash"),
    ("文件过大", "File too large"),
    ("文件名不合法", "Invalid file name"),
    ("目标设备不在设备组中", "The target device isn’t in the device group"),
    ("文本为空或过长", "The text is empty or too long"),
    ("传输不存在", "Transfer not found"),
    ("该传输已在进行或已结束", "This transfer is already in progress or has ended"),
    ("对方取消了发送", "The other device canceled sending"),
    ("对方拒绝接收", "The other device declined the transfer"),
    ("对方取消了接收", "The other device canceled receiving"),
    ("接收方没有开启接收 AI 文件", "“Accept files sent by AI via MCP” is off on the receiving device"),
    ("对方已取消接收", "The other device canceled receiving"),
    (
        "对方同时进行的传输太多，请稍后再发",
        "The other device has too many transfers in progress. Try sending again later",
    ),
    ("对方没有开启接收截图", "“Receive PC screenshots” is off on the other device"),
    ("文件超过接收方设置的局域网接收上限", "The file exceeds the recipient’s LAN receive limit"),
    ("文件超过接收方设置的中转接收上限", "The file exceeds the recipient’s relay receive limit"),
    ("对方已取消发送", "The other device canceled sending"),
    ("对方取消了传输", "The other device canceled the transfer"),
    ("对方读取文件失败", "The other device couldn’t read the file"),
    ("对方保存文件失败", "The other device couldn’t save the file"),
    ("对方校验或保存文件失败", "The other device couldn’t verify or save the file"),
    ("对方一直不在线或没有回应", "The other device stayed offline or didn’t respond"),
    ("发送方已放弃", "The sender stopped the transfer"),
    ("对方没有接收（超时）", "Timed out waiting for the other device to accept"),
    ("传输中断太久", "The transfer was interrupted for too long"),
    ("对方已被移出设备组", "The other device was removed from the device group"),
    ("已取消", "Canceled"),
    ("文件大小与发送方不一致", "The file size differs from the sender’s copy"),
    ("文件校验失败（内容与发送方不一致）", "File verification failed. The contents differ from the sender’s copy"),
    ("没有连上中转服务器", "Not connected to the relay server"),
    ("对方不在线", "The other device is offline"),
    ("对方的 CopyCat 版本较旧，不支持测速", "The other device’s version of CopyCat is too old to run a speed test"),
    (
        "对方正在和本机测速，请稍后再试",
        "The other device is already running a speed test with this device. Try again later",
    ),
    ("对方没有回应", "The other device didn’t respond"),
    ("中转服务器没有回应", "The relay server didn’t respond"),
    ("与中转服务器的连接断开了", "Lost connection to the relay server"),
    ("对方已离线", "The other device went offline"),
    ("测速期间线路发生了变化，请重试", "The connection changed during the speed test. Try again"),
    ("中转服务器版本较旧，升级后才能测下载速度", "Update the relay server to test download speed"),
    ("对方没有发来测速数据", "The other device didn’t send any speed test data"),
    (
        "对方也在和本机测速，请稍后再试",
        "The other device is also running a speed test with this device. Try again later",
    ),
    (
        "对方正在为其他设备测速，请稍后再试",
        "The other device is running a speed test for another device. Try again later",
    ),
    ("对方结束了测速", "The other device ended the speed test"),
    ("手机上暂时只能复制文字", "Phones can only copy text for now"),
    ("缺少数据目录", "Missing data folder"),
    ("主密钥应为 32 字节", "The master key must be 32 bytes"),
    ("守护进程已经启动", "The daemon is already running"),
    ("启动时发生内部错误", "An internal error occurred during startup"),
    ("参数无效", "Invalid arguments"),
    ("缺少目标设备", "No destination device specified"),
    ("缺少文件名", "Missing file name"),
    ("文件无法打开", "Couldn’t open the file"),
    ("守护进程尚未启动", "The daemon hasn’t started yet"),
    ("守护进程内部错误", "Internal daemon error"),
    ("Windows 防火墙", "Windows Firewall"),
    ("剪贴板被其他程序占用", "Another app is using the clipboard"),
    ("内容过大", "Content too large"),
    ("没有可以写入剪贴板的内容格式", "None of the available formats can be written to the clipboard"),
    ("读取主密钥文件", "Reading the master key file"),
    ("主密钥文件损坏", "The master key file is damaged"),
    ("创建数据目录", "Creating the data folder"),
    ("写入主密钥文件", "Writing the master key file"),
    ("写入剪贴板时出错", "An error occurred while writing to the clipboard"),
    ("剪贴板长时间没有响应", "The clipboard took too long to respond"),
    ("剪贴板一直被其他程序占用", "Another app is still using the clipboard"),
    ("仅支持 Windows", "Only supported on Windows"),
    (
        "只有生成中转密钥的设备上才能导出部署包",
        "Only the device that generated the relay key can export the deployment package",
    ),
    ("传输记录已不存在", "This transfer record no longer exists"),
    ("还没有保存任何文件", "No files have been saved yet"),
    ("找不到程序目录", "Couldn’t find the app folder"),
    ("认证失败", "Authentication failed"),
    ("配对票据无效", "Invalid pairing ticket"),
    ("消息过于频繁", "Messages are arriving too quickly"),
    ("对端不在线", "The other device is offline"),
    ("信箱请求无效", "Invalid mailbox request"),
    ("票据格式错误", "Invalid ticket format"),
    ("待用票据过多", "Too many pending tickets"),
    ("已认证", "Already authenticated"),
    ("设备已被移除", "Device removed"),
    ("邀请方不在线", "The inviting device is offline"),
    ("配对通道不支持该请求", "The pairing channel doesn’t support this request"),
];

const TEMPLATES: &[(&str, &str)] = &[
    (
        "安装目录中缺少 {} 版中转服务器程序，请重新安装 CopyCat",
        "The {} relay server is missing from the installation folder. Reinstall CopyCat",
    ),
    (
        "无法解开主密钥（是否换了 Windows 用户？）：{}",
        "Couldn’t unlock the master key. Did you switch Windows accounts? Details: {}",
    ),
    ("Win32 调用失败: {}（错误码 {}）", "Windows API call failed: {} (error code {})"),
    (
        "快捷键 {} 无法注册，可能已被其他程序占用",
        "Couldn’t register the shortcut {}. Another app may already be using it",
    ),
    ("内容还没有下载到本机，暂时无法复制：{}", "Can’t copy this item until it’s downloaded: {}"),
    (
        "数据库版本 {} 高于当前程序支持的版本",
        "Database version {} is newer than this version of CopyCat supports. Update CopyCat",
    ),
    ("当前状态不允许该操作: {}", "This action is currently unavailable: {}"),
    ("Noise 协议错误: {}", "Noise protocol error: {}"),
    ("帧长度 {} 超过上限 {}", "Frame length {} exceeds the limit of {}"),
    ("无法创建 bin/{}：{}", "Couldn’t create bin/{}: {}"),
    ("复制 {} 版程序失败：{}", "Couldn’t copy the {} executable: {}"),
    ("一次最多发送 {} 个文件", "You can send up to {} files at a time"),
    ("QUIC 连接错误: {}", "QUIC connection error: {}"),
    ("TLS 配置错误: {}", "TLS configuration error: {}"),
    ("无法创建部署包目录：{}", "Couldn’t create the deployment package folder: {}"),
    ("打开本地数据失败：{}", "Couldn’t open local data: {}"),
    ("读取本机身份失败：{}", "Couldn’t read this device’s identity: {}"),
    ("无法创建保存目录：{}", "Couldn’t create the save folder: {}"),
    ("无法打开临时文件：{}", "Couldn’t open the temporary file: {}"),
    ("创建数据目录失败：{}", "Couldn’t create the data folder: {}"),
    ("无法创建接收目录：{}", "Couldn’t create the receive folder: {}"),
    ("退出设备组失败：{}", "Couldn’t leave the device group: {}"),
    ("没能写入剪贴板：{}", "Couldn’t write to the clipboard: {}"),
    ("文件操作失败: {}", "File operation failed: {}"),
    ("数据格式错误: {}", "Invalid data format: {}"),
    ("名册操作无效: {}", "Invalid change to the device list: {}"),
    ("消息解码失败: {}", "Couldn’t decode the message: {}"),
    ("条目字段非法: {}", "Invalid item field: {}"),
    ("I/O 错误: {}", "I/O error: {}"),
    ("解析地址 {} 超时", "Timed out resolving {}"),
    ("校验时读取失败：{}", "Couldn’t read the file during verification: {}"),
    ("无法创建文件夹：{}", "Couldn’t create the folder: {}"),
    ("创建运行时失败：{}", "Couldn’t start the runtime: {}"),
    ("无法识别的请求：{}", "Unrecognized request: {}"),
    ("无法识别快捷键 {}", "Unrecognized shortcut: {}"),
    ("保存设置失败：{}", "Couldn’t save settings: {}"),
    ("启动节点失败：{}", "Couldn’t start the sync service: {}"),
    ("连接已断开: {}", "Disconnected: {}"),
    ("密码学错误: {}", "Cryptography error: {}"),
    ("数据库错误: {}", "Database error: {}"),
    ("认证被拒绝: {}", "Authentication rejected: {}"),
    ("无法解析地址 {}", "Couldn’t resolve {}"),
    ("读取文件失败：{}", "Couldn’t read the file: {}"),
    ("写入文件失败：{}", "Couldn’t write the file: {}"),
    ("保存文件失败：{}", "Couldn’t save the file: {}"),
    ("存储错误: {}", "Storage error: {}"),
    ("传输错误: {}", "Transfer error: {}"),
    ("配对失败: {}", "Pairing failed: {}"),
    ("数据损坏: {}", "Damaged data: {}"),
    ("协议错误: {}", "Protocol error: {}"),
    ("帧错误: {}", "Frame error: {}"),
    ("无法打开：{}", "Couldn’t open: {}"),
    ("配对失败：{}", "Pairing failed: {}"),
];

const FILE_TEMPLATES: &[(&str, &str)] = &[
    ("已退出设备组，但删除本地数据 {} 失败：{}", "Left the device group, but couldn’t delete local data {}: {}"),
    ("无法读取文件夹 {}：{}", "Couldn’t read the folder {}: {}"),
    ("读取 {} 失败：{}", "Couldn’t read {}: {}"),
    ("写入 {} 失败：{}", "Couldn’t write {}: {}"),
    ("无法读取 {}：{}", "Couldn’t read {}: {}"),
    ("无法打开 {}：{}", "Couldn’t open {}: {}"),
    ("{} 不是普通文件", "{} is not a regular file"),
    ("无法发送 {}", "Can’t send {}"),
];

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn resolves_language() {
        for system in ["zh", "zh-CN", "zh_TW", "ZH-Hant-HK"] {
            assert_eq!(resolve("auto", system), Lang::Zh);
            assert_eq!(resolve("en", system), Lang::En);
        }
        for system in ["", "en-US", "ja-JP", "zho"] {
            assert_eq!(resolve("auto", system), Lang::En);
            assert_eq!(resolve("zh", system), Lang::Zh);
        }
    }

    #[test]
    fn translates_complete_messages() {
        assert_eq!(english("已取消", MAX_NESTING), "Canceled");
        assert_eq!(english("帧长度 20 超过上限 10", MAX_NESTING), "Frame length 20 exceeds the limit of 10");
        assert_eq!(english("配对失败：传输错误: 超时", MAX_NESTING), "Pairing failed: Transfer error: Timed out");
        assert_eq!(english("无法读取文件夹 已取消：超时", MAX_NESTING), "Couldn’t read the folder 已取消: Timed out");
        assert_eq!(english("已取消其他操作", MAX_NESTING), "已取消其他操作");
        assert_eq!(english("example.com", MAX_NESTING), "example.com");
    }

    #[test]
    fn keeps_file_names_and_stops_at_deep_nesting() {
        assert_eq!(
            english("无法读取 报告：配对失败：附件.txt：超时", MAX_NESTING),
            "Couldn’t read 报告：配对失败：附件.txt: Timed out"
        );
        let deep = "无法打开：".repeat(100_000);
        assert!(english(&deep, MAX_NESTING).ends_with(&"无法打开：".repeat(99_000)));
    }
}
