"use client";

import ReactMarkdown, { type Components, type UrlTransform } from "react-markdown";

/**
 * AI output ko HTML me convert karne ka ek hi safe rasta.
 * Brave-parity: links sirf http(s)/mailto, sab external links noopener +
 * noreferrer + nofollow. javascript:/data:/tracker image URLs yahan mar jate hain.
 */
const safeUrlTransform: UrlTransform = (url) => {
  try {
    const u = new URL(
      url,
      typeof window === "undefined" ? "https://orbit.local" : window.location.origin,
    );
    if (u.protocol === "http:" || u.protocol === "https:" || u.protocol === "mailto:") {
      return u.href;
    }
  } catch {
    /* malformed URL */
  }
  return "";
};

const components: Components = {
  a: ({ href, children }) => (
    <a href={href} target="_blank" rel="noopener noreferrer nofollow">
      {children}
    </a>
  ),
  // Remote images model output se load na ho — hidden tracking pixels band.
  img: () => null,
};

export function SafeMarkdown({ children }: { children: string }) {
  return (
    <ReactMarkdown urlTransform={safeUrlTransform} components={components}>
      {children}
    </ReactMarkdown>
  );
}
