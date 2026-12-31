<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="assets/banner-dark.png">
    <img src="assets/banner-light.png" alt="CopyCat" width="860">
  </picture>
</p>

<p align="center"><a href="README.md">English</a> | <b>简体中文</b></p>

<p align="center">
  <a href="https://github.com/Carnivorec/CopyCat/releases/latest"><img src="https://img.shields.io/github/v/release/Carnivorec/CopyCat?style=flat-square&label=release&labelColor=0a0a0a&color=e1251b" alt="最新版本"></a>
  <img src="https://img.shields.io/badge/platform-Windows%20%7C%20Android-e1251b?style=flat-square&labelColor=0a0a0a" alt="支持 Windows 与 Android">
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-AGPL--3.0-e1251b?style=flat-square&labelColor=0a0a0a" alt="AGPL-3.0 许可证"></a>
</p>

在 Windows 电脑和安卓手机之间**同步剪贴板**，互传截图、文件和链接。设备在同一 Wi-Fi 下直连，不在一起时通过自己服务器上的中转。不用账号，传输**端到端加密**。

![CopyCat 界面演示](assets/demo.gif)

> [!IMPORTANT]
> 手机需要 Android 12 及以上，并用 KernelSU 获取 root。无 root 的手机目前不能用，原因见[为什么要 root](#为什么要-root)。
>
> 界面支持简体中文和英文，默认跟随系统语言，可以在“设置 → 语言”里切换。

## 日常使用

### <img src="assets/icons/clipboard.svg" width="22" align="top" alt=""> 剪贴板同步

电脑和手机之间复制文字会自动同步，保留原有格式。电脑与电脑之间还会同步复制的图片，单张上限 64 MB；手机剪贴板目前只收发文字，和电脑互传图片走下面的截图或文件功能。

剪贴板历史可搜索、可重新复制，默认保留 1 天，时长可改。密码管理器标记为敏感的内容不会同步，也不进历史；也可以把指定程序加进排除列表。设置里的“清空所有设备的历史”会把其他在线设备上的记录也一起清掉。

<img src="assets/phones.png" alt="CopyCat 手机端剪贴板与设置界面" width="860">

### <img src="assets/icons/screenshot.svg" width="22" align="top" alt=""> 截图互传

电脑设置里打开“截图自动发到手机”，手机打开“接收电脑截图”，之后电脑截图会自动进手机相册。

支持 `PrtScn` 和系统自带截图工具，已内置 Snipaste、PixPin、ShareX 等，用其他工具可手动添加程序名。手机上能按保留天数或张数自动清理，只删 CopyCat 存的截图。

### <img src="assets/icons/files.svg" width="22" align="top" alt=""> 文件互传

电脑上在任意界面按 `Ctrl+Shift+F` 弹出发送窗口，拖入文件或文件夹，可同时发给多台设备。在资源管理器里先选中文件再按快捷键，文件会自动带入。手机端用系统分享菜单里的“发送到电脑”。

<img src="assets/transfer.png" alt="文件传输窗口" width="860">

中途断网或切换网络后会自动续传；断开超过半小时或中途退出程序则需要重发。手机锁屏也能收，存到 `Download/CopyCat`；电脑默认存到“下载”文件夹里的 `CopyCat`，路径可改。

经中转发送超过 50 MB 时会先弹确认。接收端单文件上限默认是局域网 1 GB、中转 300 MB，可以在设置里改，也能关掉。

### <img src="assets/icons/link.svg" width="22" align="top" alt=""> 链接互传

手机分享菜单里选“发送到电脑”，链接会直接在电脑默认浏览器里打开。

### <img src="assets/icons/speed.svg" width="22" align="top" alt=""> 测速

在“设备”页，分别测到中转服务器和每台设备的延迟、上传、下载速度。

<img src="assets/speed.png" alt="设备页测速界面" width="860">

### <img src="assets/icons/ai.svg" width="22" align="top" alt=""> 让 AI 发文件

可以让在电脑上工作的 agent 干完活把产物直接发到手机上。通过 MCP 接口暴露。

适用于 Claude Code、Cursor 等支持 MCP 的工具。

接收设备打开“接受 AI 通过 MCP 发送的文件”，再到电脑设置里点“复制 MCP 配置”粘贴到工具里，之后可以让它把文件发到手机。

收到的文件放在保存位置下的 `AI` 文件夹。

## 安装

从 [Releases](https://github.com/Carnivorec/CopyCat/releases/latest) 下载：

- **Windows**：`CopyCat_<版本>_x64-setup.exe`。需要管理员权限，用于在 Windows 防火墙放行局域网连接
- **Android**：`CopyCat_<版本>_android-arm64.apk`。需要授权 root 后使用

### 1. 创建设备组

电脑首次打开选“创建设备组”，填入名称。

<img src="assets/setup.png" alt="创建设备组界面" width="860">

### 2. 添加设备

先把设备连到同一局域网。在电脑“设备”页点“添加设备”，会出现二维码和配对码（120 秒有效，只能用一次）。

- **手机**：打开 CopyCat，填名称，点“扫描电脑上的二维码”。
- **另一台电脑**：选“加入设备组”，粘贴配对码，点“加入”。

两边会显示同一个 6 位确认码。核对一致后，在发起邀请的设备上点“确认一致，同意加入”。到这里同一 Wi-Fi 下就能用了。

<img src="assets/pair.png" alt="设备配对与确认码界面" width="860">

### 3. 中转服务器（可选）

需要一台有公网 IP 的 Linux 服务器（amd64 或 arm64）。配置要求很低，Docker 下内存上限设为 128 MB。

建议解析一个域名，直接填 IP 也行。用 Cloudflare 时必须设为“仅 DNS”（灰色云朵），橙色云朵的代理转发不了。服务器防火墙和云服务商安全组都要放行 `8443` 端口，UDP 和 TCP 都要。

在电脑上打开“设置 → 中转服务器”，填 `域名:8443`，点“生成部署密钥”，再点“导出部署包”。

<img src="assets/relay.png" alt="中转服务器配置界面" width="860">

导出的 `copycat-relay` 文件夹里端口和密钥都已经填好（包里有密钥，不要外传）。把整个文件夹传到服务器，在里面运行：

```bash
bash setup.sh
```

服务器上有 Docker 和 Compose 就用 Docker 跑，没有则装成 systemd 服务。其他设备与这台电脑在同一局域网连上后会自动拿到中转配置，所以出门前先弄好。

更新时重新导出一份部署包，传上去再运行一次 `setup.sh`。卸载在同一文件夹运行 `bash uninstall.sh`（保留数据），加 `--purge` 连数据一起删。

## 设备连接方式

<img src="assets/devices.png" alt="设备连接状态页：红线为局域网直连，虚线为经中转连接" width="860">

- 同一局域网内自动发现并直连（红线）

- 直连不通时走中转（虚线）

- 切换网络时自动切换。连接优先用 QUIC；连中转服务器时如果 UDP 受限会退回 TCP。

- 对方离线时，小于 256 KB 的内容加密后在中转服务器暂存最多 24 小时。可在设置里关闭“离线信箱”，重启后生效。

## 安全

- 发送设备加密，接收设备解密，中转服务器没有密钥。设备间会话使用 [Noise 协议](https://noiseprotocol.org)。
- 中转服务器的身份由部署密钥决定，设备只认这把密钥，因此不需要申请证书。
- 新设备加入需要一次性配对码并核对确认码。手机丢了可在任意其他设备上移除，移除后原身份无法再加入。
- 本机历史加密保存，Windows 上的密钥由 DPAPI 保护，手机密钥存放在仅 root 可读的目录。

## 为什么要 root

Android 10 起系统禁止应用在后台读取剪贴板。CopyCat 用 root 启动后台服务，启动后立即降到 `shell` 权限（与 adb 同级）读写剪贴板，常驻进程没有 root 权限。开机自启脚本在 `/data/adb/service.d/copycat.sh`。

卸载前，先打开 CopyCat，在它自己的“设置”页最下面找到“清除全部数据”，点“清除”并确认，这会停止服务、取消自启并删除数据。注意不是系统设置里的清除数据；数据不在应用目录里，直接卸载删不掉。

## 连不上怎么办

- 确认设备在同一网段，关闭路由器的访客网络、AP 隔离。
- Windows 防火墙：电脑上打开“设备 → 添加设备”，有拦截提示就点“放行”。直连用 UDP `47821`，设备发现用 UDP `47822`。
- 代理或 VPN 的 TUN 模式可能截走局域网流量，关掉试试。

提 [Issue](https://github.com/Carnivorec/CopyCat/issues) 时请附上日志。日志不含剪贴板内容，但读写文件出错时可能含文件名：

- Windows：`%LOCALAPPDATA%\app.copycat.desktop\copycat.log`
- Android：`/data/local/copycat/daemon.log`（需要 root 读取）

## 自行编译

电脑端需要 Rust、Node.js、pnpm：

```bash
cd desktop
pnpm install
pnpm tauri build
```

这样编译出来的版本不含中转程序，“导出部署包”不可用。需要的话再装 PowerShell 7、Zig、`cargo-zigbuild`，以及 `x86_64-unknown-linux-musl` 与 `aarch64-unknown-linux-musl` 编译目标，把最后一条命令换成 `pnpm bundle`。

安卓端需要 Rust 及 `aarch64-linux-android` 编译目标、JDK、Android SDK 与 NDK、`cargo-ndk`：

```bash
cd android
./gradlew assembleRelease
```

没配置签名时会用调试证书签名。

代码目录：`core/` 是电脑、手机和中转服务器共用的 Rust 核心，负责加密、连接、同步和传输；`desktop/` 是 Tauri + React 桌面端；`android/` 是 Kotlin + Compose 安卓端；`relay/` 是中转服务器。

## 许可证

采用 [AGPL-3.0](LICENSE) 许可证开源。图标来自 [Lucide](https://lucide.dev)，许可证在 [`assets/icons/LICENSE`](assets/icons/LICENSE)。
