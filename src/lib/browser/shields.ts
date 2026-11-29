/**
 * Brave-style Shields state for the web UI.
 * Sirf localStorage — koi server, koi tracking nahi (Android app se match).
 */

export const ADS_ALLOW = 0;
export const ADS_STANDARD = 1;
export const ADS_AGGRESSIVE = 2;
export const HTTPS_OFF = 0;
export const HTTPS_STANDARD = 1;
export const HTTPS_STRICT = 2;
export const COOKIES_ALL = 0;
export const COOKIES_CROSS_SITE = 1;
export const COOKIES_NONE = 2;

export interface ShieldConfig {
  enabled: boolean;
  ads: number;
  https: number;
  scriptsBlocked: boolean;
  fingerprinting: boolean;
  cookies: number;
}

export interface ShieldStats {
  ads: number;
  trackers: number;
  https: number;
  scripts: number;
}

export const DEFAULT_CONFIG: ShieldConfig = {
  enabled: true,
  ads: ADS_STANDARD,
  https: HTTPS_STANDARD,
  scriptsBlocked: false,
  fingerprinting: true,
  cookies: COOKIES_CROSS_SITE,
};

const SITES_KEY = "orbit.shields.sites";
const GLOBAL_KEY = "orbit.shields.global";
const STATS_KEY = "orbit.shields.stats";

function read<T>(key: string, fallback: T): T {
  if (typeof window === "undefined") return fallback;
  try {
    const raw = window.localStorage.getItem(key);
    return raw ? ({ ...fallback, ...JSON.parse(raw) } as T) : fallback;
  } catch {
    return fallback;
  }
}

function write(key: string, value: unknown) {
  if (typeof window === "undefined") return;
  try {
    window.localStorage.setItem(key, JSON.stringify(value));
  } catch {
    /* storage full / disabled — browser chalta rehta hai */
  }
}

/** registrable domain approximation (public suffix list browser me nahi) */
export function shieldHost(url: string): string {
  try {
    const u = new URL(url);
    if (!/^https?:$/.test(u.protocol)) return "";
    const parts = u.hostname.toLowerCase().replace(/\.$/, "").replace(/^www\./, "").split(".");
    if (parts.length <= 2) return parts.join(".");
    const last = parts[parts.length - 1];
    const prev = parts[parts.length - 2];
    if (["co", "com", "org", "net", "gov", "ac"].includes(prev) && last.length === 2) {
      return parts.slice(-3).join(".");
    }
    return parts.slice(-2).join(".");
  } catch {
    return "";
  }
}

export function loadGlobal(): ShieldConfig {
  return read<ShieldConfig>(GLOBAL_KEY, DEFAULT_CONFIG);
}

export function saveGlobal(cfg: ShieldConfig) {
  write(GLOBAL_KEY, cfg);
}

export function loadSite(host: string): ShieldConfig | null {
  if (!host) return null;
  const all = read<Record<string, ShieldConfig>>(SITES_KEY, {});
  return all[host] ?? null;
}

export function configFor(url: string): ShieldConfig {
  const host = shieldHost(url);
  return loadSite(host) ?? loadGlobal();
}

export function saveSite(host: string, cfg: ShieldConfig) {
  if (!host) return;
  const all = read<Record<string, ShieldConfig>>(SITES_KEY, {});
  all[host] = cfg;
  write(SITES_KEY, all);
}

export function clearSite(host: string) {
  if (!host) return;
  const all = read<Record<string, ShieldConfig>>(SITES_KEY, {});
  delete all[host];
  write(SITES_KEY, all);
}

export function loadStats(): ShieldStats {
  return read<ShieldStats>(STATS_KEY, { ads: 0, trackers: 0, https: 0, scripts: 0 });
}

export function resetStats() {
  write(STATS_KEY, { ads: 0, trackers: 0, https: 0, scripts: 0 });
}

export function statsTotal(s: ShieldStats): number {
  return s.ads + s.trackers + s.https + s.scripts;
}

/** "Clear all data" menu se Shields preferences bhi mit jate hain. */
export function clearShieldsData() {
  if (typeof window === "undefined") return;
  try {
    [SITES_KEY, GLOBAL_KEY, STATS_KEY].forEach((k) => window.localStorage.removeItem(k));
  } catch {
    /* storage disabled */
  }
}

export function adsLabel(mode: number): string {
  return mode === ADS_ALLOW ? "Allow" : mode === ADS_AGGRESSIVE ? "Aggressive" : "Standard";
}

export function httpsLabel(mode: number): string {
  return mode === HTTPS_OFF ? "Off" : mode === HTTPS_STRICT ? "Strict" : "Standard";
}

export function cookiesLabel(mode: number): string {
  return mode === COOKIES_ALL ? "Allow all" : mode === COOKIES_NONE ? "Block all" : "Cross-site blocked";
}
