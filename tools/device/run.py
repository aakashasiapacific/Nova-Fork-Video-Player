"""What the emulator does on this push, by $PLAN. Edited from round to round; see nova.py for the steps."""
import json
import os
import re
import sys
import time
import traceback

import nova as n

REAL = "/tmp/apk/306.apk"
BASE = "/tmp/apk/base.apk"  # 306 with the start recorder
NEW = "/tmp/apk/new.apk"
NAMED = "/tmp/apk/named.apk"


def step(f, *a):
    try:
        t = time.time()
        r = f(*a)
        n.log(f"-- {getattr(f, '__name__', f)} took {time.time() - t:.0f} s")
        return r
    except Exception:
        n.log("FAILED", getattr(f, "__name__", f), traceback.format_exc())


# Starts ------------------------------------------------------------------------------------------

def bench():
    """Both builds in turns, as they are after an install and once Android has compiled them from their profile."""
    # A quarter of the pixels: the emulator draws on the processor, which no phone does.
    n.shell("wm size 540x1170; wm density 225")
    rounds = {}
    for r in range(3):
        for name, apk in (("306", BASE), ("new", NEW)):
            n.install(apk)
            if r == 0:
                n.log(name, "after install:", n.dexopt_state())
            rounds.setdefault(name + ", just installed", []).extend(n.cold_starts(8))
    n.trace("new_installed")
    for name, apk in (("306", BASE), ("new", NEW), ("306", BASE), ("new", NEW)):
        n.install(apk)
        n.shell(f"cmd package compile -m speed-profile -f {n.PKG}")
        rounds.setdefault(name + ", prepared by Android", []).extend(n.cold_starts(7))
        if name == "new":
            n.trace("new_prepared")
    n.report(rounds)


# Screens -----------------------------------------------------------------------------------------

def tour(prefix=""):
    n.launch(6)
    n.shot(prefix + "home_1")
    n.log("home:", n.words())
    n.swipe(540, 1700, 540, 700, 400, 2)
    n.shot(prefix + "home_2")
    n.swipe(540, 1700, 540, 500, 400, 2)
    n.shot(prefix + "home_3")
    for tab in ("Audio", "Preferences", "Search", "Video"):
        n.tap(tab, wait=2.5)
        n.shot(f"{prefix}tab_{tab.lower()}")
        n.log(tab, ":", n.words()[:60])


def pages(prefix=""):
    n.fresh()
    n.tap("Details", exact=True) or n.tap_xy(540, 600)
    time.sleep(2)
    n.shot(prefix + "title")
    n.log("title page:", n.words()[:60])


def held_speed(label, apk):
    """2x under a finger, and Pop-Up Play entered with the finger still down: how fast does the video run in there?"""
    n.install(apk)
    n.fresh()
    vid = n.db("select id from videos where fileName like 'Interstellar%'").strip()
    n.log("Interstellar is video", vid)
    n.play(vid)
    time.sleep(7)
    n.shot(f"player_{label}")
    before = n.speed(6)
    n.shell("input motionevent DOWN 270 1100")
    time.sleep(1.5)
    held = n.speed(5)
    n.shot(f"held_{label}")
    n.shell("input keyevent KEYCODE_HOME")
    time.sleep(2.5)
    inside = n.speed(8)
    n.shot(f"popup_{label}")
    n.shell("input motionevent UP 270 1100")
    after = n.speed(6)
    line = {"build": label, "before": before, "held": held, "popup": inside, "after the finger is lifted": after}
    n.log("SPEED", json.dumps(line))
    n.shell(f"am force-stop {n.PKG}")


# Profile -----------------------------------------------------------------------------------------

def profile():
    n.install(NAMED)
    n.shell(f"cmd package compile --reset {n.PKG}")
    n.shell(f"rm -f /data/misc/profiles/cur/0/{n.PKG}/primary.prof /data/misc/profiles/ref/{n.PKG}/primary.prof")
    for _ in range(4):
        n.shell(f"am force-stop {n.PKG}")
        time.sleep(1)
        n.launch(6)
        n.save_profile()
    n.dump_profile("startup")
    n.launch(4)
    for y in (500, 400, 1700):
        n.swipe(540, 1500, 540, y, 300, 1)
    n.fresh()
    n.tap_xy(540, 600, 3)
    n.swipe(540, 1700, 540, 600, 300, 1)
    n.back()
    for tab in ("Audio", "Preferences", "Search", "Video"):
        n.tap(tab, wait=2)
        n.swipe(540, 1500, 540, 600, 300, 1)
        n.swipe(540, 600, 540, 1500, 300, 1)
    if n.tap("All Videos", exact=False, wait=2):
        n.swipe(540, 1700, 540, 500, 250, 1)
        n.back()
    n.save_profile()
    vid = n.db("select id from videos where fileName like 'Interstellar%'").strip()
    n.play(vid)
    time.sleep(5)
    n.tap_xy(540, 1170)
    time.sleep(2)
    n.save_profile()
    n.dump_profile("all")


def main():
    plan = os.environ.get("PLAN", "tour")
    n.prepare()
    step(n.seed)
    step(n.first_run, REAL)
    if plan == "bench":
        step(bench)
    elif plan == "profile":
        step(profile)
    else:
        n.install(NEW)
        step(tour)
        step(pages)
        step(held_speed, "new", NEW)
        step(held_speed, "306", REAL)
    n.log("crashes:", n.adb("logcat -d -b crash").strip()[-3000:])


main()
