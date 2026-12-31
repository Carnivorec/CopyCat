<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="assets/banner-dark.png">
    <img src="assets/banner-light.png" alt="CopyCat" width="860">
  </picture>
</p>

<p align="center"><b>English</b> | <a href="README.zh-CN.md">简体中文</a></p>

<p align="center">
  <a href="https://github.com/Carnivorec/CopyCat/releases/latest"><img src="https://img.shields.io/github/v/release/Carnivorec/CopyCat?style=flat-square&label=release&labelColor=0a0a0a&color=e1251b" alt="Latest release"></a>
  <img src="https://img.shields.io/badge/platform-Windows%20%7C%20Android-e1251b?style=flat-square&labelColor=0a0a0a" alt="Windows and Android">
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-AGPL--3.0-e1251b?style=flat-square&labelColor=0a0a0a" alt="AGPL-3.0 License"></a>
</p>

**Sync your clipboard** between Windows PCs and Android phones, and send screenshots, files, and links back and forth. Devices on the same Wi-Fi connect directly; when they're apart, they go through a relay on your own server. No account needed. Transfers are **end-to-end encrypted**.

![CopyCat demo](assets/demo.gif)

> [!IMPORTANT]
> Android requires **Android 12 or later** with **KernelSU root**. Non-rooted phones don't work right now; see [Why root is required](#why-root-is-required).
>
> The app UI is currently in Chinese only. Button and menu labels mentioned below include the original Chinese text in parentheses.

## Features

### <img src="assets/icons/clipboard.svg" width="22" align="top" alt=""> Clipboard sync

Text syncs both ways between PCs and phones with formatting intact. PCs also sync copied images with each other (up to 64 MB per image). Android clipboard sync is text-only for now; use the screenshot or file features below to send images between a PC and a phone.

Clipboard history is kept for 1 day by default (configurable). You can search past entries and copy them again. "Clear history on all devices" (清空所有设备的历史) in "Settings" (设置) wipes local history along with any other devices currently online.

Content flagged as sensitive by password managers is neither synced nor recorded in history. You can also exclude specific apps.

<img src="assets/phones.png" alt="CopyCat Android app screens" width="860">

### <img src="assets/icons/screenshot.svg" width="22" align="top" alt=""> Screenshot sharing

Turn on "Auto-send screenshots to phone" (截图自动发到手机) in "Settings" (设置) on the PC, and "Receive PC screenshots" (接收电脑截图) on your phone. New PC screenshots then land directly in your phone's gallery.

It picks up `PrtScn` and the built-in Windows screenshot tool, with Snipaste, PixPin, ShareX, and other common tools built in. For anything else, add the executable name manually. On Android, you can auto-clean old screenshots by retention days or count; cleanup only deletes screenshots saved by CopyCat.

### <img src="assets/icons/files.svg" width="22" align="top" alt=""> File sharing

Press `Ctrl+Shift+F` anywhere on Windows to open the send window, drag in files or folders, and send them to one or more devices at once. If files are already selected in File Explorer when you press the shortcut, they're pulled in automatically. On Android, use "Send to PC" (发送到电脑) in the system share menu.

<img src="assets/transfer.png" alt="File transfer window" width="860">

Interrupted transfers resume after a network drop or network switch. If a connection stays down for more than 30 minutes, or if you quit the app mid-transfer, you'll need to resend. Phones receive files even while locked, saving to `Download/CopyCat`. On Windows, files save to `CopyCat` inside your `Downloads` folder by default (configurable).

Sending over 50 MB through a relay asks for confirmation first. Per-file receive limits default to 1 GB on LAN and 300 MB over a relay; both can be adjusted or turned off.

### <img src="assets/icons/link.svg" width="22" align="top" alt=""> Link sharing

Pick "Send to PC" (发送到电脑) from your phone's share menu to open a URL directly in your PC's default browser.

### <img src="assets/icons/speed.svg" width="22" align="top" alt=""> Speed test

Located on the "Devices" (设备) page. Tests latency, upload, and download speeds to the relay server and to each device separately.

<img src="assets/speed.png" alt="Speed test on the Devices page" width="860">

### <img src="assets/icons/ai.svg" width="22" align="top" alt=""> Send files from AI tools

Let an agent working on your PC send its output straight to your phone when it's done. Exposed through MCP.

Works with MCP-enabled tools such as Claude Code and Cursor.

Turn on "Accept files sent by AI via MCP" (接受 AI 通过 MCP 发送的文件) on the receiving device, then click "Copy MCP config" (复制 MCP 配置) in "Settings" (设置) on the PC and paste it into your tool. After that you can ask it to send files to your phone.

Received files go into an `AI` folder inside your save directory.

## Setup

Download the latest installers from [Releases](https://github.com/Carnivorec/CopyCat/releases/latest):

- **Windows**: `CopyCat_<version>_x64-setup.exe`. Needs administrator privileges to allow LAN connections through Windows Firewall
- **Android**: `CopyCat_<version>_android-arm64.apk`. Needs root to work

### 1. Create a device group

On your first launch on PC, choose "Create device group" (创建设备组) and enter a name.

<img src="assets/setup.png" alt="Create device group screen" width="860">

### 2. Add devices

Put the devices on the same local network first. On the PC's "Devices" (设备) page, click "Add device" (添加设备) to show a QR code and a pairing code, valid for 120 seconds and single-use.

- **Phone**: Open CopyCat, enter a name, and tap "Scan QR code on PC" (扫描电脑上的二维码).
- **Another PC**: Select "Join device group" (加入设备组), paste the pairing code, and click "Join" (加入).

Both devices will show a 6-digit confirmation code. Once you verify they match, click "Codes match, approve" (确认一致，同意加入) on the inviting device. Everything now works over the same Wi-Fi.

<img src="assets/pair.png" alt="Device pairing and confirmation code screen" width="860">

### 3. Relay server (optional)

Requires a Linux server (amd64 or arm64) with a public IP. Hardware requirements are minimal; under Docker the memory limit is set to 128 MB.

Pointing a domain at the server is recommended, though a bare IP works too. On Cloudflare, the DNS record must be set to "DNS only" (grey cloud); orange-cloud proxying cannot forward CopyCat traffic. Open port `8443` (both UDP and TCP) in your server firewall and cloud security group.

On the PC, open "Settings → Relay server" (设置 → 中转服务器), enter `your-domain:8443`, click "Generate deployment key" (生成部署密钥), then click "Export deployment package" (导出部署包).

<img src="assets/relay.png" alt="Relay server settings screen" width="860">

You'll get a `copycat-relay` folder with the port and key pre-filled. Do not share this folder, as it contains your deployment key. Upload the whole folder to your server and run from inside that directory:

```bash
bash setup.sh
```

If Docker and Compose are present, it runs in Docker; otherwise it installs as a systemd service. Other devices pick up the relay configuration automatically once they connect to this PC on the same LAN, so set this up before heading out.

To update, export a new package and run `setup.sh` again. To uninstall, run `bash uninstall.sh` in the same folder (keeps data), or pass `--purge` to remove data too.

## How devices connect

<img src="assets/devices.png" alt="Devices page showing direct LAN connections in solid red and relayed connections as dashed lines" width="860">

- Devices on the same LAN discover each other and connect directly (solid red line)

- When a direct connection fails, traffic goes through the relay (dashed line)

- Switches automatically when networks change. QUIC is preferred; connections to the relay fall back to TCP when UDP is restricted.

- If the recipient is offline, items under 256 KB are encrypted and held on the relay server for up to 24 hours. You can disable "Offline mailbox" (离线信箱) in "Settings" (设置); restart the app for it to take effect.

## Security

- Data is encrypted on the sending device and decrypted on the receiving device; the relay server holds no keys. Device-to-device sessions use the [Noise Protocol](https://noiseprotocol.org).
- The relay server's identity is tied to its deployment key. Devices only accept that key, so no certificate is needed.
- Joining a group requires a one-time pairing code and confirmation code verification. A lost phone can be removed from any other device, after which its old identity cannot rejoin.
- Local history is stored encrypted. Keys are protected by DPAPI on Windows and kept in a root-only directory on Android.

## Why root is required

Since Android 10, apps cannot read the clipboard in the background. CopyCat uses root to start a background daemon that immediately drops privileges to `shell` (same level as `adb`) for clipboard access; the resident process does not run as root. Boot autostart lives at `/data/adb/service.d/copycat.sh`.

Before uninstalling on Android: open CopyCat, scroll to the bottom of its own "Settings" (设置) page, find "Clear all data" (清除全部数据), tap "Clear" (清除), and confirm. That stops the daemon, removes autostart, and deletes stored data. Don't use Android's system settings to clear app data instead; CopyCat's data sits outside the app directory, so a plain APK uninstall won't delete it.

## Troubleshooting

- Check that devices are on the same subnet, and disable router guest Wi-Fi or AP isolation.
- Windows Firewall: open "Devices → Add device" (设备 → 添加设备) on the PC and click "Allow" (放行) if prompted. Direct connections use UDP `47821`; device discovery uses UDP `47822`.
- Proxy or VPN TUN mode can intercept LAN traffic; try turning it off.

Attach logs when opening an [issue](https://github.com/Carnivorec/CopyCat/issues). Logs never include clipboard contents, though filenames may appear if a file read or write fails:

- Windows: `%LOCALAPPDATA%\app.copycat.desktop\copycat.log`
- Android: `/data/local/copycat/daemon.log` (requires root to read)

## Building from source

**Desktop** requires Rust, Node.js, and pnpm:

```bash
cd desktop
pnpm install
pnpm tauri build
```

Builds made this way omit the relay binaries, so "Export deployment package" (导出部署包) won't be available. To include them, also install PowerShell 7, Zig, `cargo-zigbuild`, and the `x86_64-unknown-linux-musl` and `aarch64-unknown-linux-musl` targets, then replace the last command with `pnpm bundle`.

**Android** requires Rust with the `aarch64-linux-android` target, JDK, Android SDK and NDK, and `cargo-ndk`:

```bash
cd android
./gradlew assembleRelease
```

Without a signing config, the APK is signed with a debug certificate.

Repository layout: `core/` contains the shared Rust core (encryption, networking, sync, transfer) used by PC, Android, and the relay; `desktop/` is Tauri and React; `android/` is Kotlin and Compose; `relay/` is the relay server.

## License

Licensed under [AGPL-3.0](LICENSE). Icons are from [Lucide](https://lucide.dev) (license at [`assets/icons/LICENSE`](assets/icons/LICENSE)).
