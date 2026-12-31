import type { Api, Clip, Device, Events, Firewall, Kind, Overview, Settings, Speed, Transfer } from "./api";
import { getLang } from "./i18n";

const q = new URLSearchParams(location.search);
const systemLang = getLang();
const L = (zh: string, en: string) => (systemLang === "en" ? en : zh);
const PC = L("台式机", "Desktop");
const PHONE = L("示例手机", "Phone");
const LAPTOP = L("笔记本", "Laptop");
let fw = (q.get("fw") ?? "open") as Firewall["state"];
const listeners = new Map<string, Set<(p: unknown) => void>>();
function emit<E extends keyof Events>(e: E, p: Events[E]) {
  listeners.get(e)?.forEach((cb) => cb(p));
}

const devices: Device[] = [
  { id: "aaaa", short: "c4y7imnr", name: PC, platform: "windows", me: true, relay: false, lan: false, screenshots: false, maxFileLan: null, maxFileRelay: null },
  { id: "bbbb", short: "q2kd8fha", name: PHONE, platform: "android", me: false, relay: true, lan: true, screenshots: true, maxFileLan: 1024 * 1024 * 1024, maxFileRelay: 300 * 1024 * 1024 },
  { id: "cccc", short: "m3n0pwla", name: LAPTOP, platform: "windows", me: false, relay: true, lan: false, screenshots: false, maxFileLan: 1024 * 1024 * 1024, maxFileRelay: 300 * 1024 * 1024 },
];

const POOL: [string, Kind, string | null][] = [
  ["bbbb", "otp", "482913"],
  ["aaaa", "text", L("会议纪要：周五 14:00，三楼会议室，记得带上打印好的方案", "Meeting notes: Friday 14:00, room 3, bring the printed deck")],
  ["cccc", "link", "github.com/Carnivorec/CopyCat/releases"],
  ["aaaa", "code", "cargo test --workspace"],
  ["bbbb", "image", null],
  ["cccc", "text", "Zürich · Basel · Bern"],
  ["bbbb", "text", L("今晚七点，老地方见", "See you at 7, usual place")],
  ["aaaa", "link", "https://docs.rs/quinn/latest/quinn/"],
  ["cccc", "otp", L("您的验证码是 730165，五分钟内有效", "Your code is 730165. It expires in 5 minutes")],
  ["aaaa", "text", "Grid systems in graphic design — Josef Müller-Brockmann"],
  ["bbbb", "text", L("快递柜取件码 8-2-0-4，东门第三排", "Locker 8-2-0-4, east gate, third row")],
  ["cccc", "code", "git push origin main"],
];

let seq = 0;
let pi = 0;
function make(t: number): Clip {
  const [dev, kind, text] = POOL[pi++ % POOL.length];
  const d = devices.find((x) => x.id === dev)!;
  return {
    id: String(++seq).padStart(32, "0"),
    device: d.name,
    platform: d.platform,
    mine: d.me,
    time: t,
    kind,
    text,
    chars: text?.length ?? 0,
    hasImage: kind === "image",
    pending: false,
    size: kind === "image" ? 4_240_000 : (text?.length ?? 0) * 3,
  };
}

const now = Date.now();
let history: Clip[] = Array.from({ length: 9 }, (_, i) => make(now - (i + 1) * 7 * 60_000));
if (q.has("bigimage")) {
  history = [{ ...make(now - 60_000), kind: "image", text: null, chars: 0, hasImage: true, pending: true, size: 6_800_000 }, ...history];
}
let initialized = !q.has("empty");
let paused = false;
let relayEnabled = true;
let relayAddr = q.has("lanonly") ? "" : "relay.example.com:8443";
let relayKey = "";
const fakeKey = () =>
  "ccr1-" + Array.from({ length: 86 }, (_, i) => "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"[(i * 37 + Date.now()) % 64]).join("");
const fakeSetup = () => ({
  addr: relayAddr,
  key: relayKey,
  compose: `services:\n  relay:\n    environment:\n      COPYCAT_RELAY_KEY: "${relayKey}"\n`,
});
let settings: Settings = {
  language: "auto",
  deviceName: PC,
  syncImages: true,
  lanEnabled: true,
  mailbox: true,
  relayEnabled: true,
  excludedApps: ["KeePass.exe", "1Password.exe"],
  receiveDir: "",
  askReceiveDir: false,
  copyReceived: false,
  copyReceivedImage: true,
  openSharedLinks: true,
  sendHotkey: "Ctrl+Shift+F",
  relayConfirmMb: 50,
  receiveMaxLanMb: 1024,
  receiveMaxRelayMb: 300,
  agentFiles: false,
  screenshots: true,
  screenshotTools: ["SnippingTool.exe", "ScreenClippingHost.exe", "Snipaste.exe", "PixPin.exe"],
  historyDays: 1,
};

const MB = 1024 * 1024;
let tseq = 0;
function transfer(p: Partial<Transfer>): Transfer {
  return {
    id: String(++tseq).padStart(32, "0"),
    deviceId: "bbbb",
    device: PHONE,
    platform: "android",
    outgoing: false,
    kind: "files",
    files: [{ name: "IMG_20261005_141233.jpg", size: 4.2 * MB }],
    count: 1,
    text: null,
    total: 4.2 * MB,
    done: 4.2 * MB,
    rate: 0,
    state: "done",
    error: null,
    lan: true,
    dir: "C:\\Users\\me\\Downloads\\CopyCat",
    saved: ["C:\\Users\\me\\Downloads\\CopyCat\\IMG_20261005_141233.jpg"],
    time: Date.now() - 3 * 60_000,
    finished: Date.now() - 3 * 60_000,
    ...p,
  };
}

let transfers: Transfer[] = q.has("notransfers")
  ? []
  : [
      transfer({
        outgoing: true,
        device: LAPTOP,
        deviceId: "cccc",
        platform: "windows",
        files: [{ name: L("季度报告/正文.docx", "Quarterly report/Report.docx"), size: 2 * MB }, { name: L("季度报告/附图/图1.png", "Quarterly report/Figures/Figure 1.png"), size: 1 * MB }],
        count: 38,
        total: 812 * MB,
        done: 301 * MB,
        rate: 11.4 * MB,
        state: "active",
        lan: false,
        dir: null,
        saved: [],
        time: Date.now() - 40_000,
        finished: null,
      }),
      transfer({ text: L("看看这个 https://example.com/xYz 很有意思", "Take a look at https://example.com/xYz"), files: [], count: 0, total: 40, done: 40 }),
      transfer({
        outgoing: true,
        kind: "screenshot",
        files: [{ name: L("截图_20261005_141502.png", "Screenshot_20261005_141502.png"), size: 2.6 * MB }],
        total: 2.6 * MB,
        done: 2.6 * MB,
        saved: [],
        dir: null,
        time: Date.now() - 60_000,
        finished: Date.now() - 60_000,
      }),
      transfer({}),
      transfer({
        outgoing: true,
        files: [{ name: L("安装包.exe", "Installer.exe"), size: 96 * MB }],
        total: 96 * MB,
        done: 12 * MB,
        state: "failed",
        error: L("对方取消了接收", "The other device canceled receiving"),
        saved: [],
        dir: null,
        time: Date.now() - 50 * 60_000,
        finished: Date.now() - 49 * 60_000,
      }),
    ];

function tickTransfers() {
  for (const t of transfers) {
    if (t.state !== "active") continue;
    t.done = Math.min(t.total, t.done + t.rate * 0.25);
    if (t.done >= t.total) {
      t.state = "done";
      t.finished = Date.now();
      t.rate = 0;
    }
    emit("cc:transfer", { ...t });
  }
}

const sleep = (ms: number) => new Promise((r) => setTimeout(r, ms));

function overview(): Overview {
  return {
    language: settings.language === "auto" ? systemLang : settings.language,
    initialized,
    me: initialized ? devices[0] : null,
    relay: initialized
      ? { addr: relayAddr, configured: !!relayAddr, connected: !!relayAddr && relayEnabled, enabled: relayEnabled }
      : null,
    devices: initialized ? devices : [],
    history: initialized ? history : [],
    settings,
    paused,
    lanPort: 47821,
    transfers: initialized ? transfers : [],
    receiveDir: settings.receiveDir || "C:\\Users\\me\\Downloads\\CopyCat",
  };
}

function arrive() {
  history = [make(Date.now()), ...history].slice(0, 30);
  emit("cc:arrived", history[0].id);
  emit("cc:changed", "history");
}

const IMG = `data:image/svg+xml;utf8,${encodeURIComponent(
  `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 440 300"><rect width="440" height="300" fill="#ece9e1"/><circle cx="170" cy="130" r="96" fill="#e1251b"/><rect x="40" y="200" width="300" height="26" fill="#0a0a0a" transform="rotate(-14 190 213)"/><rect x="360" y="0" width="14" height="300" fill="#0a0a0a"/></svg>`,
)}`;

function fakeQr(): string[] {
  let r = 7;
  const rows: string[] = [];
  for (let y = 0; y < 29; y++) {
    let row = "";
    for (let x = 0; x < 29; x++) {
      r = (r * 1103515245 + 12345) & 0x7fffffff;
      const finder = (x < 7 && y < 7) || (x > 21 && y < 7) || (x < 7 && y > 21);
      const ring = finder && (x % 22 === 0 || y % 22 === 0 || x % 22 === 6 || y % 22 === 6 || (x % 22 > 1 && x % 22 < 5 && y % 22 > 1 && y % 22 < 5));
      row += (finder ? ring : r % 3 === 0) ? "1" : "0";
    }
    rows.push(row);
  }
  return rows;
}

let speedTimer = 0;
let speedRow: Speed | null = null;
const SPEED_SAMPLE: Record<string, { latency: number; up: number; down: number; lan: boolean }> = {
  relay: { latency: 38.4, up: 11.6 * 1024 * 1024, down: 52.3 * 1024 * 1024, lan: false },
  bbbb: { latency: 3.2, up: 61.8 * 1024 * 1024, down: 74.5 * 1024 * 1024, lan: true },
  cccc: { latency: 81.7, up: 9.8 * 1024 * 1024, down: 10.4 * 1024 * 1024, lan: false },
};

function mockSpeed(target: string) {
  clearInterval(speedTimer);
  const d = devices.find((x) => x.id === target);
  const r = SPEED_SAMPLE[target] ?? SPEED_SAMPLE.cccc;
  const base: Speed = { target, name: d?.name ?? L("中转服务器", "Relay server"), phase: "latency", error: null, lan: r.lan, latency: null, up: null, down: null, rate: 0, progress: 0, note: null };
  const t0 = Date.now();
  const SPAN = 3000;
  speedRow = base;
  speedTimer = window.setInterval(() => {
    const t = Date.now() - t0;
    const jitter = () => 0.82 + Math.random() * 0.3;
    let s: Speed;
    if (t < 500) s = { ...base, progress: (t / 500) * 0.05 };
    else if (t < 500 + SPAN) s = { ...base, phase: "upload", latency: r.latency, rate: r.up * jitter(), progress: 0.05 + ((t - 500) / SPAN) * 0.475 };
    else if (t < 500 + 2 * SPAN) s = { ...base, phase: "download", latency: r.latency, up: r.up, rate: r.down * jitter(), progress: 0.525 + ((t - 500 - SPAN) / SPAN) * 0.475 };
    else {
      clearInterval(speedTimer);
      s = { ...base, phase: "done", latency: r.latency, up: r.up, down: r.down, progress: 1 };
    }
    speedRow = s;
    emit("cc:speed", s);
  }, 250);
}

export function mockApi(): Api {
  if (!q.has("still")) setInterval(() => initialized && !paused && arrive(), 6500);
  if (!q.has("still")) setInterval(tickTransfers, 250);
  if (q.has("revoked")) setTimeout(() => emit("cc:revoked", null), 300);
  if (q.has("speed"))
    setTimeout(() => {
      const r = SPEED_SAMPLE.relay;
      emit("cc:speed", { target: "relay", name: L("中转服务器", "Relay server"), phase: "done", error: null, lan: false, latency: r.latency, up: r.up, down: null, rate: 0, progress: 1, note: L("中转服务器版本较旧，升级后才能测下载速度", "The relay is out of date. Update it to test download speed") });
      const b = SPEED_SAMPLE.bbbb;
      emit("cc:speed", { target: "bbbb", name: PHONE, phase: "download", error: null, lan: true, latency: b.latency, up: b.up, down: null, rate: b.down * 0.93, progress: 0.71, note: null });
      emit("cc:speed", { target: "cccc", name: LAPTOP, phase: "failed", error: L("测速期间线路发生了变化，请重试", "The route changed during the test. Try again"), lan: false, latency: 81.7, up: null, down: null, rate: 0, progress: 0.3, note: null });
    }, 200);
  return {
    overview: async () => overview(),
    createGroup: async (a) => {
      await sleep(500);
      settings = { ...settings, deviceName: a.name };
      relayAddr = "";
      initialized = true;
      emit("cc:changed", "node");
    },
    joinGroup: async (a) => {
      if (!a.uri.startsWith("copycat://pair?")) throw L("这不是有效的 CopyCat 配对码", "This isn't a valid CopyCat pairing code");
      await sleep(700);
      emit("cc:join-sas", "482 913".replace(" ", ""));
      await sleep(2600);
      initialized = true;
      emit("cc:changed", "node");
    },
    createInvite: async () => {
      await sleep(300);
      setTimeout(() => emit("cc:pair-request", { name: `${PHONE} Pro`, platform: "android", sas: "305718" }), 5000);
      return { uri: "copycat://pair?v=1&id=c4y7imnr…", matrix: fakeQr() };
    },
    respondPairing: async () => {
      await sleep(300);
      emit("cc:changed", "status");
    },
    removeDevice: async (id) => {
      devices.splice(devices.findIndex((d) => d.id === id), 1);
      emit("cc:changed", "status");
    },
    leaveGroup: async () => {
      await sleep(600);
      initialized = false;
      history = [];
      emit("cc:changed", "node");
      return { peers: 1, relay: true };
    },
    copyItem: async (id) => {
      const it = history.find((h) => h.id === id);
      if (it) history = [{ ...it, id: String(++seq).padStart(32, "0"), time: Date.now(), mine: true, device: PC }, ...history.filter((h) => h.id !== id)];
      emit("cc:changed", "history");
    },
    forgetItem: async (id) => {
      history = history.filter((h) => h.id !== id);
      emit("cc:changed", "history");
    },
    clearHistory: async (everywhere) => {
      history = [];
      emit("cc:changed", "history");
      return everywhere ? devices.filter((d) => !d.me && (d.lan || d.relay)).length : 0;
    },
    itemImage: async () => IMG,
    setRelayEnabled: async (b) => {
      relayEnabled = b;
      settings = { ...settings, relayEnabled: b };
      emit("cc:changed", "status");
    },
    setupRelay: async (addr) => {
      await sleep(300);
      relayAddr = addr;
      relayKey = fakeKey();
      emit("cc:changed", "status");
      return fakeSetup();
    },
    relaySetup: async () => (relayAddr && relayKey ? fakeSetup() : null),
    exportRelay: async () => {
      await sleep(400);
      return "D:\\Downloads\\copycat-relay";
    },
    setRelayAddr: async (addr) => {
      relayAddr = addr;
      emit("cc:changed", "status");
    },
    removeRelay: async () => {
      relayAddr = "";
      relayKey = "";
      emit("cc:changed", "status");
    },
    setPaused: async (b) => {
      paused = b;
      emit("cc:changed", "status");
    },
    saveSettings: async (s) => {
      settings = s;
      emit("cc:changed", "settings");
    },
    networkChanged: async () => {},
    firewall: async () => ({ state: fw, public: fw !== "open" }),
    allowFirewall: async () => {
      await sleep(900);
      if (fw !== "blockAll") fw = "open";
      return { state: fw, public: true };
    },
    summarize: async (paths) => {
      await sleep(120);
      return { count: paths.length * 3 - 1, total: paths.length * 412 * MB, largest: 412 * MB };
    },
    mcpConfig: async () => JSON.stringify({ mcpServers: { copycat: { command: "C:\\CopyCat\\copycat-desktop.exe", args: ["--mcp"] } } }, null, 2),
    sendPaths: async (device, paths) => {
      const d = devices.find((x) => x.id === device)!;
      const t = transfer({
        outgoing: true,
        deviceId: d.id,
        device: d.name,
        platform: d.platform,
        files: paths.map((p) => ({ name: p.split("\\").pop()!, size: 71.3 * MB })),
        count: paths.length,
        total: paths.length * 71.3 * MB,
        done: 0,
        rate: d.lan ? 48 * MB : 9 * MB,
        state: "active",
        lan: d.lan,
        saved: [],
        dir: null,
        time: Date.now(),
        finished: null,
      });
      transfers = [t, ...transfers];
      emit("cc:transfer", t);
      return t.id;
    },
    cancelTransfer: async (id) => {
      const t = transfers.find((x) => x.id === id);
      if (t) {
        t.state = "cancelled";
        t.finished = Date.now();
        emit("cc:transfer", { ...t });
      }
    },
    speedTest: async (target) => {
      await sleep(80);
      mockSpeed(target);
    },
    cancelSpeedTest: async () => {
      clearInterval(speedTimer);
      if (speedRow) emit("cc:speed", { ...speedRow, phase: "cancelled" });
    },
    clearTransfers: async () => {
      transfers = transfers.filter((t) => ["active", "waiting", "asking", "preparing"].includes(t.state));
      emit("cc:changed", "transfers");
    },
    revealTransfer: async () => {},
    openReceiveDir: async () => {},
    pickFiles: async () => [L("C:\\Users\\me\\Pictures\\旅行照片.zip", "C:\\Users\\me\\Pictures\\Trip photos.zip")],
    pickFolder: async () => L("D:\\收件箱", "D:\\Inbox"),
    showSend: async () => {},
    takeSendPaths: async () => (q.has("selected") ? [L("C:\\Users\\me\\Desktop\\报价单.pdf", "C:\\Users\\me\\Desktop\\Quote.pdf"), L("C:\\Users\\me\\Pictures\\旅行照片", "C:\\Users\\me\\Pictures\\Trip photos")] : []),
    showMain: async () => {},
    onDrop: async (cb) => {
      const many = Array.from({ length: 14 }, (_, i) => `C:\\Users\\me\\Desktop\\${L("素材", "Footage")}\\${L("现场照片", "Site photo")}_${String(i + 1).padStart(2, "0")}${i === 3 ? L("_很长很长的文件名用来检查省略号是否正常显示_最终版", "_a very long file name that checks how the ellipsis behaves_final") : ""}.jpg`);
      const two = [L("C:\\Users\\me\\Desktop\\设计稿 v3", "C:\\Users\\me\\Desktop\\Design v3"), L("C:\\Users\\me\\Desktop\\会议录音.m4a", "C:\\Users\\me\\Desktop\\Meeting.m4a")];
      if (q.has("drop")) setTimeout(() => cb({ over: false, paths: q.get("drop") === "many" ? many : two }), 300);
      return () => {};
    },
    autostart: { get: async () => true, set: async () => {} },
    win: { minimize() {}, toggleMaximize() {}, hide() {}, startDrag() {} },
    on: async (event, cb) => {
      const set = listeners.get(event) ?? new Set();
      set.add(cb as (p: unknown) => void);
      listeners.set(event, set);
      return () => set.delete(cb as (p: unknown) => void);
    },
  };
}
