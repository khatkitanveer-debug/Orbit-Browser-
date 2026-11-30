#!/usr/bin/env python3
"""UI wiring audit — CI gate (regex-only, no Android SDK needed).

layout_audit.py pakadta hai: findViewById cast / missing id.
Ye script pakadta hai: *wiring* bugs —
  1. koi bhi R.id.X reference kisi layout me exist nahi (NPE risk)
  2. empty click handlers / inert rows (button dikh raha, kaam nahi kar raha)
  3. LocalStore settings jo padhi jaati hain par kabhi likhi nahi (dead pref)
  4. declaration-only private UI functions (unreachable screens)
  5. vpnUiHooks add/clear balance (stale callbacks)

FAIL = build band. WARN = manual review (abhi non-blocking).
"""
import glob
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)

from layout_audit import ROOT, audit, load_layout_ids, short  # noqa: E402

RE_ID_ANY = re.compile(r"(?<!android\.)R\.id\.([A-Za-z_]\w*)")
RE_EMPTY_LISTENER = re.compile(
    r"setOn(?:Click|LongClick|EditorAction|CheckedChange)Listener\s*(?::[^\n]*)?\{\s*\}",
    re.M,
)
RE_GET = re.compile(r"LocalStore\.getSetting\([^,]+,\s*\"([A-Za-z0-9_.-]+)\"")
RE_SET = re.compile(
    r"LocalStore\.(?:setSetting|removeSetting)\([^,]+,\s*\"([A-Za-z0-9_.-]+)\""
)
RE_TOGGLE_ROW = re.compile(
    r"toggleRow\(\s*R\.drawable\.\w+\s*,\s*\"[^\"]*\"\s*,\s*\"[^\"]*\"\s*,\s*\"([A-Za-z0-9_.-]+)\"",
    re.S,
)
RE_FUN = re.compile(r"private\s+fun\s+(\w+)\s*\(")

# Known non-UI / bridge-written keys — inhe "read-only" mat bolo.
ALLOW_READ_ONLY = {
    "GLM_KEY",
    "lastTabs",
    "siteNotifs",
}


def main() -> int:
    ids = load_layout_ids()
    kt_files = glob.glob(os.path.join(ROOT, "java", "**", "*.kt"), recursive=True)
    texts = {}
    for path in kt_files:
        texts[path] = open(path, encoding="utf-8").read()

    fails, warns = [], []
    id_refs = 0

    for path, kt in texts.items():
        rel = os.path.relpath(path, ROOT)

        # 1. Every R.id reference (not only findViewById) must exist.
        for m in RE_ID_ANY.finditer(kt):
            id_refs += 1
            rid = m.group(1)
            if rid not in ids:
                line = kt[: m.start()].count("\n") + 1
                fails.append(f"{rel}:{line}: R.id.{rid} kisi layout me nahi -> NPE risk")

        # 2. Empty listeners on visible controls = dead button.
        for m in RE_EMPTY_LISTENER.finditer(kt):
            line = kt[: m.start()].count("\n") + 1
            fails.append(f"{rel}:{line}: empty listener {{ }} — button inert (kaam nahi karta)")


    # 3. Settings keys: padhe jate hain par likhe nahi → UI nahi hai / typo.
    reads, writes = set(), set()
    for kt in texts.values():
        reads.update(RE_GET.findall(kt))
        writes.update(RE_SET.findall(kt))
        writes.update(RE_TOGGLE_ROW.findall(kt))
    for key in sorted(reads - writes - ALLOW_READ_ONLY):
        warns.append(f"LocalStore key '{key}' sirf padha jata hai — likhne wala UI/bridge nahi mila")

    # 5. Declaration-only private functions (unreachable UI screens).
    all_src = "\n".join(texts.values())
    for name in sorted(set(RE_FUN.findall(all_src))):
        if len(re.findall(r"\b" + re.escape(name) + r"\s*\(", all_src)) == 1:
            warns.append(f"private fun {name}() kahin se call nahi hota (dead UI)")

    # 6. UI hook balance.
    adds = len(re.findall(r"vpnUiHooks\.add\s*\(", all_src))
    clears = len(re.findall(r"vpnUiHooks\.clear\s*\(", all_src))
    if adds > clears:
        warns.append(f"vpnUiHooks: {adds} add / {clears} clear — stale callbacks accumulate ho sakte hain")

    for w in sorted(set(warns)):
        print(f"WARN  {w}")
    for f in sorted(set(fails)):
        print(f"FAIL  {f}")
    print(
        f"\n{id_refs} R.id refs, {len(kt_files)} Kotlin files: "
        f"{len(set(fails))} FAIL, {len(set(warns))} WARN"
    )
    return 1 if fails else 0


if __name__ == "__main__":
    sys.exit(main())
