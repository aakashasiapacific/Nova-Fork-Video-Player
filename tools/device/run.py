"""What the emulator does on this push. Edited from round to round; see nova.py for the steps."""
import glob
import os
import time
import traceback

import nova as n

BASE = "/tmp/apk/base.apk"
NEW = "/tmp/apk/new.apk"


def step(f, *a):
    try:
        t = time.time()
        r = f(*a)
        n.log(f"-- {getattr(f, '__name__', f)} took {time.time() - t:.0f} s")
        return r
    except Exception:
        n.log("FAILED", getattr(f, "__name__", f), traceback.format_exc())


def baseline():
    """Build 306 as it is after an install, and once Android has compiled it from its profile."""
    n.log("after install:", n.dexopt_state())
    n.bench("306 as installed", 12)
    n.trace("base_installed")
    n.bench("306 as installed, files in memory", 8, drop=False)
    n.log(n.shell(f"cmd package compile -m speed-profile -f {n.PKG}").strip())
    n.log("after compile:", n.dexopt_state())
    n.bench("306 compiled from its profile", 12)
    n.trace("base_compiled")
    n.log(n.shell(f"cmd package compile -m speed -f {n.PKG}").strip())
    n.bench("306 fully compiled", 10)
    n.shell(f"cmd package compile --reset {n.PKG}")
    n.log("after reset:", n.dexopt_state())


def tour():
    n.launch(6)
    n.shot("home_1")
    n.log("home:", n.words())
    n.swipe(540, 1900, 540, 700, 250, 1.5)
    n.shot("home_2")
    n.swipe(540, 1900, 540, 500, 250, 1.5)
    n.shot("home_3")
    for tab in ("Audio", "Preferences", "Search", "Video"):
        n.tap(tab, wait=2.5)
        n.shot(f"tab_{tab.lower()}")
        n.log(tab, ":", n.words()[:60])


def main():
    n.prepare()
    step(n.seed)
    step(n.first_run, BASE)
    step(baseline)
    step(tour)
    n.log("crashes:", n.adb("logcat -d -b crash").strip()[-3000:])


main()
