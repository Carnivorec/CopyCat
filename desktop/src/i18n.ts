import { en } from "./en";

export type Lang = "zh" | "en";
export type LangPref = "auto" | Lang;

const STORE = "cc-lang";

function initial(): Lang {
  const forced = new URLSearchParams(location.search).get("lang") ?? localStorage.getItem(STORE);
  if (forced === "zh" || forced === "en") return forced;
  return navigator.language.toLowerCase().startsWith("zh") ? "zh" : "en";
}

let lang = initial();
document.documentElement.lang = lang;

export const getLang = () => lang;

export function setLang(next: Lang) {
  if (next === lang) return;
  lang = next;
  document.documentElement.lang = next;
  localStorage.setItem(STORE, next);
}

const fill = (s: string, args: (string | number)[]) => s.replace(/\{(\d)\}/g, (_, i) => String(args[Number(i)]));

export function tr(key: keyof typeof en, ...args: (string | number)[]): string {
  if (lang === "zh") return fill(key, args);
  const e = en[key] as string | ((...a: (string | number)[]) => string);
  return typeof e === "string" ? fill(e, args) : e(...args);
}
