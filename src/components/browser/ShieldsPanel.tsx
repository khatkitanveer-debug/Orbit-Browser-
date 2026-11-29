"use client";

import { useEffect, useState } from "react";
import { Shield, X } from "lucide-react";
import {
  ADS_ALLOW,
  ADS_AGGRESSIVE,
  ADS_STANDARD,
  COOKIES_ALL,
  COOKIES_NONE,
  DEFAULT_CONFIG,
  HTTPS_OFF,
  HTTPS_STANDARD,
  HTTPS_STRICT,
  adsLabel,
  clearSite,
  configFor,
  cookiesLabel,
  httpsLabel,
  loadGlobal,
  loadStats,
  resetStats,
  saveGlobal,
  saveSite,
  shieldHost,
  statsTotal,
  type ShieldConfig,
} from "@/lib/browser/shields";

interface Props {
  open: boolean;
  url: string;
  onClose: () => void;
  onChanged?: () => void;
}

function Row({
  title,
  value,
  onClick,
}: {
  title: string;
  value: string;
  onClick?: () => void;
}) {
  return (
    <button
      type="button"
      onClick={onClick}
      disabled={!onClick}
      className="w-full flex items-center justify-between gap-3 rounded-xl bg-muted/60 px-3 py-2.5 text-left hover:bg-muted disabled:hover:bg-muted/60"
    >
      <span className="min-w-0">
        <span className="block text-sm font-medium">{title}</span>
        <span className="block text-[11px] text-muted-foreground truncate">{value}</span>
      </span>
      {onClick && <span className="text-muted-foreground">&rsaquo;</span>}
    </button>
  );
}

function Toggle({
  title,
  value,
  checked,
  onChange,
}: {
  title: string;
  value?: string;
  checked: boolean;
  onChange: (v: boolean) => void;
}) {
  return (
    <button
      type="button"
      role="switch"
      aria-checked={checked}
      onClick={() => onChange(!checked)}
      className="w-full flex items-center justify-between gap-3 rounded-xl bg-muted/60 px-3 py-2.5 text-left hover:bg-muted"
    >
      <span className="min-w-0">
        <span className="block text-sm font-medium">{title}</span>
        {value && <span className="block text-[11px] text-muted-foreground truncate">{value}</span>}
      </span>
      <span
        className={`relative h-5 w-9 shrink-0 rounded-full transition-colors ${
          checked ? "bg-orange-600" : "bg-muted-foreground/40"
        }`}
      >
        <span
          className={`absolute top-0.5 h-4 w-4 rounded-full bg-white transition-all ${
            checked ? "left-[18px]" : "left-0.5"
          }`}
        />
      </span>
    </button>
  );
}

export function ShieldsPanel({ open, url, onClose, onChanged }: Props) {
  const host = shieldHost(url);
  const [cfg, setCfg] = useState<ShieldConfig>(DEFAULT_CONFIG);
  const [stats, setStats] = useState(() => loadStats());
  const [advanced, setAdvanced] = useState(false);

  useEffect(() => {
    if (!open) return;
    setCfg(configFor(url));
    setStats(loadStats());
  }, [open, url]);

  if (!open) return null;

  const commit = (next: ShieldConfig) => {
    setCfg(next);
    if (host) saveSite(host, next);
    onChanged?.();
  };

  const cycle = (key: "ads" | "https" | "cookies", max: number) => {
    const next = { ...cfg, [key]: (cfg[key] + 1) % (max + 1) };
    commit(next);
  };

  return (
    <div className="fixed inset-0 z-50 flex justify-end" role="dialog" aria-label="Orbit Shields">
      <button
        type="button"
        aria-label="Shields band karo"
        onClick={onClose}
        className="absolute inset-0 bg-black/60"
      />
      <div className="relative h-full w-full max-w-sm overflow-y-auto border-l border-border bg-background p-5 shadow-2xl">
        <div className="flex items-start justify-between gap-3">
          <div>
            <h2 className="flex items-center gap-2 text-lg font-semibold text-orange-600">
              <Shield className="h-5 w-5" /> Orbit Shields
            </h2>
            <p className="mt-1 text-xs text-muted-foreground truncate">
              {host || "Global defaults"}
            </p>
          </div>
          <button
            type="button"
            aria-label="Close"
            onClick={onClose}
            className="rounded-full p-1.5 hover:bg-muted"
          >
            <X className="h-4 w-4" />
          </button>
        </div>

        <div className="mt-4 rounded-xl bg-orange-600/10 px-4 py-3 text-sm text-orange-700 dark:text-orange-400">
          {statsTotal(stats)} resources blocked &middot; estimate: ~
          {(stats.ads + stats.trackers) * 12} KB saved
        </div>

        <div className="mt-4 space-y-2">
          <Toggle
            title="Shields up"
            value="Ads, trackers aur fingerprinting block"
            checked={cfg.enabled}
            onChange={(v) => commit({ ...cfg, enabled: v })}
          />
          <Row title="Ads & trackers" value={adsLabel(cfg.ads)} onClick={() => cycle("ads", ADS_AGGRESSIVE)} />
          <Row title="HTTPS upgrades" value={httpsLabel(cfg.https)} onClick={() => cycle("https", HTTPS_STRICT)} />
          <Row title="Cookies" value={cookiesLabel(cfg.cookies)} onClick={() => cycle("cookies", COOKIES_NONE)} />

          <Toggle
            title="Advanced controls"
            value="Per-site rules dikhane ke liye"
            checked={advanced}
            onChange={setAdvanced}
          />
          {advanced && (
            <div className="space-y-2">
              <Toggle
                title="Block scripts"
                value="Third-party JS (site toot sakta hai)"
                checked={cfg.scriptsBlocked}
                onChange={(v) => commit({ ...cfg, scriptsBlocked: v })}
              />
              <Toggle
                title="Fingerprinting protection"
                checked={cfg.fingerprinting}
                onChange={(v) => commit({ ...cfg, fingerprinting: v })}
              />
            </div>
          )}
        </div>

        <div className="mt-5 space-y-2 border-t border-border pt-4">
          <Row title="Global defaults" value="Sab sites par lagoo karo" onClick={() => {
            saveGlobal(cfg);
            onChanged?.();
          }} />
          <Row title="Reset site" value="Is site ka override hatao" onClick={() => {
            if (host) clearSite(host);
            setCfg(loadGlobal());
            onChanged?.();
          }} />
          <Row title="Privacy stats reset" value={`${statsTotal(stats)} lifetime blocks`} onClick={() => {
            resetStats();
            setStats(loadStats());
          }} />
        </div>

        <p className="mt-5 text-[11px] leading-relaxed text-muted-foreground">
          Android app ke Shields se settings alag hain — ye web UI sirf local
          preferences rakhta hai. Ads level: {ADS_ALLOW} = Allow, {ADS_STANDARD} = Standard, {ADS_AGGRESSIVE} = Aggressive.
          HTTPS: {HTTPS_OFF} = Off, {HTTPS_STANDARD} = Standard, {HTTPS_STRICT} = Strict.
        </p>
      </div>
    </div>
  );
}
