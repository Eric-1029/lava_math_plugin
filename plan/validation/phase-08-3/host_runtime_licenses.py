# SPDX-License-Identifier: GPL-3.0-only
"""P8-3: licenses of the host's release runtime classpath, grouped (reuses tools/third_party_notices.py)."""
import sys, collections
from pathlib import Path
PLUGIN = Path(__file__).resolve().parents[3]
sys.dont_write_bytecode = True
sys.path.insert(0, str(PLUGIN / "tools"))
import third_party_notices as t
t.ROOT = PLUGIN.parent / "lava_note"
mods = t.runtime_modules()
by = collections.defaultdict(list)
for g, n, v in mods:
    lic, url, pk = t.pom_info(g, n, v)
    if pk == "pom": continue
    key = " | ".join(x for x, _ in lic) or "(none)"
    path = t.archive(g, n, v)
    emb = [e for e, _ in t.embedded_notices(path)] if path else []
    by[key].append(f"{g}:{n}:{v}" + (f"  [{', '.join(emb)}]" if emb else ""))
total = sum(len(v) for v in by.values())
print("modules", total)
for k, v in sorted(by.items(), key=lambda kv: -len(kv[1])):
    print(f"\n## {k} ({len(v)})")
    for m in v: print("  ", m)
