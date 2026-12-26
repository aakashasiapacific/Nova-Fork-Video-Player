"""Drives the app on an Android emulator over adb: a made-up library, cold starts, screenshots.

Used by .github/workflows/nova-test.yml only. Nothing here goes into the app.
"""
import json
import os
import re
import statistics
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PKG = "com.aakash.novafork"
MAIN = PKG + "/.ui.MainActivity"
# The app's settings file, and the switches a check turns (PrefsSettingsStore's names).
PREFS = "settings"
PREF_KEYS = {"PIP": "pip_on_leave"}
OUT = os.environ.get("OUT", "/tmp/out")
os.makedirs(OUT, exist_ok=True)


def sh(cmd, check=False, timeout=300, quiet=True):
    r = subprocess.run(cmd, shell=True, capture_output=True, text=True, timeout=timeout, errors="replace")
    if check and r.returncode != 0:
        raise RuntimeError(f"{cmd}\n{r.stdout}\n{r.stderr}")
    if not quiet:
        print("$", cmd, "\n", r.stdout[-2000:], r.stderr[-1000:], flush=True)
    return r.stdout + r.stderr


def adb(cmd, **kw):
    return sh("adb " + cmd, **kw)


def shell(cmd, timeout=150, **kw):
    try:
        out = sh("adb shell " + quote(cmd), timeout=timeout, **kw)
    except subprocess.TimeoutExpired:
        out = "error: no answer"
    if out.startswith(("adb: no devices", "error: no devices", "error: no answer", "adb: device offline", "error: device offline")):
        # Nothing more comes from it: what there is gets published, and the run fails at once.
        log("THE EMULATOR STOPPED at:", cmd[:200])
        raise SystemExit(1)
    return out


def quote(s):
    return "'" + s.replace("'", "'\\''") + "'"


def log(*a):
    line = " ".join(str(x) for x in a)
    print(line, flush=True)
    with open(f"{OUT}/log.txt", "a") as f:
        f.write(line + "\n")


# Library -----------------------------------------------------------------------------------------

MOVIES = [
    ("Inception", 2010), ("Interstellar", 2014), ("The Dark Knight", 2008), ("Parasite", 2019),
    ("Dune Part Two", 2024), ("Oppenheimer", 2023), ("Spirited Away", 2001), ("Whiplash", 2014),
    ("Mad Max Fury Road", 2015), ("Blade Runner 2049", 2017), ("Arrival", 2016), ("Dangal", 2016),
    ("3 Idiots", 2009), ("Tumbbad", 2018), ("Kishkindha Kaandam", 2024), ("Andhadhun", 2018),
    ("The Social Network", 2010), ("La La Land", 2016), ("Everything Everywhere All at Once", 2022),
    ("Spider-Man Across the Spider-Verse", 2023), ("The Batman", 2022), ("Top Gun Maverick", 2022),
    ("The Shawshank Redemption", 1994), ("Fight Club", 1999), ("Joker", 2019), ("Prisoners", 2013),
]
SHOWS = [("Breaking Bad", 1, 7), ("Severance", 1, 9), ("Severance", 2, 4), ("The Mentalist", 1, 3), ("Panchayat", 1, 8), ("Shogun", 1, 5)]
ALBUMS = [
    ("Night Drive", "Low Tide", 2021, "0x1b1464", "0xff5e3a"),
    ("Paper Moons", "Ada Lark", 2023, "0x3b0a45", "0xf7b733"),
    ("Glass Harbor", "Ada Lark", 2019, "0x0b486b", "0xf56217"),
    ("Slow Weather", "North Pier", 2024, "0x134e5e", "0x71b280"),
]


def seed(folder="/tmp/seed"):
    """Small real video and music files under real titles, pushed to the emulator's storage."""
    os.makedirs(folder, exist_ok=True)
    ff = "ffmpeg -v error -y "
    long = f"{folder}/long.mp4"
    sh(f"{ff} -f lavfi -i gradients=s=1280x720:d=2520:r=1:speed=0.02 -f lavfi -i sine=f=220:d=2520 -shortest "
       f"-c:v libx264 -preset ultrafast -crf 36 -pix_fmt yuv420p -c:a aac -b:a 32k {long}", check=True, timeout=900)
    clip = f"{folder}/clip.mp4"
    sh(f"{ff} -f lavfi -i testsrc2=s=1280x720:d=90:r=24 -f lavfi -i sine=f=330:d=90 -shortest "
       f"-c:v libx264 -preset veryfast -crf 28 -g 48 -pix_fmt yuv420p -c:a aac -b:a 64k {clip}", check=True, timeout=900)
    tree = f"{folder}/tree"
    os.makedirs(f"{tree}/Movies", exist_ok=True)
    for i, (t, y) in enumerate(MOVIES):
        res = "2160p" if i % 5 == 0 else "1080p"
        os.link(long, f"{tree}/Movies/{t.replace(' ', '.')}.{y}.{res}.BluRay.x264.mp4") if not os.path.exists(f"{tree}/Movies/{t.replace(' ', '.')}.{y}.{res}.BluRay.x264.mp4") else None
    for t, s, n in SHOWS:
        d = f"{tree}/Movies/{t}/Season {s}"
        os.makedirs(d, exist_ok=True)
        for e in range(1, n + 1):
            p = f"{d}/{t.replace(' ', '.')}.S{s:02d}E{e:02d}.1080p.WEB-DL.mp4"
            if not os.path.exists(p):
                os.link(long, p)
    os.makedirs(f"{tree}/DCIM/Camera", exist_ok=True)
    for i, seedn in enumerate([3, 11, 27, 42, 64, 90]):
        size = "720x1280" if i % 2 else "1280x720"
        sh(f"{ff} -f lavfi -i gradients=s={size}:d={9 + i * 7}:r=24:speed=0.03:seed={seedn} -c:v libx264 -preset ultrafast -crf 32 "
           f"-pix_fmt yuv420p {tree}/DCIM/Camera/VID_202605{10 + i}_18{20 + i}22.mp4", check=True)
    os.makedirs(f"{tree}/Movies/Clips", exist_ok=True)
    if not os.path.exists(f"{tree}/Movies/Clips/Goa trip sunset.mp4"):
        os.link(clip, f"{tree}/Movies/Clips/Goa trip sunset.mp4")
    names = ["Harbor Lights", "Second Story", "Halfway Home", "Quiet Engines", "Long Way Down", "Afterglow", "Kite Season"]
    for a, (album, artist, year, c0, c1) in enumerate(ALBUMS):
        d = f"{tree}/Music/{artist}/{album}"
        os.makedirs(d, exist_ok=True)
        cover = f"{folder}/cover{a}.jpg"
        sh(f"{ff} -f lavfi -i gradients=s=1000x1000:c0={c0}:c1={c1}:d=1:x0=100:y0=80:x1=900:y1=960 -frames:v 1 {cover}", check=True)
        for n, name in enumerate(names, 1):
            sh(f"{ff} -f lavfi -i sine=f={180 + 20 * n + 9 * a}:d={150 + n * 11} -i {cover} -map 0:a -map 1:v -c:a libmp3lame -b:a 48k "
               f"-c:v copy -id3v2_version 3 -disposition:v attached_pic -metadata title='{name}' -metadata artist='{artist}' "
               f"-metadata album='{album}' -metadata track={n} -metadata date={year} '{d}/{n:02d} {name}.mp3'", check=True)
    for d in ("Movies", "DCIM", "Music"):
        adb(f"push {tree}/{d} /sdcard/", timeout=1200)
    shell("content call --method scan_volume --uri content://media --arg external_primary", timeout=600)
    time.sleep(8)
    log("videos in MediaStore:", shell("content query --uri content://media/external/video/media --projection _id").count("Row:"))
    log("songs in MediaStore:", shell("content query --uri content://media/external/audio/media --projection _id").count("Row:"))


# Device ------------------------------------------------------------------------------------------

def prepare():
    adb("root")
    time.sleep(3)
    adb("wait-for-device")
    for k in ("window_animation_scale", "transition_animation_scale", "animator_duration_scale"):
        shell(f"settings put global {k} 1")
    shell("settings put system screen_off_timeout 1800000")
    shell("svc power stayon true")
    shell("settings put secure immersive_mode_confirmations confirmed")
    shell("cmd uimode night yes")
    shell("input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard")
    # The status bar's demo clock, so pictures compare.
    shell("settings put global sysui_demo_allowed 1")
    log("device:", shell("getprop ro.build.fingerprint").strip(), shell("wm size").strip(), shell("wm density").strip(), shell("nproc").strip(), "cores")


def install(apk):
    out = adb(f"install -r -d -g {apk}", timeout=600)
    shell(f"appops set {PKG} MANAGE_EXTERNAL_STORAGE allow")
    log("install", os.path.basename(apk), out.strip()[-120:])
    return out


def dexopt_state():
    out = shell(f"dumpsys package dexopt")
    m = re.search(r"\[" + re.escape(PKG) + r"\](.*?)(?=\n  \[|\Z)", out, re.S)
    return re.sub(r"\s+", " ", m.group(1)).strip()[:400] if m else "?"


def home():
    shell("input keyevent KEYCODE_HOME")


def cold_start(drop=True, settle=4.6):
    """One launch of a process that isn't running; milliseconds to the first drawn frame (and fully drawn, if said)."""
    shell(f"am force-stop {PKG}")
    if drop:
        shell("sync; echo 3 > /proc/sys/vm/drop_caches")
    time.sleep(1.2)
    adb("logcat -c")
    out = shell(f"am start-activity -W -n {MAIN} -a android.intent.action.MAIN -c android.intent.category.LAUNCHER")
    time.sleep(settle)
    total = re.search(r"TotalTime: (\d+)", out)
    state = re.search(r"LaunchState: (\w+)", out)
    cat = adb("logcat -d -s ActivityTaskManager:I NovaStart:I")
    full = re.search(r"Fully drawn " + re.escape(PKG) + r"/\S+: \+(?:(\d+)s)?(\d+)ms", cat)
    own = re.search(r"NovaStart\s*: (.*)", cat)
    home()
    return {
        "total": int(total.group(1)) if total else None,
        "state": state.group(1) if state else "?",
        "full": (int(full.group(1) or 0) * 1000 + int(full.group(2))) if full else None,
        "own": own.group(1).strip() if own else None,
    }


def median(v):
    v = [x for x in v if x is not None]
    return round(statistics.median(v)) if v else None


def cold_starts(n):
    """[n] cold starts, after two that warm the machine up and are not counted."""
    return [cold_start() for _ in range(n + 2)][2:]


def report(rounds):
    """The app's own times (StartTimes) and Android's, by build and state."""
    keys = ("app", "screen", "drawn", "picture")
    for label, runs in rounds.items():
        own = [dict(re.findall(r"(drawn|picture|app|screen) (-?\d+)", r["own"])) for r in runs if r["own"]]
        line = {"label": label, "n": len(runs), "android_first_frame": median([r["total"] for r in runs])}
        for k in keys:
            v = sorted(int(o[k]) for o in own if k in o)
            line[k] = {"median": median(v), "min": v[0], "max": v[-1], "n": len(v)} if v else None
        log("START", json.dumps(line))
        with open(f"{OUT}/bench.jsonl", "a") as f:
            f.write(json.dumps({**line, "runs": runs}) + "\n")


def trace(name, seconds=7, drop=True, own=False):
    """A system trace of one cold start, for tools/device/trace.sql and starts.sql. [own]: also what the app measured itself."""
    shell(f"am force-stop {PKG}")
    if own:
        adb("logcat -c")
    if drop:
        shell("sync; echo 3 > /proc/sys/vm/drop_caches")
    time.sleep(1.2)
    p = subprocess.Popen(["adb", "shell", f"perfetto -o /data/misc/perfetto-traces/{name}.pftrace -t {seconds}s -b 96mb "
                          f"sched/sched_switch sched/sched_wakeup sched/sched_waking sched/sched_blocked_reason am wm gfx view dalvik res ss binder_driver input -a {PKG}"],
                         stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    time.sleep(1.2)
    shell(f"am start-activity -W -n {MAIN} -a android.intent.action.MAIN -c android.intent.category.LAUNCHER")
    p.communicate(timeout=60)
    adb(f"pull /data/misc/perfetto-traces/{name}.pftrace /tmp/{name}.pftrace")
    shell(f"rm -f /data/misc/perfetto-traces/{name}.pftrace")
    if own:
        time.sleep(1)
        log("OWN", name, adb("logcat -d -s NovaStart:I | grep -o 'drawn.*'").strip())
    home()


def shot(name):
    subprocess.run(f"adb exec-out screencap -p > {OUT}/{name}.png", shell=True, timeout=60)


def dump():
    for _ in range(4):
        out = shell("uiautomator dump /sdcard/ui.xml")
        if "dumped" in out:
            x = shell("cat /sdcard/ui.xml")
            i = x.find("<?xml")
            try:
                return ET.fromstring(x[i:].strip().encode())
            except ET.ParseError:
                pass
        time.sleep(0.7)
    return None


def find(text, root=None, exact=True, nth=0):
    root = root if root is not None else dump()
    if root is None:
        return None
    hits = []
    for n in root.iter("node"):
        for k in ("text", "content-desc"):
            v = n.get(k) or ""
            if (v == text) if exact else (text.lower() in v.lower()):
                x0, y0, x1, y1 = map(int, re.findall(r"-?\d+", n.get("bounds")))
                hits.append(((x0 + x1) // 2, (y0 + y1) // 2, (x0, y0, x1, y1)))
                break
    return hits[nth] if len(hits) > nth else None


def tap(text, exact=True, nth=0, wait=1.2):
    h = find(text, exact=exact, nth=nth)
    if h is None:
        log("NOT FOUND:", text)
        return False
    shell(f"input tap {h[0]} {h[1]}")
    time.sleep(wait)
    return True


def small(x):
    """Places are written for a 1080 x 2340 screen; [smaller_screen] shrinks it."""
    return round(x * SCALE)


SCALE = 1.0


def smaller_screen():
    """The same page (384 x 832 dp) with fewer pixels: at 1080 x 2340 the emulator's software graphics sometimes stop for good."""
    global SCALE
    SCALE = 2 / 3
    shell("wm size 720x1560; wm density 300")


def tap_xy(x, y, wait=1.0):
    shell(f"input tap {small(x)} {small(y)}")
    time.sleep(wait)


def swipe(x0, y0, x1, y1, ms=300, wait=1.0):
    shell(f"input swipe {small(x0)} {small(y0)} {small(x1)} {small(y1)} {ms}")
    time.sleep(wait)


def back(wait=1.0):
    shell("input keyevent KEYCODE_BACK")
    time.sleep(wait)


def launch(wait=4):
    shell(f"am start-activity -n {MAIN} -a android.intent.action.MAIN -c android.intent.category.LAUNCHER")
    time.sleep(wait)


def fresh(wait=5):
    """The app from nothing, on Home."""
    shell(f"am force-stop {PKG}")
    launch(wait)


def play(video_id):
    """Opens the player as the app does. Needs root: the player isn't open to other apps."""
    log(shell(f"am start-activity -n {PKG}/.player.PlayerActivity --el {VIDEO_EXTRA} {video_id}").strip())


VIDEO_EXTRA = "com.aakash.novafork.extra.VIDEO_ID"


def playback():
    """Where the video is now, in ms, and the phone's clock, from the app's media session."""
    out = shell("dumpsys media_session")
    now = float(shell("cat /proc/uptime").split()[0]) * 1000
    m = re.search(re.escape(PKG) + r".*?state=PlaybackState \{state=\w+\(?(\d*)\)?, position=(\d+),.*?speed=([\d.]+), updated=(\d+)", out, re.S)
    if not m:
        return None
    position, rate, updated = int(m.group(2)), float(m.group(3)), int(m.group(4))
    return position + (now - updated) * rate, now


def speed(seconds):
    """
    How many seconds of video go by in one second, over [seconds]. The app tells its session a new
    place only once it is 1.5 s off what the last one leads to, so short looks are up to that much out.
    """
    a = playback()
    time.sleep(seconds)
    b = playback()
    if not a or not b:
        return None
    return round((b[0] - a[0]) / (b[1] - a[1]), 2)


def set_pref(key, value):
    """A switch in the app's settings, while it is closed. The file is only there once one was changed."""
    folder = f"/data/data/{PKG}/shared_prefs"
    f, name = f"{folder}/{PREFS}.xml", PREF_KEYS[key]
    kept = shell(f"cat {f} 2>/dev/null") if "yes" in shell(f"[ -f {f} ] && echo yes") else "<map>\n</map>\n"
    kept = re.sub(rf'\s*<boolean name="{name}"[^>]*/>', "", kept).replace("<map />", "<map>\n</map>")
    kept = kept.replace("</map>", f'<boolean name="{name}" value="{value}" />\n</map>')
    if "<?xml" not in kept:
        kept = "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n" + kept
    with open("/tmp/prefs.xml", "w") as out:
        out.write(kept)
    adb("push /tmp/prefs.xml /data/local/tmp/prefs.xml")
    shell(f"mkdir -p {folder}; cp /data/local/tmp/prefs.xml {f}; U=$(stat -c %u /data/data/{PKG}); chown -R $U:$U {folder}; chmod 771 {folder}; chmod 660 {f}; restorecon -R {folder}")
    log("setting:", shell(f"grep '{name}' {f}").strip())


def save_profile():
    """Has Android write down what the app has run so far."""
    shell(f"pkill -USR1 -f {PKG}")
    time.sleep(2.5)


def dump_profile(name):
    shell("rm -f /data/misc/profman/*")
    log(shell(f"cmd package dump-profiles --dump-classes-and-methods {PKG}").strip())
    files = shell("ls /data/misc/profman").split()
    log("profile files:", files)
    for f in files:
        if PKG in f:
            adb(f"pull /data/misc/profman/{f} {OUT}/profile_{name}.txt")


def words():
    """Every text on screen, for finding one's way without a picture."""
    root = dump()
    if root is None:
        return []
    return [(n.get("text") or n.get("content-desc")) for n in root.iter("node") if (n.get("text") or n.get("content-desc"))]


def first_run(apk, wait=100):
    """Installs, lets the library fill with posters from TMDB, and leaves a few videos half watched."""
    install(apk)
    launch(15)
    log("first screen:", words()[:40])
    shot("first_run")
    end = time.time() + wait
    while time.time() < end:
        time.sleep(10)
        left = db("select count(*) from videos where matchState='PENDING' and present=1")
        log("not looked up yet:", left)
        if left.strip() == "0":
            break
    time.sleep(12)
    watched_some()


def db(sql):
    return shell(f"sqlite3 /data/data/{PKG}/databases/{DB} {quote(sql)}")


DB = "nova.db"


def watched_some():
    global DB
    shell(f"am force-stop {PKG}")
    log("databases:", shell(f"ls /data/data/{PKG}/databases").split())
    now = int(time.time() * 1000)
    picks = [("Inception%", 0.42, 1), ("Severance.S01E03%", 0.66, 2), ("Oppenheimer%", 0.18, 3), ("Panchayat.S01E02%", 0.8, 5), ("Goa trip%", 0.5, 8)]
    for like, part, hours in picks:
        db(f"update videos set positionMs=cast(durationMs*{part} as integer), lastPlayedAt={now - hours * 3600000}, playCount=1 where fileName like '{like}'")
    for like in ("Severance.S01E01%", "Severance.S01E02%", "Panchayat.S01E01%", "Breaking.Bad.S01E01%", "Joker%"):
        db(f"update videos set watched=1, positionMs=0, playCount=1, lastPlayedAt={now - 26 * 3600000} where fileName like '{like}'")
    log("in progress:", db("select count(*) from videos where positionMs>0"))
    launch(12)
    home()
    time.sleep(4)
