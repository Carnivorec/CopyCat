import { useEffect, useLayoutEffect, useRef, useState } from "react";
import { ArrowDownLeft, ArrowRight, ArrowUpRight, FolderOpen, Plus, X } from "lucide-react";
import { AppCtx, Toast, useApp } from "./App";
import { api as apiPromise, type Api, type Device, type Overview, type Transfer } from "./api";
import { baseName, fmtEta, fmtRate, fmtSize, fmtTime } from "./format";
import { useFlip, useNudge } from "./motion";
import { setLang, tr } from "./i18n";
import { mo, P } from "./spring";

const MB = 1024 * 1024;

const rank = (d: Device) => (d.lan ? 0 : d.relay ? 1 : 2);

const uniq = (a: string[]) => Array.from(new Set(a));

type PanelProps = {
  paths: string[];
  setPaths(p: string[]): void;
  over: boolean;
  compact?: boolean;
  onSent?(ds: Device[]): void;
};

const names = (ds: Device[]) => ds.map((d) => d.name).join(tr("、"));

const maxFile = (d: Device) => (d.lan ? d.maxFileLan : d.relay ? d.maxFileRelay : null);
const overLimit = (d: Device, size: number) => {
  const max = maxFile(d);
  return max !== null && size > max;
};

export function SendPanel({ paths, setPaths, over, compact, onSent }: PanelProps) {
  const { api, ov } = useApp();
  const others = ov.devices.filter((d) => !d.me);
  const [picked, setPicked] = useState<Set<string> | null>(null);
  const [sum, setSum] = useState<{ count: number; total: number; largest: number } | null>(null);
  const [err, setErr] = useState("");
  const [confirm, setConfirm] = useState(false);
  const [busy, setBusy] = useState(false);
  const zone = useRef<HTMLDivElement>(null);
  const go = useRef<HTMLButtonElement>(null);
  useNudge(go, 4);

  const best = [...others].sort((a, b) => rank(a) - rank(b))[0];
  const targets = picked ? others.filter((d) => picked.has(d.id)) : best ? [best] : [];
  const toggle = (id: string) => {
    const next = new Set(targets.map((d) => d.id));
    if (!next.delete(id)) next.add(id);
    setPicked(next);
    setConfirm(false);
  };

  useEffect(() => {
    setConfirm(false);
    setErr("");
    if (!paths.length) return setSum(null);
    let live = true;
    setSum(null);
    api
      .summarize(paths)
      .then((s) => live && setSum(s))
      .catch((e) => live && setErr(String(e)));
    return () => {
      live = false;
    };
  }, [api, paths]);

  useLayoutEffect(() => {
    if (zone.current) mo(zone.current).S.to(over ? 1.02 : 1, over ? P.snappy : P.bouncy);
  }, [over]);

  const limit = ov.settings.relayConfirmMb * MB;
  const viaRelay = targets.filter((d) => !d.lan);
  const offline = targets.filter((d) => !d.lan && !d.relay);
  const needConfirm = !!(sum && viaRelay.length && ov.settings.relayConfirmMb > 0 && sum.total > limit);
  const tooBig = sum ? targets.filter((d) => overLimit(d, sum.largest)) : [];

  const add = async () => {
    const more = await api.pickFiles().catch(() => []);
    if (more.length) setPaths(uniq([...paths, ...more]));
  };

  const send = async () => {
    if (!targets.length || !sum) return;
    if (needConfirm && !confirm) return setConfirm(true);
    setBusy(true);
    const ok: Device[] = [];
    const failed: string[] = [];
    for (const d of targets) {
      try {
        await api.sendPaths(d.id, paths);
        ok.push(d);
      } catch (e) {
        failed.push(targets.length > 1 ? tr("{0}：{1}", d.name, String(e)) : String(e));
      }
    }
    setBusy(false);
    if (!failed.length) {
      setPaths([]);
      setPicked(null);
      onSent?.(ok);
      return;
    }
    setPicked(new Set(targets.filter((d) => !ok.includes(d)).map((d) => d.id)));
    setConfirm(false);
    setErr((ok.length ? tr("已开始发送给 {0}。", names(ok)) : "") + failed.join(tr("；")));
  };

  const one = targets.length === 1 ? targets[0] : null;
  const label = !others.length
    ? tr("没有可发送的设备")
    : !targets.length
      ? tr("选择要发送的设备")
      : confirm
        ? tr("确认经中转发送 {0}", sum ? fmtSize(sum.total) : "")
        : !one
          ? tr("发送给 {0} 台设备", targets.length)
          : one.lan || one.relay
            ? tr("发送给 {0}", one.name)
            : tr("等 {0} 上线后发送", one.name);
  const plural = targets.length > 1;

  return (
    <div className={`send ${compact ? "compact" : ""}`}>
      <div className={`drop ${paths.length ? "has" : ""} ${over ? "over" : ""}`} ref={zone}>
        {paths.length === 0 ? (
          <div className="drop-empty">
            <b>{tr("拖入文件或文件夹")}</b>
            <button onClick={add}><Plus />{tr("选择文件")}</button>
          </div>
        ) : (
          <>
            <div className="drop-count">
              <span className="n">{sum?.count ?? "…"}</span>
              <span>{tr("个文件", sum?.count ?? 0)}<br /><em className="mono">{sum ? fmtSize(sum.total) : tr("统计中")}</em></span>
            </div>
            <ul className="drop-list">
              {paths.map((p) => (
                <li key={p} title={p}>
                  <span>{baseName(p)}</span>
                  <button aria-label={tr("移除 {0}", baseName(p))} title={tr("移除")} onClick={() => setPaths(paths.filter((x) => x !== p))}>
                    <X />
                  </button>
                </li>
              ))}
            </ul>
            <div className="drop-ops">
              <button onClick={add}><Plus />{tr("添加")}</button>
              <button onClick={() => setPaths([])}><X />{tr("清空")}</button>
            </div>
          </>
        )}
      </div>
      <div className="targets">
        <h4>
          <span>{others.length > 1 ? tr("发送给（可多选）") : tr("发送给")}</span>
          <span className="mono">{others.length > 1 ? `${targets.length} / ${others.length} SELECTED` : `${others.length} ${others.length === 1 ? "DEVICE" : "DEVICES"}`}</span>
        </h4>
        <div className="target-list">
          {others.map((d) => (
            <button
              key={d.id}
              className={`target ${targets.includes(d) ? "on" : ""}`}
              role="checkbox"
              aria-checked={targets.includes(d)}
              onClick={() => toggle(d.id)}
            >
              <span className="sq" />
              <b>{d.name}</b>
              <span className={`st ${d.lan ? "lan" : d.relay ? "relay" : ""}`}>{d.lan ? tr("局域网") : d.relay ? tr("经中转") : tr("离线")}</span>
            </button>
          ))}
          {others.length === 0 && <div className="list-empty">{tr("还没有其他设备，先在“设备”页添加。")}</div>}
        </div>
        {err ? (
          <div className="send-note err">{err}</div>
        ) : tooBig.length ? (
          <div className="send-note err">
            {tr("有文件超过 {0}，可以在对方的设置中调整。", tooBig.map((d) => tr("{0} 的接收上限（{1}）", d.name, fmtSize(maxFile(d) ?? 0))).join(tr("、")))}
          </div>
        ) : confirm ? (
          <div className="send-note warn">{tr("只能经中转服务器发送，会占用服务器流量。再点一次确认。")}</div>
        ) : needConfirm ? (
          <div className="send-note">{plural ? tr("{0} 不在同一局域网，将经中转服务器发送。", names(viaRelay)) : tr("不在同一局域网，将经中转服务器发送。")}</div>
        ) : plural && offline.length ? (
          <div className="send-note">{tr("{0} 不在线，上线后自动发送。", names(offline))}</div>
        ) : null}
        <button ref={go} className={`btn-primary send-go ${confirm ? "confirm" : ""}`} disabled={!targets.length || !sum || busy || tooBig.length > 0} onClick={send}>
          <span>{label}</span>
          <ArrowRight />
        </button>
      </div>
    </div>
  );
}

function title(t: Transfer): string {
  if (t.text !== null) return t.text.replace(/\s+/g, " ");
  const first = t.files[0]?.name ?? "";
  const top = first.split("/")[0];
  if (t.count === 1) return baseName(first);
  if (first.includes("/") && t.files.every((f) => f.name.startsWith(top + "/"))) return top;
  return tr("{0} 等", baseName(first));
}

function status(t: Transfer, online: boolean): [string, string] {
  const pct = t.total ? Math.floor((t.done / t.total) * 100) : 0;
  switch (t.state) {
    case "preparing":
      return [tr("正在准备"), tr("计算校验值")];
    case "waiting":
      return t.outgoing ? [online ? tr("等待对方") : tr("等对方上线"), t.done ? `${pct}%` : ""] : [tr("已暂停"), `${pct}%`];
    case "asking":
      return [tr("等待确认"), tr("选择保存位置")];
    case "active":
      return [`${pct}%`, t.rate ? `${fmtRate(t.rate)} · ${fmtEta((t.total - t.done) / t.rate)}` : ""];
    case "done":
      return [t.outgoing ? tr("已送达") : t.text !== null ? tr("已收到") : tr("已保存"), fmtTime(t.finished ?? t.time)];
    case "failed":
      return [tr("失败"), t.error ?? ""];
    case "cancelled":
      return [tr("已取消"), fmtTime(t.finished ?? t.time)];
  }
}

const running = (t: Transfer) => !["done", "failed", "cancelled"].includes(t.state);

function TransferRow({ t, index }: { t: Transfer; index: number }) {
  const { api, ov, toast } = useApp();
  const online = ov.devices.some((d) => d.id === t.deviceId && (d.lan || d.relay));
  const [main, sub] = status(t, online);
  const pct = t.total ? t.done / t.total : t.state === "done" ? 1 : 0;
  const bar = useRef<HTMLElement>(null);
  useLayoutEffect(() => {
    if (bar.current) mo(bar.current).SX.to(pct, P.gentle);
  }, [pct]);
  useLayoutEffect(() => {
    if (bar.current) mo(bar.current).SX.set(pct);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);
  const size = t.text !== null ? tr("{0} 字", t.text.length) : t.count > 1 ? tr("{0} 个文件 · {1}", t.count, fmtSize(t.total)) : fmtSize(t.total);
  return (
    <div className={`row xfer ${t.state}`} data-id={t.id}>
      <span className="ix">{String(index).padStart(2, "0")}</span>
      <div className="xf-name">
        <span className="tx">
          <span className="k">{t.kind === "screenshot" ? tr("截图") : t.kind === "agent" ? "AI" : t.text !== null ? tr("分享") : t.outgoing ? tr("发送") : tr("接收")}</span>
          {title(t)}
        </span>
        <small className="mono">{size}</small>
      </div>
      <span className="dv">
        {t.outgoing ? <ArrowUpRight /> : <ArrowDownLeft />} {t.device}
        <small className="mono">{running(t) ? (t.lan ? tr("局域网") : tr("中转")) : ""}</small>
      </span>
      <div className="xf-st">
        <b>{main}</b>
        <small title={sub}>{sub}</small>
        {running(t) ? (
          <button onClick={() => api.cancelTransfer(t.id).catch((e) => toast(String(e)))}>{t.state === "asking" ? tr("拒绝") : tr("取消")}</button>
        ) : !t.outgoing && t.state === "done" && t.text === null ? (
          <button onClick={() => api.revealTransfer(t.id).catch((e) => toast(String(e)))}><FolderOpen />{tr("打开")}</button>
        ) : null}
      </div>
      {running(t) && <i className="xf-bar" ref={bar} />}
    </div>
  );
}

export function TransferPage() {
  const { api, ov, toast, pending, setPending, over } = useApp();
  const box = useRef<HTMLDivElement>(null);
  useFlip(box);
  const hotkey = ov.settings.sendHotkey;
  const done = ov.transfers.filter((t) => !running(t)).length;
  return (
    <div className="page">
      <div className="meta">
        <b>{tr("文件")}</b>
        <span className="mono">{hotkey ? tr("{0} 随时发送", hotkey) : ""}</span>
      </div>
      <h1 className="page-title" style={{ marginTop: 14 }}>{tr("传输")}</h1>
      <SendPanel compact paths={pending} setPaths={setPending} over={over} onSent={(ds) => toast(tr("正在发送给 {0}", names(ds)))} />
      <div className="list-head xfer-head">
        <span>No.</span>
        <span>{tr("内容")}</span>
        <span>{tr("设备")}</span>
        <span className="st-head">
          {done > 0 && <button className="clear" onClick={() => api.clearTransfers().catch((e) => toast(String(e)))}>{tr("清除已结束")}</button>}
          {tr("状态")}
        </span>
      </div>
      <div className="list" ref={box}>
        {ov.transfers.map((t, i) => (
          <TransferRow key={t.id} t={t} index={i + 1} />
        ))}
        {ov.transfers.length === 0 && (
          <div className="list-empty">
            {tr("还没有传输记录。收到的文件保存在")} <span className="mono">{ov.receiveDir}</span>
          </div>
        )}
      </div>
    </div>
  );
}

export function SendApp() {
  const [api, setApi] = useState<Api | null>(null);
  const [ov, setOv] = useState<Overview | null>(null);
  const [paths, setPaths] = useState<string[]>([]);
  const [over, setOver] = useState(false);
  const [sent, setSent] = useState<string | null>(null);
  const toastRef = useRef<(m: string) => void>(() => {});

  useEffect(() => {
    apiPromise.then(setApi);
  }, []);

  useEffect(() => {
    if (!api) return;
    const load = () =>
      api
        .overview()
        .then((o) => {
          setLang(o.language);
          setOv(o);
        })
        .catch(() => {});
    const takeSelected = () =>
      api
        .takeSendPaths()
        .then((more) => more.length && setPaths((p) => uniq([...p, ...more])))
        .catch(() => {});
    load();
    takeSelected();
    const offs = [
      api.on("cc:changed", load),
      api.on("cc:send-open", () => {
        setPaths([]);
        setSent(null);
        load();
      }),
      api.on("cc:send-paths", takeSelected),
      api.onDrop((e) => {
        setOver(e.over);
        if (e.paths?.length) {
          setSent(null);
          setPaths((p) => uniq([...p, ...e.paths!]));
        }
      }),
    ];
    const key = (e: KeyboardEvent) => {
      if (e.key === "Escape") api.win.hide();
    };
    addEventListener("keydown", key);
    return () => {
      offs.forEach((p) => p.then((off) => off()));
      removeEventListener("keydown", key);
    };
  }, [api]);

  useEffect(() => {
    if (!sent || !api) return;
    const t = setTimeout(() => api.win.hide(), 1100);
    return () => clearTimeout(t);
  }, [sent, api]);

  if (!api || !ov) return <div className="app" />;
  const ctx = {
    api,
    ov,
    refresh: () => void api.overview().then(setOv),
    toast: (m: string) => toastRef.current(m),
    pending: paths,
    setPending: setPaths,
    over,
    speeds: {},
  };
  return (
    <AppCtx.Provider value={ctx}>
      <div className="app send-app">
        <header className="titlebar" data-tauri-drag-region>
          <div className="wm"><i />{tr("发送文件")}</div>
          <div className="right">
            <div className="state">{tr("ESC 收起")}</div>
            <div className="wc">
              <button className="x" onClick={() => api.win.hide()} aria-label={tr("收起")}><X /></button>
            </div>
          </div>
        </header>
        <div className="send-body">
          {sent ? (
            <div className="send-done">
              <b>{tr("已开始发送")}</b>
              <span>{tr("发给 {0}。进度见主窗口的“传输”页，完成后会有系统通知。", sent)}</span>
              <button className="btn-ghost" onClick={() => api.showMain()}>{tr("打开主窗口")}</button>
            </div>
          ) : (
            <SendPanel paths={paths} setPaths={setPaths} over={over} onSent={(ds) => setSent(names(ds))} />
          )}
        </div>
        <Toast bind={toastRef} />
      </div>
    </AppCtx.Provider>
  );
}
