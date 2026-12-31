import { useCallback, useEffect, useLayoutEffect, useRef, useState } from "react";
import { Copy, FolderDown, FolderOpen, Gauge, Keyboard, Laptop, LogOut, Monitor, Plus, Search, Smartphone, Square, Trash2, X } from "lucide-react";
import { useApp } from "./App";
import type { Clip, Device, Firewall, RelaySetup, Settings, Speed } from "./api";
import { fmtSize, fmtTime, isCJK, kindLabel, otpDigits } from "./format";
import { tr } from "./i18n";
import { useFlip, useNudge, useSwipe } from "./motion";
import { mo, P } from "./spring";

export function ClipboardPage() {
  const { api, ov, toast } = useApp();
  const [q, setQ] = useState("");
  const list = q.trim()
    ? ov.history.filter((c) => (c.text ?? "").toLowerCase().includes(q.trim().toLowerCase()) || c.device.includes(q.trim()))
    : ov.history;
  const [head, ...rest] = list;
  const box = useRef<HTMLDivElement>(null);
  useFlip(box);

  const copy = async (c: Clip) => {
    try {
      await api.copyItem(c.id);
      toast(c.kind === "otp" ? tr("验证码 {0} 已复制", otpDigits(c.text ?? "")) : tr("已复制，并同步到其他设备"));
    } catch (e) {
      toast(String(e));
    }
  };
  const forget = (c: Clip) => api.forgetItem(c.id).catch((e) => toast(String(e)));

  return (
    <div className="page">
      <section className="hero">
        <div className="meta">
          <b>{head ? (head.mine ? tr("本机复制") : tr("来自 {0}", head.device)) : tr("剪贴板")}</b>
          <span className="mono">{head ? `${kindLabel(head.kind)} · ${fmtTime(head.time)}` : ""}</span>
        </div>
        <HeroBody clip={head ?? null} searching={!!q.trim()} />
        <Rule trigger={head?.id ?? ""} />
        <div className="actions">
          {head && (
            <>
              <button onClick={() => copy(head)}><Copy />{tr("复制")}</button>
              <button onClick={() => forget(head)}><Trash2 />{tr("删除")}</button>
            </>
          )}
          <span className="hint">{head ? (head.kind === "image" ? fmtSize(head.size) : tr("{0} 字", head.chars)) : ""}</span>
        </div>
      </section>
      <div className="list-head">
        <span>No.</span>
        <label className="search">
          <Search size={13} />
          <input value={q} onChange={(e) => setQ(e.target.value)} placeholder={tr("搜索历史")} spellCheck={false} />
          {q && <button onClick={() => setQ("")} aria-label={tr("清除搜索")}><X size={12} /></button>}
        </label>
        <span>{tr("来源")}</span>
        <span style={{ textAlign: "right" }}>{tr("时间")}</span>
      </div>
      <div className="list" ref={box}>
        {rest.map((c, i) => (
          <Row key={c.id} clip={c} index={i + 2} onCopy={() => copy(c)} onForget={() => forget(c)} />
        ))}
        {rest.length === 0 && head && <div className="list-empty">{q ? tr("没有更多匹配的内容") : tr("更早的内容会出现在这里")}</div>}
      </div>
    </div>
  );
}

function Rule({ trigger }: { trigger: string }) {
  const ref = useRef<HTMLDivElement>(null);
  const first = useRef(true);
  useLayoutEffect(() => {
    const m = mo(ref.current!);
    if (first.current) {
      first.current = false;
      return;
    }
    m.SX.set(0);
    m.SX.to(1, P.rule);
  }, [trigger]);
  return <div className="rule" ref={ref} />;
}

function HeroBody({ clip, searching }: { clip: Clip | null; searching: boolean }) {
  const [shown, setShown] = useState<{ clip: Clip | null; key: string }[]>([{ clip, key: clip?.id ?? "empty" }]);
  const key = clip?.id ?? "empty";
  const first = useRef(true);
  useEffect(() => {
    if (first.current) {
      first.current = false;
      return;
    }
    setShown((s) => (s[s.length - 1].key === key ? s : [...s.slice(-1), { clip, key }]));
  }, [key, clip]);
  return (
    <div className="hero-body">
      {shown.map((s, i) => (
        <HeroItem
          key={s.key}
          clip={s.clip}
          searching={searching}
          leaving={i < shown.length - 1}
          animate={shown.length > 1}
          onGone={() => setShown((x) => x.filter((y) => y.key !== s.key))}
        />
      ))}
    </div>
  );
}

function HeroItem(props: { clip: Clip | null; searching: boolean; leaving: boolean; animate: boolean; onGone(): void }) {
  const { clip, leaving, animate, onGone, searching } = props;
  const ref = useRef<HTMLDivElement>(null);
  const { api } = useApp();
  const [img, setImg] = useState<string | null>(null);
  const gone = useRef(onGone);
  gone.current = onGone;
  useLayoutEffect(() => {
    if (!animate) return;
    const m = mo(ref.current!);
    m.Y.set(-90);
    m.O.set(0);
    m.Y.to(0, P.bouncy);
    m.O.to(1, P.gentle);
  }, []);
  useLayoutEffect(() => {
    if (!leaving) return;
    const m = mo(ref.current!);
    m.Y.to(60, P.snappy);
    m.O.to(0, P.snappy).then(() => gone.current());
  }, [leaving]);
  useEffect(() => {
    setImg(null);
    if (clip?.hasImage && !clip.pending) api.itemImage(clip.id).then(setImg).catch(() => {});
  }, [clip?.id, clip?.hasImage, clip?.pending, api]);

  if (!clip) {
    return (
      <div className="hero-empty" ref={ref}>
        {searching ? tr("没有匹配的内容。") : <>{tr("复制任何内容，")}<br />{tr("它会出现在这里。")}</>}
      </div>
    );
  }
  const text = clip.text ?? "";
  if (clip.kind === "image") {
    return (
      <div className="hero-text image" ref={ref}>
        {img && <img src={img} alt="" draggable={false} />}
        {clip.pending && <span className="pending">{tr("尚未下载到本机")}<br />{tr("复制时从其他设备取回")}</span>}
        <span className="cap">{tr("图片")}<span className="mono">PNG · {fmtSize(clip.size)}</span></span>
      </div>
    );
  }
  if (clip.kind === "otp") return <div className="hero-text otp" ref={ref}>{otpDigits(text)}</div>;
  const cls = clip.kind === "code" ? "code" : clip.kind === "link" ? "link" : isCJK(text) ? "cjk" : "";
  return <div className={`hero-text ${cls}`} ref={ref}>{text.slice(0, 160)}</div>;
}

function Row({ clip, index, onCopy, onForget }: { clip: Clip; index: number; onCopy(): void; onForget(): void }) {
  const ref = useRef<HTMLDivElement>(null);
  const tx = useRef<HTMLSpanElement>(null);
  useSwipe(ref, onForget, () => {
    const m = mo(ref.current!);
    m.X.set(10);
    m.X.to(0, P.wobbly);
    onCopy();
  });
  useEffect(() => {
    const el = ref.current!;
    const m = () => mo(tx.current!);
    const enter = () => m().X.to(10, P.bouncy);
    const leave = () => m().X.to(0, P.bouncy);
    el.addEventListener("pointerenter", enter);
    el.addEventListener("pointerleave", leave);
    return () => {
      el.removeEventListener("pointerenter", enter);
      el.removeEventListener("pointerleave", leave);
    };
  }, []);
  const mono = clip.kind === "code" || clip.kind === "link";
  const label = clip.kind === "otp" ? "OTP" : clip.kind === "image" ? "IMG" : null;
  const text =
    clip.kind === "image" ? (clip.pending ? tr("图片 · {0} · 未下载", fmtSize(clip.size)) : tr("图片 · {0}", fmtSize(clip.size))) : (clip.text ?? "").replace(/\s+/g, " ");
  return (
    <div className="row" ref={ref} data-id={clip.id} title={tr("单击复制 · 向左滑动删除")}>
      <span className="ix">{String(index).padStart(2, "0")}</span>
      <span className={`tx ${mono ? "mono" : ""}`} ref={tx}>
        {label && <span className="k">{label}</span>}
        {text}
      </span>
      <span className="dv">{clip.mine ? tr("本机") : clip.device}</span>
      <span className="tm">{fmtTime(clip.time)}</span>
      <Trash2 className="bin" />
    </div>
  );
}

const DevIcon = ({ d }: { d: Device }) =>
  d.platform === "android" ? <Smartphone /> : d.platform === "windows" && /笔记本|laptop/i.test(d.name) ? <Laptop /> : <Monitor />;

export function DevicesPage() {
  const { ov } = useApp();
  const box = useRef<HTMLDivElement>(null);
  useFlip(box, "right");
  return (
    <div className="page">
      <div className="meta"><b>{tr("设备组")}</b><span className="mono">{ov.relay?.addr || tr("仅局域网")}</span></div>
      <h1 className="page-title" style={{ marginTop: 14 }}>{tr("设备")}</h1>
      <p className="page-sub">{tr("设备之间的所有内容都经过端到端加密；中转服务器只转发无法解读的密文。移除设备会立即生效，被移除的设备无法用原来的身份重新加入。")}</p>
      <div className="scroll" style={{ marginTop: 26 }}>
        <Topology />
        <div ref={box}>
          {ov.devices.map((d, i) => (
            <DeviceRow key={d.id} d={d} index={i + 1} />
          ))}
        </div>
        <SpeedPanel />
        <InvitePanel />
      </div>
    </div>
  );
}

function Topology() {
  const { ov } = useApp();
  const ref = useRef<SVGSVGElement>(null);
  const [W, setW] = useState(880);
  const [names, setNames] = useState({ me: 110, peer: 180, st: 36 });
  const me = ov.devices.find((d) => d.me);
  const others = ov.devices.filter((d) => !d.me);
  const shown = !!me && others.length > 0;
  const measure = useCallback(() => {
    const el = ref.current;
    if (!el) return;
    const len = (sel: string) =>
      Math.max(0, ...Array.from(el.querySelectorAll<SVGTextElement>(sel), (t) => Math.ceil(t.getComputedTextLength())));
    const next = { me: len(".nd.me text"), peer: len(".nd.peer text.nm"), st: len(".nd.peer text.st") };
    setNames((cur) => (next.me && next.peer && (next.me !== cur.me || next.peer !== cur.peer || next.st !== cur.st) ? next : cur));
  }, []);
  useLayoutEffect(measure);
  useLayoutEffect(() => {
    const el = ref.current;
    if (!el) return;
    const ro = new ResizeObserver(() => {
      setW(Math.max(480, Math.round(el.getBoundingClientRect().width)));
      measure();
    });
    ro.observe(el);
    let alive = true;
    const onVis = () => document.visibilityState === "visible" && measure();
    document.fonts.ready.then(() => alive && measure());
    document.fonts.addEventListener("loadingdone", measure);
    document.addEventListener("visibilitychange", onVis);
    return () => {
      alive = false;
      ro.disconnect();
      document.fonts.removeEventListener("loadingdone", measure);
      document.removeEventListener("visibilitychange", onVis);
    };
  }, [measure, shown]);
  if (!shown) return null;
  const ROW = 44;
  const top = 64;
  const H = top + (others.length - 1) * ROW + 22;
  const meY = top + ((others.length - 1) * ROW) / 2;
  const STATUS = Math.max(64, names.st + 28);
  const x1 = Math.min(names.me + 12, W * 0.3);
  const x2 = Math.max(x1 + 160, W - STATUS - 22 - names.peer);
  const relay = { x: Math.round((x1 + x2) / 2), y: 26 };
  const relayOn = !!ov.relay?.connected;
  const relayLabel = ov.relay?.configured ? (ov.relay.enabled ? (relayOn ? tr("中转服务器 · 已连接") : tr("中转服务器 · 连接中")) : tr("中转服务器 · 已关闭")) : tr("仅局域网");
  return (
    <svg className="topo" ref={ref} width="100%" height={H} viewBox={`0 0 ${W} ${H}`} role="img" aria-label={tr("设备连接拓扑")}>
      {others.map((d, i) => {
        const y = top + i * ROW;
        if (d.lan) {
          const mid = (x1 + x2) / 2;
          return <path key={d.id} className="ln lan" d={`M${x1 + 6},${meY} C${mid},${meY} ${mid},${y} ${x2},${y}`} />;
        }
        if (d.relay) return <polyline key={d.id} className="ln relay" points={`${x1 + 6},${meY} ${relay.x},${relay.y + 6} ${x2},${y}`} />;
        return <line key={d.id} className="ln off" x1={x1 + 6} y1={meY} x2={x2} y2={y} />;
      })}
      <g className={`nd hub ${relayOn ? "on" : ""}`}>
        <rect x={relay.x - 6} y={relay.y} width={12} height={12} />
        <text x={relay.x} y={relay.y - 10} textAnchor="middle">{relayLabel}</text>
      </g>
      <g className="nd me">
        <rect x={x1} y={meY - 6} width={12} height={12} />
        <text x={x1 - 12} y={meY + 5} textAnchor="end">{me.name}</text>
      </g>
      {others.map((d, i) => {
        const y = top + i * ROW;
        const state = d.lan ? "lan" : d.relay ? "relay" : "off";
        return (
          <g key={d.id} className={`nd peer ${state}`}>
            <rect x={x2} y={y - 6} width={12} height={12} />
            <text className="nm" x={x2 + 22} y={y + 5}>{d.name}</text>
            <text className="st" x={W} y={y + 5} textAnchor="end">{{ lan: tr("局域网"), relay: tr("经中转"), off: tr("离线") }[state]}</text>
          </g>
        );
      })}
    </svg>
  );
}

function DeviceRow({ d, index }: { d: Device; index: number }) {
  const { api, toast, refresh } = useApp();
  const [confirm, setConfirm] = useState(false);
  useEffect(() => {
    if (!confirm) return;
    const t = setTimeout(() => setConfirm(false), 3000);
    return () => clearTimeout(t);
  }, [confirm]);
  const path = d.me ? "me" : d.lan ? "lan" : d.relay ? "relay" : "off";
  const pathLabel = { me: tr("本机"), lan: tr("局域网直连"), relay: tr("经中转"), off: tr("离线") }[path];
  return (
    <div className="dev-row" data-id={d.id}>
      <span className="ix">{String(index).padStart(2, "0")}</span>
      <div className="nm">
        {d.name}
        <small>
          <DevIcon d={d} /> {d.platform.toUpperCase()} · {d.short}
        </small>
      </div>
      <div className={`path ${path}`}><span className="sq" />{pathLabel}</div>
      {d.me ? (
        <span />
      ) : (
        <button
          className={`op ${confirm ? "confirm" : ""}`}
          onClick={async () => {
            if (!confirm) return setConfirm(true);
            try {
              await api.removeDevice(d.id);
              toast(tr("已移除“{0}”", d.name));
            } catch (e) {
              toast(String(e));
            }
            refresh();
          }}
        >
          <Trash2 />
          {confirm ? tr("确认移除？") : tr("移除")}
        </button>
      )}
    </div>
  );
}

type SpeedRowData = { target: string; name: string; sub: string; path: "lan" | "relay" | "off"; ready: boolean; why: string };

const speedDone = (s?: Speed) => !s || ["done", "failed", "cancelled"].includes(s.phase);

function mbs(b: number): string {
  const v = b / 1024 / 1024;
  return v >= 100 ? v.toFixed(0) : v >= 10 ? v.toFixed(1) : v.toFixed(2);
}

function SpeedCell({ value, live, unit, mbps }: { value: number | null; live: boolean; unit: "ms" | "MB/s"; mbps?: boolean }) {
  if (value == null) return <div className={`sp-v none ${live ? "live" : ""}`}>—</div>;
  const text = unit === "ms" ? (value >= 100 ? value.toFixed(0) : value.toFixed(1)) : mbs(value);
  return (
    <div className={`sp-v ${live ? "live" : ""}`}>
      <b>{text}</b>
      <i>{unit}</i>
      {mbps && <small>≈ {Math.round((value * 8) / 1e6)} Mbps</small>}
    </div>
  );
}

function SpeedPanel() {
  const { api, ov, speeds, toast } = useApp();
  const relay = ov.relay;
  const rows: SpeedRowData[] = [
    ...(relay?.configured
      ? [{ target: "relay", name: tr("中转服务器"), sub: relay.addr, path: relay.connected ? "relay" : "off", ready: relay.connected, why: relay.enabled ? tr("未连接") : tr("已关闭") } as SpeedRowData]
      : []),
    ...ov.devices
      .filter((d) => !d.me)
      .map(
        (d): SpeedRowData => ({
          target: d.id,
          name: d.name,
          sub: d.lan ? tr("局域网直连") : d.relay ? tr("经中转") : tr("离线"),
          path: d.lan ? "lan" : d.relay ? "relay" : "off",
          ready: d.lan || d.relay,
          why: tr("离线"),
        }),
      ),
  ];
  if (!rows.length) return null;
  const busy = rows.some((r) => !speedDone(speeds[r.target]));
  const start = async (target: string) => {
    try {
      await api.speedTest(target);
    } catch (e) {
      toast(String(e));
    }
  };
  return (
    <section className="speed">
      <h4>
        <span>{tr("测速")}</span>
        <span className="mono">{tr("延迟 · 上传 · 下载")}</span>
      </h4>
      <p className="speed-sub">{tr("测出当前线路上文件传输能达到的速度。设备之间走与文件传输相同的加密通道和流量控制；到中转服务器测的是本机与服务器之间的上下行。每项约 13 秒，期间会占满带宽。")}</p>
      <div className="sp-head">
        <span />
        <span>{tr("对象")}</span>
        <span>{tr("延迟")}</span>
        <span>{tr("上传")}</span>
        <span>{tr("下载")}</span>
        <span />
      </div>
      {rows.map((r, i) => (
        <SpeedRow key={r.target} r={r} index={i + 1} s={speeds[r.target]} busy={busy} onStart={() => start(r.target)} onStop={() => api.cancelSpeedTest()} />
      ))}
    </section>
  );
}

function SpeedRow({ r, index, s, busy, onStart, onStop }: { r: SpeedRowData; index: number; s?: Speed; busy: boolean; onStart(): void; onStop(): void }) {
  const running = !speedDone(s);
  const bar = useRef<HTMLDivElement>(null);
  useEffect(() => {
    if (bar.current) bar.current.style.transform = `scaleX(${running && s ? Math.max(0.02, s.progress) : 0})`;
  }, [running, s]);
  const up = s?.phase === "upload" ? s.rate : (s?.up ?? null);
  const down = s?.phase === "download" ? s.rate : (s?.down ?? null);
  const via = s && running && r.target !== "relay" ? (s.lan ? tr("局域网直连") : tr("经中转")) : r.sub;
  const msg = s?.phase === "failed" ? s.error : s?.phase === "cancelled" ? tr("已取消") : s?.note;
  return (
    <div className={`sp-row ${running ? "on" : ""}`}>
      <span className="ix">{String(index).padStart(2, "0")}</span>
      <div className="nm">
        {r.name}
        <small className={`path ${r.path}`}>
          <span className="sq" />
          {via}
        </small>
      </div>
      <SpeedCell value={s?.latency ?? null} live={s?.phase === "latency"} unit="ms" />
      <SpeedCell value={up} live={s?.phase === "upload"} unit="MB/s" mbps />
      <SpeedCell value={down} live={s?.phase === "download"} unit="MB/s" mbps />
      {running ? (
        <button className="op stop" onClick={onStop}>
          <Square />
          {tr("停止")}
        </button>
      ) : (
        <button className="op" disabled={!r.ready || busy} onClick={onStart}>
          <Gauge />
          {r.ready ? (s ? tr("重测") : tr("测速")) : r.why}
        </button>
      )}
      {msg && <em className={`sp-msg ${s?.phase === "failed" ? "err" : ""}`}>{msg}</em>}
      <div className="bar" ref={bar} />
    </div>
  );
}

const INVITE_TTL = 120;

function QrCode({ matrix }: { matrix: string[] }) {
  const n = matrix.length;
  let d = "";
  matrix.forEach((row, y) => {
    for (let x = 0; x < row.length; x++) if (row[x] === "1") d += `M${x} ${y}h1v1h-1z`;
  });
  return (
    <div className="qr">
      <svg viewBox={`0 0 ${n} ${n}`} shapeRendering="crispEdges" role="img" aria-label={tr("配对二维码")}>
        <rect width={n} height={n} fill="#fff" />
        <path d={d} fill="#0a0a0a" />
      </svg>
    </div>
  );
}

function FirewallNote() {
  const { api, toast } = useApp();
  const [fw, setFw] = useState<Firewall | null>(null);
  const [busy, setBusy] = useState(false);
  useEffect(() => {
    api.firewall().then(setFw, () => {});
  }, [api]);
  if (!fw || fw.state === "open") return null;
  const all = fw.state === "blockAll";
  return (
    <div className="fw">
      <div>
        <b>{all ? tr("当前网络阻止所有传入连接") : tr("Windows 防火墙会拦下其他设备")}</b>
        <span>
          {all
            ? tr("请在“Windows 安全中心 → 防火墙和网络保护”中取消“阻止所有传入连接”，或先配置中转服务器。")
            : tr("同一局域网内的设备也连不上本机。放行仅对 CopyCat 生效。")}
        </span>
      </div>
      {!all && (
        <button
          className="btn-ghost"
          disabled={busy}
          onClick={async () => {
            setBusy(true);
            try {
              const r = await api.allowFirewall();
              setFw(r);
              if (r.state === "open") toast(tr("已放行，同一局域网内的设备可以直接连接"));
            } catch (e) {
              if (String(e) !== tr("已取消")) toast(String(e));
            } finally {
              setBusy(false);
            }
          }}
        >
          {busy ? tr("等待确认…") : tr("放行")}
        </button>
      )}
    </div>
  );
}

function InvitePanel() {
  const { api, toast } = useApp();
  const [inv, setInv] = useState<{ uri: string; matrix: string[]; at: number } | null>(null);
  const [left, setLeft] = useState(INVITE_TTL);
  const panel = useRef<HTMLDivElement>(null);
  const bar = useRef<HTMLDivElement>(null);
  const addBtn = useRef<HTMLButtonElement>(null);
  useNudge(addBtn, 0);

  useEffect(() => {
    if (!inv) return;
    const t = setInterval(() => {
      const l = Math.max(0, INVITE_TTL - Math.floor((Date.now() - inv.at) / 1000));
      setLeft(l);
      if (l === 0) setInv(null);
    }, 250);
    return () => clearInterval(t);
  }, [inv]);

  useLayoutEffect(() => {
    if (!inv || !panel.current) return;
    const m = mo(panel.current);
    m.Y.set(40);
    m.O.set(0);
    m.Y.to(0, P.bouncy);
    m.O.to(1, P.gentle);
    const b = bar.current!;
    b.style.transition = "none";
    b.style.transform = "scaleX(1)";
    requestAnimationFrame(() => {
      b.style.transition = `transform ${INVITE_TTL}s linear`;
      b.style.transform = "scaleX(0)";
    });
  }, [inv]);

  if (!inv) {
    return (
      <div style={{ marginTop: 28 }}>
        <button
          ref={addBtn}
          className="btn-primary"
          onClick={async () => {
            try {
              const r = await api.createInvite();
              setInv({ ...r, at: Date.now() });
              setLeft(INVITE_TTL);
            } catch (e) {
              toast(String(e));
            }
          }}
        >
          <Plus /> {tr("添加设备")}
        </button>
      </div>
    );
  }
  return (
    <div className="invite" ref={panel}>
      <QrCode matrix={inv.matrix} />
      <div>
        <div className="meta"><b>{tr("配对码")}</b><span className="mono">{tr("单次有效")}</span></div>
        <h3 style={{ marginTop: 10 }}>{tr("用新设备扫描二维码")}</h3>
        <p>
          {tr("手机：打开 CopyCat，点“扫描电脑上的二维码”。")}<br />
          {tr("电脑：复制下面的配对码，在新电脑上选择“加入设备组”并粘贴。")}<br />
          {tr("对方连上后，这里会弹出确认码，请核对两边一致再同意。")}
        </p>
        <FirewallNote />
        <div className="ttl" ref={bar} />
        <div className="ttl-label">
          <span>{tr("剩余 {0} 秒", left)}</span>
          <span style={{ display: "flex", gap: 16 }}>
            <button
              onClick={async () => {
                await navigator.clipboard.writeText(inv.uri).catch(() => {});
                toast(tr("配对码已复制（不会同步到其他设备）"));
              }}
            >
              {tr("复制配对码")}
            </button>
            <button onClick={() => setInv(null)}>{tr("取消")}</button>
          </span>
        </div>
        <div className="uri">{inv.uri}</div>
      </div>
    </div>
  );
}

function Toggle({ on, onChange, disabled }: { on: boolean; onChange(v: boolean): void; disabled?: boolean }) {
  const knob = useRef<HTMLElement>(null);
  const first = useRef(true);
  useLayoutEffect(() => {
    const m = mo(knob.current!);
    if (first.current) {
      first.current = false;
      m.X.set(on ? 22 : 0);
    } else {
      m.X.to(on ? 22 : 0, P.bouncy);
      m.SX.set(1.5);
      m.SX.to(1, P.wobbly);
    }
  }, [on]);
  return (
    <button className={`toggle ${on ? "on" : ""}`} onClick={() => !disabled && onChange(!on)} role="switch" aria-checked={on} style={disabled ? { opacity: 0.4 } : undefined}>
      <i ref={knob} />
    </button>
  );
}

function SetRow({ title, desc, sub, disabled, children }: { title: string; desc?: string; sub?: boolean; disabled?: boolean; children: React.ReactNode }) {
  return (
    <div className={`set-row${sub ? " sub" : ""}${disabled ? " off" : ""}`}>
      <div className="l">
        <b>{title}</b>
        {desc && <span>{desc}</span>}
      </div>
      {children}
    </div>
  );
}

const MODS: [keyof KeyboardEvent, string][] = [
  ["ctrlKey", "Ctrl"],
  ["altKey", "Alt"],
  ["shiftKey", "Shift"],
  ["metaKey", "Super"],
];

function comboOf(e: React.KeyboardEvent): string | null {
  const code = e.code;
  if (/^(Control|Alt|Shift|Meta|OS)/.test(code) || !code) return null;
  const key = code.replace(/^Key/, "").replace(/^Digit/, "");
  const mods = MODS.filter(([k]) => e[k as "ctrlKey"]).map(([, n]) => n);
  if (!mods.length && !/^F\d+$/.test(key)) return null;
  return [...mods, key].join("+");
}

function HotkeyInput({ value, onChange }: { value: string; onChange(v: string): void }) {
  const [rec, setRec] = useState(false);
  return (
    <button
      className={`hotkey ${rec ? "rec" : ""}`}
      onClick={() => setRec(true)}
      onBlur={() => setRec(false)}
      onKeyDown={(e) => {
        if (!rec) return;
        e.preventDefault();
        if (e.key === "Escape") return setRec(false);
        if (e.key === "Backspace" && !e.ctrlKey && !e.altKey && !e.shiftKey) {
          setRec(false);
          return onChange("");
        }
        const c = comboOf(e);
        if (c) {
          setRec(false);
          onChange(c);
        }
      }}
    >
      <Keyboard />
      {rec ? tr("请按下组合键…") : value || tr("未设置")}
    </button>
  );
}

function MbInput({ value, onChange }: { value: number; onChange(v: number): void }) {
  const [v, setV] = useState(String(value));
  useEffect(() => setV(String(value)), [value]);
  const commit = () => {
    const n = Math.max(0, Math.min(100000, Math.round(Number(v))));
    if (Number.isFinite(n) && n !== value) onChange(n);
    else setV(String(value));
  };
  return (
    <span className="mb-input">
      <input value={v} inputMode="numeric" onChange={(e) => setV(e.target.value.replace(/\D/g, ""))} onBlur={commit} onKeyDown={(e) => e.key === "Enter" && commit()} />
      MB
    </span>
  );
}

function LimitInput({ value, fallback, onChange }: { value: number; fallback: number; onChange(v: number): void }) {
  return (
    <span className="limit-input">
      {value > 0 && <MbInput value={value} onChange={onChange} />}
      <Toggle on={value > 0} onChange={(v) => onChange(v ? fallback : 0)} />
    </span>
  );
}

function ConfirmButton({
  label,
  confirmLabel = tr("确认清空？"),
  icon = <Trash2 />,
  onConfirm,
}: {
  label: string;
  confirmLabel?: string;
  icon?: React.ReactNode;
  onConfirm(): Promise<void>;
}) {
  const { toast } = useApp();
  const [confirm, setConfirm] = useState(false);
  useEffect(() => {
    if (!confirm) return;
    const t = setTimeout(() => setConfirm(false), 3000);
    return () => clearTimeout(t);
  }, [confirm]);
  return (
    <button
      className="danger"
      onClick={async () => {
        if (!confirm) return setConfirm(true);
        setConfirm(false);
        await onConfirm().catch((e) => toast(String(e)));
      }}
    >
      {icon}
      {confirm ? confirmLabel : label}
    </button>
  );
}

const ADDR_RE = /^[A-Za-z0-9.\-[\]:]+:\d{1,5}$/;

function RelaySection() {
  const { api, ov, toast, refresh } = useApp();
  const relay = ov.relay;
  const configured = !!relay?.configured;
  const [setup, setSetup] = useState<RelaySetup | null>(null);
  const [deploy, setDeploy] = useState(false);
  const [editing, setEditing] = useState(false);
  const [addr, setAddr] = useState("");
  const [busy, setBusy] = useState(false);
  const [arm, setArm] = useState<"regen" | "remove" | null>(null);

  useEffect(() => {
    if (!configured) return setSetup(null);
    api.relaySetup().then(setSetup).catch(() => setSetup(null));
  }, [api, configured, relay?.addr]);
  useEffect(() => {
    if (!arm) return;
    const t = setTimeout(() => setArm(null), 3000);
    return () => clearTimeout(t);
  }, [arm]);

  const run = async (f: () => Promise<void>) => {
    setBusy(true);
    try {
      await f();
      refresh();
    } catch (e) {
      toast(String(e));
    } finally {
      setBusy(false);
    }
  };
  const generate = (a: string) =>
    run(async () => {
      const r = await api.setupRelay(a.trim());
      setSetup(r);
      setDeploy(true);
      setEditing(false);
      setAddr("");
    });
  const saveAddr = () =>
    run(async () => {
      await api.setRelayAddr(addr.trim());
      setEditing(false);
      toast(tr("中转地址已修改，服务器上无需改动"));
    });
  const submit = () => (editing ? saveAddr() : generate(addr));
  const valid = ADDR_RE.test(addr.trim());

  return (
    <>
      <SetRow
        title={tr("中转服务器")}
        desc={
          configured
            ? tr("跨网络同步经过这台服务器转发，它只能看到密文。配置会自动同步到设备组中的其他设备。")
            : tr("不配置也能在同一局域网内同步。需要跨网络同步时，填写 VPS 的域名或 IP 与端口，生成部署密钥。")
        }
      >
        {!configured || editing ? (
          <span className="relay-edit">
            <input
              value={addr}
              placeholder="relay.example.com:8443"
              spellCheck={false}
              autoFocus={editing}
              onChange={(e) => setAddr(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === "Enter" && valid && !busy) submit();
                if (e.key === "Escape" && editing) setEditing(false);
              }}
            />
            <button className="go" disabled={busy || !valid} onClick={submit}>{editing ? tr("保存") : tr("生成部署密钥")}</button>
            {editing && <button onClick={() => setEditing(false)}>{tr("取消")}</button>}
          </span>
        ) : (
          <div className="dir">
            <span className={`relay-v ${relay!.connected ? "ok" : ""}`}>
              {relay!.addr}
              <i>{relay!.connected ? tr("已连接") : relay!.enabled ? tr("连接中") : tr("本机已关闭")}</i>
            </span>
            <span className="dir-ops">
              {setup && <button onClick={() => setDeploy(!deploy)}>{deploy ? tr("收起部署配置") : tr("部署配置")}</button>}
              <button onClick={() => { setAddr(relay!.addr); setEditing(true); }}>{tr("修改地址")}</button>
              <button
                className={arm === "regen" ? "armed" : ""}
                disabled={busy}
                onClick={() => (arm === "regen" ? (setArm(null), generate(relay!.addr)) : setArm("regen"))}
              >
                {arm === "regen" ? tr("旧密钥将失效，确认？") : tr("重新生成密钥")}
              </button>
              <button
                className={arm === "remove" ? "armed" : ""}
                disabled={busy}
                onClick={() =>
                  arm === "remove"
                    ? (setArm(null), run(async () => { await api.removeRelay(); setDeploy(false); toast(tr("已停用中转服务器，只在局域网内同步")); }))
                    : setArm("remove")
                }
              >
                {arm === "remove" ? tr("确认停用？") : tr("停用")}
              </button>
            </span>
          </div>
        )}
      </SetRow>
      {deploy && setup && <RelayDeploy setup={setup} onClose={() => setDeploy(false)} />}
      {configured && (
        <SetRow title={tr("本机使用中转服务器")} desc={tr("只影响本机：关闭后本机只在同一局域网内同步（仅局域网模式）。")}>
          <Toggle on={!!relay?.enabled} onChange={async (v) => { await api.setRelayEnabled(v); refresh(); }} />
        </SetRow>
      )}
    </>
  );
}

function RelayDeploy({ setup, onClose }: { setup: RelaySetup; onClose(): void }) {
  const { api, toast } = useApp();
  const panel = useRef<HTMLDivElement>(null);
  const [exporting, setExporting] = useState(false);
  const port = setup.addr.split(":").pop();
  useLayoutEffect(() => {
    const m = mo(panel.current!);
    m.Y.set(24);
    m.O.set(0);
    m.Y.to(0, P.bouncy);
    m.O.to(1, P.gentle);
  }, []);
  const copy = async (text: string, done: string) => {
    await navigator.clipboard.writeText(text).catch(() => {});
    toast(done);
  };
  const exportPack = async () => {
    setExporting(true);
    try {
      const dir = await api.exportRelay();
      if (dir) toast(tr("部署包已导出到 {0}", dir));
    } catch (e) {
      toast(String(e));
    } finally {
      setExporting(false);
    }
  };
  return (
    <div className="deploy" ref={panel}>
      <div className="meta"><b>{tr("部署")}</b><span className="mono">COPYCAT_RELAY_KEY</span></div>
      <h3>{tr("把中转部署到 VPS 上")}</h3>
      <ol className="steps">
        <li><b>01</b>{tr("点“导出部署包”，得到 copycat-relay 文件夹：里面有 Linux 版中转程序、setup.sh 和填好端口 {0} 与密钥的 compose.yml。", port ?? "")}</li>
        <li><b>02</b>{tr("把整个文件夹上传到 VPS（scp、WinSCP 都行），在文件夹里运行 bash setup.sh。装有 Docker 时用 Docker 运行，拉不到镜像就用包里的程序在本机构建；没有 Docker 时安装为系统服务。")}</li>
        <li><b>03</b>{tr("在云服务商的安全组放行 UDP 与 TCP {0} 端口；域名托管在 Cloudflare 时要设为“仅 DNS”。", port ?? "")}</li>
      </ol>
      <div className="key">{setup.key}</div>
      <div className="ops">
        <button className="btn-primary" disabled={exporting} onClick={exportPack}><FolderDown /> {exporting ? tr("正在导出…") : tr("导出部署包")}</button>
        <button className="btn-ghost" onClick={() => copy(setup.compose, tr("compose.yml 已复制（不会同步到其他设备）"))}>{tr("复制 compose.yml")}</button>
        <button className="btn-ghost" onClick={() => copy(setup.key, tr("密钥已复制（不会同步到其他设备）"))}>{tr("复制密钥")}</button>
        <button className="btn-ghost" onClick={onClose}>{tr("收起")}</button>
      </div>
      <p className="note">{tr("密钥就是服务器的身份，只保存在本机，部署包里也带着它，请勿外传。重新生成后旧密钥立即失效，需要重新导出部署包并在服务器上再运行一次 setup.sh。")}</p>
    </div>
  );
}

function AppChips({ apps, placeholder, onChange }: { apps: string[]; placeholder: string; onChange(v: string[]): void }) {
  const [v, setV] = useState("");
  return (
    <div className="chips">
      {apps.map((a) => (
        <span className="chip" key={a}>
          {a}
          <button onClick={() => onChange(apps.filter((x) => x !== a))} aria-label={tr("移除 {0}", a)}><X /></button>
        </span>
      ))}
      <span className="chip-add">
        <input
          value={v}
          placeholder={placeholder}
          spellCheck={false}
          onChange={(e) => setV(e.target.value)}
          onKeyDown={(e) => {
            const t = v.trim();
            if (e.key === "Enter" && t && !apps.some((x) => x.toLowerCase() === t.toLowerCase())) {
              onChange([...apps, t]);
              setV("");
            }
          }}
        />
      </span>
    </div>
  );
}

export function SettingsPage() {
  const { api, ov, toast, refresh } = useApp();
  const s = ov.settings;
  const [autostart, setAutostart] = useState<boolean | null>(null);
  const shotPhones = ov.devices.filter((d) => !d.me && d.screenshots && (d.relay || d.lan));
  useEffect(() => {
    api.autostart.get().then(setAutostart).catch(() => setAutostart(false));
  }, [api]);
  const latest = useRef(s);
  useEffect(() => {
    latest.current = s;
  }, [s]);
  const save = async (patch: Partial<Settings>, note?: string) => {
    latest.current = { ...latest.current, ...patch };
    try {
      await api.saveSettings(latest.current);
      if (note) toast(note);
      refresh();
    } catch (e) {
      latest.current = s;
      toast(String(e));
    }
  };
  const me = ov.me;
  const relay = ov.relay;
  const relayState = !relay?.configured ? "LAN ONLY" : relay.connected ? "ONLINE" : "OFFLINE";

  return (
    <div className="page">
      <div className="meta"><b>{tr("偏好")}</b><span className="mono">v{__APP_VERSION__}</span></div>
      <h1 className="page-title" style={{ marginTop: 14 }}>{tr("设置")}</h1>
      <div className="scroll" style={{ marginTop: 16 }}>
        <div className="set-group">
          <h4><span>{tr("连接")}</span><span className="mono">{relayState}</span></h4>
          <RelaySection />
          <SetRow title={tr("局域网直连")} desc={ov.lanPort ? tr("同一网络下设备直接连接，延迟更低。监听端口 {0}。重启应用后生效。", ov.lanPort) : tr("同一网络下设备直接连接，延迟更低。重启应用后生效。")}>
            <Toggle on={s.lanEnabled} onChange={(v) => save({ lanEnabled: v }, tr("重启应用后生效"))} />
          </SetRow>
          <SetRow title={tr("离线信箱")} desc={tr("对方离线时，把小于 256 KB 的内容加密暂存在中转服务器，最长 24 小时。关闭后获得完整的前向保密。重启应用后生效。")}>
            <Toggle on={s.mailbox} onChange={(v) => save({ mailbox: v }, tr("重启应用后生效"))} />
          </SetRow>
        </div>

        <div className="set-group">
          <h4><span>{tr("同步")}</span><span className="mono">{ov.paused ? "PAUSED" : "ACTIVE"}</span></h4>
          <SetRow title={tr("暂停同步")} desc={tr("暂停期间既不发送本机复制的内容，也不写入收到的内容。")}>
            <Toggle on={ov.paused} onChange={async (v) => { await api.setPaused(v); refresh(); }} />
          </SetRow>
          <SetRow title={tr("同步图片")} desc={tr("复制的图片同步到其他电脑，单张最大 64 MB。较大的图片先只同步说明，对方需要粘贴时再取回原图。")}>
            <Toggle on={s.syncImages} onChange={(v) => save({ syncImages: v })} />
          </SetRow>
          <SetRow title={tr("不同步这些程序")} desc={tr("从这些程序复制的内容不会离开本机。密码管理器通常还会自行标记为敏感内容，同样不会同步。")}>
            <AppChips apps={s.excludedApps} placeholder={tr("添加，如 WeChat.exe")} onChange={(v) => save({ excludedApps: v })} />
          </SetRow>
        </div>

        <div className="set-group">
          <h4><span>{tr("截图")}</span><span className="mono">{shotPhones.length ? `→ ${shotPhones.map((d) => d.name).join(" · ")}` : tr("没有手机接收")}</span></h4>
          <SetRow title={tr("截图自动发到手机")} desc={tr("截图后自动把图片发到手机的 screenshot 文件夹。手机上也要打开“接收电脑截图”，右上角是当前在线、会收到截图的手机。")}>
            <Toggle on={s.screenshots} onChange={(v) => save({ screenshots: v })} />
          </SetRow>
          <SetRow title={tr("截图工具")} desc={tr("从这些程序复制的图片算作截图，按 PrtScn 键截的也算。加入 Weixin.exe 后，微信里复制的图片也会被发送。")}>
            <AppChips apps={s.screenshotTools} placeholder={tr("添加，如 Weixin.exe")} onChange={(v) => save({ screenshotTools: v })} />
          </SetRow>
        </div>

        <div className="set-group">
          <h4><span>{tr("文件传输")}</span><span className="mono">{ov.transfers.length} TRANSFERS</span></h4>
          <SetRow title={tr("保存位置")} desc={s.askReceiveDir ? tr("每次收到文件时选择；对话框从这里开始。") : tr("其他设备发来的文件直接保存到这里。")}>
            <div className="dir">
              <span className="v" title={ov.receiveDir}>{ov.receiveDir}</span>
              <span className="dir-ops">
                <button onClick={() => api.openReceiveDir().catch((e) => toast(String(e)))}><FolderOpen />{tr("打开")}</button>
                <button
                  onClick={async () => {
                    const d = await api.pickFolder(tr("选择接收文件的保存位置")).catch(() => null);
                    if (d) save({ receiveDir: d }, tr("保存位置已更改"));
                  }}
                >
                  {tr("更改")}
                </button>
                {s.receiveDir && <button onClick={() => save({ receiveDir: "" }, tr("已恢复默认位置"))}>{tr("恢复默认")}</button>}
              </span>
            </div>
          </SetRow>
          <SetRow title={tr("每次询问保存位置")} desc={tr("收到文件时弹出对话框选择文件夹；取消即拒绝接收。")}>
            <Toggle on={s.askReceiveDir} onChange={(v) => save({ askReceiveDir: v })} />
          </SetRow>
          <SetRow title={tr("收到后复制到剪贴板")} desc={tr("收到文件后直接复制，在资源管理器、聊天窗口里粘贴即可。")}>
            <Toggle on={s.copyReceived} onChange={(v) => save({ copyReceived: v })} />
          </SetRow>
          <SetRow sub title={tr("图片复制为图片")} desc={tr("只收到一张图片时复制图片内容，可直接粘贴进文档或聊天框。")} disabled={!s.copyReceived}>
            <Toggle on={s.copyReceivedImage} disabled={!s.copyReceived} onChange={(v) => save({ copyReceivedImage: v })} />
          </SetRow>
          <SetRow title={tr("用浏览器打开分享的链接")} desc={tr("手机上把链接“分享”到 CopyCat 时，直接在默认浏览器中打开。关闭后只复制到剪贴板。")}>
            <Toggle on={s.openSharedLinks} onChange={(v) => save({ openSharedLinks: v })} />
          </SetRow>
          <SetRow title={tr("发送文件快捷键")} desc={tr("在任何地方按下即弹出发送窗口。点击后按新的组合键修改，按退格键清除。")}>
            <HotkeyInput value={s.sendHotkey} onChange={(v) => save({ sendHotkey: v }, v ? tr("快捷键已改为 {0}", v) : tr("已关闭快捷键"))} />
          </SetRow>
          <SetRow title={tr("经中转发送前确认")} desc={tr("不在同一局域网、只能经中转服务器发送时，超过这个大小先确认。设为 0 则从不确认。")}>
            <MbInput value={s.relayConfirmMb} onChange={(v) => save({ relayConfirmMb: v })} />
          </SetRow>
          <SetRow title={tr("局域网接收上限")} desc={tr("经局域网发来时，超过这个大小的单个文件拒绝接收。关闭后不限大小。")}>
            <LimitInput value={s.receiveMaxLanMb} fallback={1024} onChange={(v) => save({ receiveMaxLanMb: v })} />
          </SetRow>
          <SetRow title={tr("中转接收上限")} desc={tr("只能经中转发来时，超过这个大小的单个文件拒绝接收。关闭后不限大小。")}>
            <LimitInput value={s.receiveMaxRelayMb} fallback={300} onChange={(v) => save({ receiveMaxRelayMb: v })} />
          </SetRow>
        </div>

        <div className="set-group">
          <h4><span>{tr("AI 发送文件")}</span><span className="mono">{s.agentFiles ? "ON" : "OFF"}</span></h4>
          <SetRow title={tr("接受 AI 通过 MCP 发送的文件")} desc={tr("打开后，设备组内其他电脑上的 AI 可以经 MCP 把文件发到这台电脑，存入保存位置下的 AI 文件夹。")}>
            <Toggle on={s.agentFiles} onChange={(v) => save({ agentFiles: v })} />
          </SetRow>
          <SetRow title={tr("让这台电脑上的 AI 发送文件")} desc={tr("把配置填入 AI 客户端（如 Claude Code、Cursor），它就能把文件发给打开了上面这个开关的设备。")}>
            <span className="dir-ops">
              <button
                onClick={async () => {
                  try {
                    await navigator.clipboard.writeText(await api.mcpConfig());
                    toast(tr("MCP 配置已复制"));
                  } catch (e) {
                    toast(String(e));
                  }
                }}
              >
                {tr("复制 MCP 配置")}
              </button>
            </span>
          </SetRow>
        </div>

        <div className="set-group">
          <h4><span>{tr("系统")}</span><span /></h4>
          <SetRow title={tr("语言")} desc={tr("通知和托盘菜单也会一起切换。只影响本机。")}>
            <div className="seg" role="radiogroup" aria-label={tr("语言")}>
              {([["auto", tr("跟随系统")], ["zh", "简体中文"], ["en", "English"]] as const).map(([v, name]) => (
                <button key={v} role="radio" aria-checked={s.language === v} className={s.language === v ? "on" : ""} onClick={() => s.language !== v && save({ language: v })}>
                  {name}
                </button>
              ))}
            </div>
          </SetRow>
          <SetRow title={tr("开机自动启动")} desc={tr("登录 Windows 后在托盘中静默运行。")}>
            <Toggle
              on={!!autostart}
              disabled={autostart === null}
              onChange={async (v) => {
                try {
                  await api.autostart.set(v);
                  setAutostart(v);
                } catch (e) {
                  toast(String(e));
                }
              }}
            />
          </SetRow>
        </div>

        <div className="set-group">
          <h4><span>{tr("数据")}</span><span className="mono">{ov.history.length} ITEMS</span></h4>
          <SetRow title={tr("历史保留")} desc={tr("超过这个时间的记录自动删除，每台设备最多保留 50、200 或 500 条。")}>
            <div className="seg" role="radiogroup">
              {[1, 7, 30].map((d) => (
                <button key={d} role="radio" aria-checked={s.historyDays === d} className={s.historyDays === d ? "on" : ""} onClick={() => s.historyDays !== d && save({ historyDays: d })}>
                  {tr("{0} 天", d)}
                </button>
              ))}
            </div>
          </SetRow>
          <SetRow title={tr("清空本机历史")} desc={tr("只删除本机保存的记录，不影响其他设备。")}>
            <ConfirmButton label={tr("清空")} onConfirm={async () => { await api.clearHistory(); toast(tr("本机历史已清空")); }} />
          </SetRow>
          <SetRow title={tr("清空所有设备的历史")} desc={tr("同时请当前在线的其他设备删除全部记录，例如误复制了密码时。离线的设备不受影响。")}>
            <ConfirmButton
              label={tr("全部清空")}
              onConfirm={async () => {
                const n = await api.clearHistory(true);
                toast(n ? tr("已清空本机，并通知了 {0} 台在线设备", n) : tr("本机历史已清空（没有在线的其他设备）"));
              }}
            />
          </SetRow>
          <SetRow title={tr("本机")} desc={me ? tr("设备 ID {0}", me.short) : undefined}>
            <span className="v">{me?.name}</span>
          </SetRow>
          <SetRow title={tr("退出设备组")} desc={tr("通知其他设备把本机移出，然后删除本机的设备身份、剪贴板历史与中转密钥，回到初始设置。本机设置与收到的文件保留。")}>
            <ConfirmButton
              label={tr("退出")}
              confirmLabel={tr("确认退出？")}
              icon={<LogOut />}
              onConfirm={async () => {
                const r = await api.leaveGroup();
                toast(
                  r.peers
                    ? tr("已退出设备组，并通知了 {0} 台在线设备", r.peers)
                    : r.relay
                      ? tr("已退出设备组，离线的设备连上中转服务器后会收到通知")
                      : tr("已退出设备组。没有在线的设备，请在其他设备上手动移除本机"),
                );
              }}
            />
          </SetRow>
        </div>
      </div>
    </div>
  );
}
