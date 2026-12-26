"""What the emulator does on this push, by $PLAN. Edited from round to round; see nova.py for the steps."""
import glob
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
    """
    Both builds in turns, as an install by hand leaves them, from storage ("read") and with the app's files still
    in memory ("kept"): first without drawing, then with it. This emulator draws in software and takes longer
    over the first picture than the whole rest of a start; a phone's graphics chip takes a moment. Without
    drawing, what is left is the app's part and Android's.
    """
    # A quarter of the pixels, for the starts that draw.
    n.shell("wm size 540x1170; wm density 225")
    for r in range(4):
        for name, apk in (("306", BASE), ("new", NEW)):
            n.install(apk)
            if r == 0:
                n.log(name, "after install:", n.dexopt_state())
            n.shell("setprop debug.hwui.drawing_enabled false")
            n.trace(f"st_{name}_first_{r}", 5, own=True)
            n.launch(5)
            for i in range(4):
                n.trace(f"st_{name}_kept_{r}{i}", 5, drop=False, own=True)
            for i in range(2):
                n.trace(f"st_{name}_read_{r}{i}", 5, own=True)
            n.shell("setprop debug.hwui.drawing_enabled true")
            for i in range(2):
                n.trace(f"st_{name}_drawn-kept_{r}{i}", 5, drop=False, own=True)


# Screens -----------------------------------------------------------------------------------------

TABS = {"Video": 143, "Audio": 412, "Preferences": 684, "Search": 954}


def tab(name, wait=2.5):
    """The tab bar by place: its labels aren't in uiautomator's list. Home at rest hides it, so a touch first."""
    n.tap_xy(TABS[name], 2200, wait)


def home_down(prefix=""):
    """Last of all: scrolling Home has stopped the emulator (not the app) five times."""
    n.fresh(4)
    n.shot(prefix + "home_1")
    n.swipe(540, 1700, 540, 900, 400, 1)
    n.shot(prefix + "home_2")
    n.swipe(540, 1700, 540, 500, 400, 1)
    n.shot(prefix + "home_3")
    if n.tap("All Videos", exact=False, wait=3):
        n.shot(prefix + "all_videos")


def tour(prefix=""):
    n.fresh(4)
    tab("Audio")
    n.shot(prefix + "tab_audio")
    n.log("audio:", n.words()[:40])
    if n.tap("Night Drive", exact=False, wait=2.5):
        n.shot(prefix + "album")
        if n.tap("Harbor Lights", exact=False, wait=3):
            n.shot(prefix + "album_playing")
            n.tap_xy(400, 2010, 3)
            n.shot(prefix + "now_playing")
            n.shell("input keyevent KEYCODE_MEDIA_PAUSE")
    n.fresh(4)
    tab("Preferences")
    n.shot(prefix + "tab_preferences")
    for row in ("Player", "Appearance", "About"):
        if n.tap(row, wait=2):
            n.shot(prefix + "pref_" + row.lower())
            n.back()
    tab("Search")
    n.shot(prefix + "tab_search")
    n.shell("input text dun")
    time.sleep(2)
    n.shot(prefix + "search_dun")
    n.back()


def pages(prefix=""):
    """The first Home pages as they turn, and the page of whatever is on."""
    n.fresh(3)
    for i in range(8):
        n.shot(f"{prefix}hero_{i}")
        n.tap_xy(1070, 2000, 2.6)  # an empty place: a touch keeps Home from resting
    n.fresh(4)
    n.tap_xy(540, 600, 3)
    n.shot(prefix + "title")
    n.log("title page:", n.words()[:60])
    n.swipe(540, 1700, 540, 600, 400, 1.5)
    n.shot(prefix + "title_2")


def pictures():
    """Kept pictures that are not whole: a JPEG ends in ff d9."""
    n.shell(f"rm -rf /data/local/tmp/cache; cp -r /data/data/{n.PKG}/cache/image_cache /data/local/tmp/cache; chmod -R 755 /data/local/tmp/cache")
    n.adb("pull /data/local/tmp/cache /tmp/cache")
    whole = broken = 0
    for f in glob.glob("/tmp/cache/**/*.1", recursive=True):
        b = open(f, "rb").read()
        if b[:2] != b"\xff\xd8":
            continue
        if b.rstrip(b"\0")[-2:] == b"\xff\xd9":
            whole += 1
        else:
            broken += 1
            head = open(f[:-2] + ".0", errors="replace").read()[:900]
            n.log("NOT WHOLE", os.path.basename(f), len(b), "bytes;", head.replace("\n", " | "))
            os.system(f"cp {f} {n.OUT}/broken_{broken}.jpg")
    n.log("pictures whole:", whole, "not whole:", broken)


def over_306():
    """The new build put over 306 the way a phone does it (no downgrade allowed): the library and the places stay."""
    ask = ("select (select count(*) from videos), (select count(*) from videos where positionMs > 0), "
           "(select count(*) from metadata)")
    n.install(REAL)
    n.launch(6)
    n.shot("home_306")
    n.shell(f"am force-stop {n.PKG}")
    before = n.db(ask).strip()
    n.log("over 306:", n.adb(f"install -r {NEW}", timeout=600).strip()[-60:].replace("\n", " "))
    n.launch(8)
    n.shot("home_over_306")
    n.shell(f"am force-stop {n.PKG}")
    n.log("videos, started, details:", before, "->", n.db(ask).strip())


def held_speed(label, apk):
    """2x under a finger, and Pop-Up Play entered with the finger still down: how fast does the video run in there?"""
    n.install(apk)
    n.shell(f"am force-stop {n.PKG}")
    n.set_pref("PIP", "true")
    n.fresh()
    vid = n.db("select id from videos where fileName like 'Interstellar%'").strip()
    n.play(vid)
    time.sleep(7)
    n.shot(f"player_{label}")
    before = n.speed(5)
    # The player is sideways: 2340 across, 1080 down.
    n.shell(f"input motionevent DOWN {n.small(600)} {n.small(400)}")
    time.sleep(1.5)
    held = n.speed(5)
    n.shot(f"held_{label}")
    n.shell("input keyevent KEYCODE_HOME")
    time.sleep(2.5)
    inside = n.speed(6)
    n.shot(f"popup_{label}")
    n.shell(f"input motionevent UP {n.small(600)} {n.small(400)}")
    after = n.speed(5)
    line = {"build": label, "before": before, "held": held, "popup": inside, "after the finger is lifted": after}
    n.log("SPEED", json.dumps(line))
    n.shell(f"am force-stop {n.PKG}")


# Profile -----------------------------------------------------------------------------------------

def clean_profile():
    """Nothing recorded, nothing compiled. The app itself hands Android its built-in profile once, some
    seconds into its first run (androidx.profileinstaller), and that would count as recorded."""
    n.shell(f"am force-stop {n.PKG}")
    n.log(n.shell(f"cmd package compile --reset {n.PKG}").strip()[-200:])
    for f in (f"/data/misc/profiles/cur/0/{n.PKG}/primary.prof", f"/data/misc/profiles/ref/{n.PKG}/primary.prof"):
        n.shell(f"[ -f {f} ] && : > {f}")
    n.log("profiles now:", n.shell(f"ls -l /data/misc/profiles/cur/0/{n.PKG}/ /data/misc/profiles/ref/{n.PKG}/").strip())


def profile():
    n.smaller_screen()
    n.install(NAMED)
    n.launch(14)
    clean_profile()
    for _ in range(5):
        n.shell(f"am force-stop {n.PKG}")
        time.sleep(1)
        n.launch(5)
        n.save_profile()
    n.dump_profile("startup")
    n.fresh(4)
    n.tap_xy(540, 600, 3)
    for y0, y1 in ((1700, 600), (1700, 600), (600, 1700)):
        n.swipe(540, y0, 540, y1, 250, 0.8)
    n.save_profile()
    n.fresh(4)
    for name in ("Audio", "Preferences", "Search", "Video"):
        tab(name, 2)
        n.shot("walk_" + name.lower())
        for y0, y1 in ((1700, 600), (600, 1700)):
            n.swipe(540, y0, 540, y1, 250, 0.8)
    n.save_profile()
    vid = n.db("select id from videos where fileName like 'Interstellar%'").strip()
    n.play(vid)
    time.sleep(6)
    n.tap_xy(1170, 540)
    time.sleep(2)
    n.save_profile()
    n.dump_profile("all")
    # Home itself last: scrolling it has stopped the emulator.
    n.launch(4)
    for _ in range(2):
        for y0, y1 in ((1700, 700), (1700, 500), (700, 1700), (500, 1700)):
            n.swipe(540, y0, 540, y1, 250, 0.8)
    if n.tap("All Videos", exact=False, wait=2):
        for y0, y1 in ((1700, 500), (1700, 500), (500, 1700)):
            n.swipe(540, y0, 540, y1, 250, 0.8)
        n.back()
    n.save_profile()
    n.dump_profile("all_home")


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
        n.smaller_screen()
        step(over_306)
        step(held_speed, "new", NEW)
        step(held_speed, "306", REAL)
        n.install(NEW)
        step(pages)
        step(pictures)
        step(tour)
        step(home_down)
    n.log("crashes:", n.adb("logcat -d -b crash").strip()[-3000:])


main()
