/**
 * Server-side SSRF guard.
 * Proxy/AI routes kisi bhi client URL ko directly fetch nahi karte — pehle
 * private/local/metadata ranges reject. DNS rebinding ka poorA ilaaj nahi,
 * lekin common bypasses (IPv6-mapped IPv4, trailing dot, nip.io) yahan band hain.
 */

function ipv4ToInt(ip: string): number | null {
  const parts = ip.split(".").map((p) => Number(p));
  if (parts.length !== 4 || parts.some((p) => !Number.isInteger(p) || p < 0 || p > 255)) return null;
  return ((parts[0] << 24) | (parts[1] << 16) | (parts[2] << 8) | parts[3]) >>> 0;
}

function isPrivateIpv4(ip: string): boolean {
  const n = ipv4ToInt(ip);
  if (n === null) return false;
  const a = (n >>> 24) & 255;
  const b = (n >>> 16) & 255;
  if (a === 0 || a === 10 || a === 127 || a >= 224) return true;
  if (a === 169 && b === 254) return true;
  if (a === 172 && b >= 16 && b <= 31) return true;
  if (a === 192 && b === 168) return true;
  if (a === 100 && b >= 64 && b <= 127) return true; // CGNAT
  return false;
}

export function isPrivateUrl(raw: string): boolean {
  try {
    const u = new URL(raw);
    if (u.protocol !== "http:" && u.protocol !== "https:") return true;
    let h = u.hostname.toLowerCase().replace(/^\[/, "").replace(/\]$/, "").replace(/\.$/, "");

    // IPv6-mapped IPv4: ::ffff:127.0.0.1
    const mapped = h.match(/^::ffff:(\d+\.\d+\.\d+\.\d+)$/i);
    if (mapped) return isPrivateIpv4(mapped[1]);

    if (h === "::1" || h === "0:0:0:0:0:0:0:1" || h === "localhost" || h === "0.0.0.0") return true;
    if (h.endsWith(".local") || h.endsWith(".internal") || h.endsWith(".localhost")) return true;
    if (/^\d+\.\d+\.\d+\.\d+$/.test(h)) return isPrivateIpv4(h);

    // public resolver names that embed a private IP: 127.0.0.1.nip.io
    const embedded = h.match(/^(\d{1,3})[.-](\d{1,3})[.-](\d{1,3})[.-](\d{1,3})\./);
    if (embedded) return isPrivateIpv4(embedded.slice(1, 5).join("."));

    return false;
  } catch {
    return true;
  }
}

export function isSafePublicUrl(raw: string): boolean {
  return !isPrivateUrl(raw);
}
