"""profile_rules.py <profile_startup.txt> <profile_all.txt>: writes the app's baseline and start profiles.

The two files come from the emulator (nova-test.yml, "[profile]"): what the app with its real names ran
during cold starts, and during a walk through its pages and a video.

- app/src/main/baselineProfiles/startup-prof.txt: what a start uses. The build puts it first in the APK.
- app/src/main/baseline-prof.txt: the same, what the walk used, and every page of the app by wildcard,
  so a page the walk missed is prepared too.
"""
import re
import sys

HEAD = """# Baseline profile: the code Android prepares as it installs the app, so the first start and the first
# scroll don't run unprepared. Written by tools/device/profile_rules.py from a recorded run of the app on
# an emulator; record it again when the start or a page changes a lot (docs/ARCHITECTURE.md).
"""

WILDCARDS = """HPLcom/aakash/novafork/ui/**;->**(**)**
HPLcom/aakash/novafork/data/**;->**(**)**
HPLcom/aakash/novafork/player/**;->**(**)**
HPLcom/aakash/novafork/AppGraph;->**(**)**
HPLcom/aakash/novafork/NovaApp;->**(**)**
"""


def rules(path):
    """{what: flags}; classes have no flags."""
    out = {}
    for line in open(path, errors="replace"):
        line = line.strip()
        m = re.match(r"^([HSP]*)(L[^;]+;(?:->.+)?)$", line)
        if not m or "$$ExternalSynthetic" in line or "-$$Nest" in line or line.startswith("[") or "$$inlined$" in line and "->" not in line:
            continue
        out[m.group(2)] = m.group(1)
    return out


def written(rules_):
    return "".join(f"{flags}{what}\n" for what, flags in sorted(rules_.items()))


startup, everything = rules(sys.argv[1]), rules(sys.argv[2])
start = {w: ("HSP" if "->" in w else "") for w, f in startup.items() if "->" not in w or "S" in f or "H" in f}
rest = {w: ("HP" if "->" in w else "") for w, f in everything.items() if w not in start}
with open("app/src/main/baselineProfiles/startup-prof.txt", "w") as f:
    f.write(written(start))
with open("app/src/main/baseline-prof.txt", "w") as f:
    f.write(HEAD + WILDCARDS + written({**rest, **start}))
print(len(start), "for the start,", len(rest), "more")
