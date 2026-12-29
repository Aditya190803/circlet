"""Drives the debug build on an emulator through the screens this PR changes and saves screenshots."""
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PKG = "app.circlet.preview"
OUT = sys.argv[1]
os.makedirs(OUT, exist_ok=True)
LOG = open(os.path.join(OUT, "log.txt"), "w")


def log(*a):
    print(*a, flush=True)
    print(*a, file=LOG, flush=True)


def sh(*a):
    return subprocess.run(["adb", "shell", *a], capture_output=True, text=True).stdout


# The image's own launcher stalls now and then, and its dialog would cover the app.
sh("settings", "put", "global", "hide_error_dialogs", "1")

W, H = map(int, re.findall(r"(\d+)x(\d+)", sh("wm", "size"))[-1])
DENSITY = int(re.findall(r"(\d+)", sh("wm", "density"))[-1]) / 160.0
log("screen", W, H, DENSITY)


LOGCAT = subprocess.Popen("adb logcat -v time '*:W' > %s" % os.path.join(OUT, "logcat.txt"), shell=True)


def dp(v):
    return int(v * DENSITY)


DUMPS = [0]


def dump():
    for _ in range(5):
        sh("rm", "-f", "/sdcard/ui.xml")
        r = sh("uiautomator", "dump", "/sdcard/ui.xml")
        x = subprocess.run(["adb", "exec-out", "cat", "/sdcard/ui.xml"], capture_output=True, text=True).stdout
        if x.strip().startswith("<?xml") and "text=" in x:
            DUMPS[0] += 1
            if DUMPS[0] <= 6:
                with open(os.path.join(OUT, "dump-%d.xml" % DUMPS[0]), "w") as f:
                    f.write(x)
            return ET.fromstring(x)
        log("dump failed:", r.strip()[:200])
        if not sh("echo", "ok").strip():
            log("the emulator is gone")
            os._exit(0)
        time.sleep(1.5)
    return ET.fromstring("<hierarchy/>")


def nodes(root=None):
    for n in (root if root is not None else dump()).iter("node"):
        t = (n.get("text") or "") + "|" + (n.get("content-desc") or "")
        x1, y1, x2, y2 = map(int, re.findall(r"-?\d+", n.get("bounds")))
        yield t, (x1, y1, x2, y2)


def find(*texts, exact=True, root=None):
    for t, b in nodes(root):
        parts = t.split("|")
        for want in texts:
            if any((p == want) if exact else (want.lower() in p.lower()) for p in parts if p):
                return b
    return None


def centre(b):
    return (b[0] + b[2]) // 2, (b[1] + b[3]) // 2


def tap(b):
    if b is None:
        log("tap: nothing to tap")
        return
    x, y = centre(b)
    sh("input", "tap", str(x), str(y))
    time.sleep(1.5)


def shot(name):
    with open(os.path.join(OUT, name + ".png"), "wb") as f:
        f.write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)
    log("shot", name)


def swipe_up(frac=0.35):
    sh("input", "swipe", str(W // 2), str(int(H * 0.72)), str(W // 2), str(int(H * (0.72 - frac))), "500")
    time.sleep(1.0)


def scroll_to(*texts, exact=True, top=0.18, bottom=0.62, tries=16):
    for _ in range(tries):
        b = find(*texts, exact=exact)
        if b and H * top < b[1] < H * bottom:
            return b
        if b and b[1] < H * top:
            sh("input", "swipe", str(W // 2), str(int(H * 0.4)), str(W // 2), str(int(H * 0.6)), "500")
            time.sleep(1.0)
            continue
        swipe_up()
    log("not found:", texts, "on screen:", [t for t, _ in nodes() if t != "|"][:40])
    return find(*texts, exact=exact)


def hold_and_shot(x, y, name, ms=4000, after=1.6):
    p = subprocess.Popen(["adb", "shell", "input", "swipe", str(x), str(y), str(x), str(y), str(ms)])
    time.sleep(after)
    shot(name)
    p.wait()
    time.sleep(0.8)


def step(name, fn):
    try:
        fn()
    except Exception as e:  # keep going so one broken step does not lose the rest
        log("step", name, "failed:", repr(e))
        shot("failed-" + name)


def use_demo_backend():
    prefs = '<?xml version="1.0" encoding="utf-8" standalone="yes" ?>\n<map>\n    <boolean name="prefer_fake" value="true" />\n</map>\n'
    with open("/tmp/circlet_debug.xml", "w") as f:
        f.write(prefs)
    subprocess.run(["adb", "push", "/tmp/circlet_debug.xml", "/data/local/tmp/circlet_debug.xml"], check=True)
    sh("chmod", "644", "/data/local/tmp/circlet_debug.xml")
    sh("run-as", PKG, "mkdir", "-p", "shared_prefs")
    sh("run-as", PKG, "cp", "/data/local/tmp/circlet_debug.xml", "shared_prefs/circlet_debug.xml")
    log("prefs:", sh("run-as", PKG, "cat", "shared_prefs/circlet_debug.xml"))


def launch():
    sh("am", "force-stop", PKG)
    sh("am", "start", "-n", PKG + "/app.circlet.MainActivity", "--es", "scenario", "PAIRED")
    time.sleep(14)
    # First launch offers cloud backup and other prompts; step past each one.
    for _ in range(6):
        prompt = find("Wait", "NOT NOW", "SKIP", "LATER", "Not now", "Skip")
        if not prompt:
            break
        log("dismissing a prompt")
        tap(prompt)
        time.sleep(2)


def open_sleep():
    launch()
    b = find("Sleep", "SLEEP") or scroll_to("Sleep")
    tap(b)
    time.sleep(1.5)


def go_back():
    sh("input", "keyevent", "KEYCODE_BACK")
    time.sleep(1.2)


def scroll_top():
    for _ in range(8):
        sh("input", "swipe", str(W // 2), str(int(H * 0.3)), str(W // 2), str(int(H * 0.85)), "250")
    time.sleep(1)


def open_day_with_nap():
    # The demo has a nap every fifth day. Home never goes idle long enough for a UI dump, so pick
    # each recent day on the Trends calendar (which returns to Home on that day), then open the
    # sleep screen from Home's sleep dial by its place on screen.
    today = int(sh("date", "+%d").strip())
    for back in range(8):
        day = today - back
        if day < 1:
            break
        launch()
        tap(find("Trends"))
        time.sleep(2)
        cell = None
        for t, bounds in nodes():
            if t == "%d|" % day and bounds[1] > H * 0.15:
                cell = bounds
                break
        if not cell:
            log("no calendar cell for", day)
            continue
        tap(cell)
        time.sleep(2.5)
        sh("input", "tap", str(int(W * 0.167)), str(int(H * 0.19)))
        time.sleep(2.5)
        if scroll_to("REJECT", top=0.2, bottom=0.8, tries=10):
            log("nap found", back, "days back")
            return True
    return False


def naps():
    if not open_day_with_nap():
        shot("02-naps-none-found")
        return
    scroll_to("NAPS", top=0.1, bottom=0.45)
    shot("02-naps-before-reject")
    tap(find("REJECT"))
    time.sleep(1.5)
    scroll_to("NAPS", top=0.1, bottom=0.45)
    shot("03-naps-after-reject")
    add = find("ADD NAP")
    if add:
        tap(add)
        time.sleep(1.5)
        shot("04-add-nap-sheet")
        save = find("SAVE NAP")
        if save:
            tap(save)
            time.sleep(1.5)
        scroll_to("NAPS", top=0.1, bottom=0.45)
        shot("05-naps-after-add")


def sleep_bars():
    open_sleep()
    b = scroll_to("SLEEP PERFORMANCE", top=0.15, bottom=0.4)
    shot("06-sleep-week-bars")
    hint = find("Tap, or hold and drag, to read")
    if b:
        y = (hint[3] if hint else b[3]) + dp(90)
        hold_and_shot(W // 2 + dp(40), y, "07-sleep-week-bars-held")


def month_bars():
    launch()
    tab = find("Trends")
    tap(tab)
    time.sleep(2)
    shot("08-trends")
    row = scroll_to("Recovery", top=0.15, bottom=0.85)
    tap(row)
    time.sleep(2)
    month = find("Month", "MONTH")
    tap(month)
    time.sleep(2.5)
    shot("09-trend-month")
    hint = find("Tap, or hold and drag, to read")
    if hint:
        y = hint[3] + dp(90)
        hold_and_shot(int(W * 0.62), y, "10-trend-month-held")
        sh("input", "tap", str(int(W * 0.3)), str(y))
        time.sleep(0.5)
        shot("11-trend-month-tapped")


def editor():
    if not open_day_with_nap():
        shot("e0-no-nap-day")
        return
    tap(find("Edit sleep"))
    time.sleep(2)
    shot("e1-edit-sleep-sheet")
    track = find(", WOKE UP", exact=False)
    if track and track[3] - track[1] > dp(100):
        y = (track[1] + track[3]) // 2
        sh("input", "tap", str(track[0] + int((track[2] - track[0]) * 0.72)), str(y))
        time.sleep(1.2)
        shot("e2-edit-sleep-moved")
    go_back()
    time.sleep(1)
    scroll_to("NAPS", top=0.1, bottom=0.45)
    add = scroll_to("ADD NAP", top=0.2, bottom=0.85)
    tap(add)
    time.sleep(2)
    shot("e3-add-nap-sheet")
    track = find(", WOKE UP", exact=False)
    if track and track[3] - track[1] > dp(100):
        y = (track[1] + track[3]) // 2
        x0 = track[0] + int((track[2] - track[0]) * 0.47)
        sh("input", "swipe", str(x0), str(y), str(x0 - dp(60)), str(y), "700")
        time.sleep(1.2)
        shot("e4-add-nap-dragged")


def record_start(name):
    sh("rm", "-f", "/sdcard/%s.mp4" % name)
    proc = subprocess.Popen(["adb", "shell", "screenrecord", "--bit-rate", "6000000", "--time-limit", "40", "/sdcard/%s.mp4" % name])
    time.sleep(1.0)
    return proc


def record_stop(proc, name):
    time.sleep(0.8)
    sh("pkill", "-INT", "screenrecord")
    try:
        proc.wait(timeout=10)
    except Exception:
        proc.kill()
    time.sleep(2)
    subprocess.run(["adb", "pull", "/sdcard/%s.mp4" % name, os.path.join(OUT, name + ".mp4")])
    log("recorded", name)


def press(x, y):
    sh("input", "motionevent", "DOWN", str(int(x)), str(int(y)))


def glide(x0, x1, y, steps=24, pause=0.03):
    for i in range(1, steps + 1):
        sh("input", "motionevent", "MOVE", str(int(x0 + (x1 - x0) * i / steps)), str(int(y)))
        time.sleep(pause)


def lift(x, y):
    sh("input", "motionevent", "UP", str(int(x)), str(int(y)))


def track_at(track, fraction):
    return track[0] + (track[2] - track[0]) * fraction


def motion():
    if not open_day_with_nap():
        shot("m0-no-nap-day")
        return
    tap(find("Edit sleep"))
    time.sleep(2)
    track = find(", WOKE UP", exact=False)
    if not track:
        shot("m0-no-track")
        return
    y = (track[1] + track[3]) // 2
    rec = record_start("timeline")
    for f in (0.72, 0.55, 0.8):
        sh("input", "tap", str(int(track_at(track, f))), str(y))
        time.sleep(1.1)
    x = track_at(track, 0.8)
    press(x, y)
    time.sleep(0.4)
    glide(x, track_at(track, 0.88), y)
    shot("m1-handle-held")
    glide(track_at(track, 0.88), track_at(track, 1.0) - 2, y, steps=12)
    time.sleep(0.4)
    glide(track_at(track, 1.0) - 2, track_at(track, 0.7), y)
    lift(track_at(track, 0.7), y)
    time.sleep(0.8)
    for label in ("+1 min", "+1 min", "−1 min"):
        b = find(label, exact=False)
        if b:
            tap(b)
    record_stop(rec, "timeline")
    go_back()
    time.sleep(1)

    scroll_to("NAPS", top=0.1, bottom=0.45)
    add = scroll_to("ADD NAP", top=0.2, bottom=0.85)
    tap(add)
    time.sleep(2)
    track = find(", WOKE UP", exact=False)
    if not track:
        shot("m0-no-nap-track")
        return
    y = (track[1] + track[3]) // 2
    rec = record_start("nap-problem")
    sh("input", "tap", str(int(track_at(track, 0.04))), str(y))
    time.sleep(1.2)
    sh("input", "tap", str(int(track_at(track, 0.96))), str(y))
    time.sleep(1.6)
    shot("m2-nap-too-long")
    sh("input", "tap", str(int(track_at(track, 0.3))), str(y))
    time.sleep(1.6)
    record_stop(rec, "nap-problem")
    shot("m3-nap-fixed")
    go_back()

    open_sleep()
    b = scroll_to("SLEEP PERFORMANCE", top=0.15, bottom=0.4)
    hint = find("Tap, or hold and drag, to read")
    if b:
        y = (hint[3] if hint else b[3]) + dp(90)
        rec = record_start("bars")
        press(W * 0.15, y)
        time.sleep(0.9)
        glide(W * 0.15, W * 0.85, y, steps=40, pause=0.05)
        shot("m4-bar-held")
        glide(W * 0.85, W * 0.4, y, steps=24, pause=0.05)
        lift(W * 0.4, y)
        record_stop(rec, "bars")


def check_in():
    launch()
    shot("c1-check-in")
    if not find("Caffeine: yes"):
        log("no full-page check-in here", [t for t, _ in nodes() if t != "|"][:40])
        return
    tap(find("Caffeine: yes"))
    tap(find("One more Caffeine"))
    tap(find("Alcohol: no"))
    shot("c2-answered")
    tap(find("Same as", exact=False))
    shot("c3-same-as-the-day-before")
    tap(find("Note for this day"))
    shot("c4-note")
    go_back()
    tap(find("Manage tags"))
    shot("c5-manage-tags")
    go_back()
    tap(find("SAVE"))
    time.sleep(0.3)
    shot("c6-saved")
    log("after save", [t for t, _ in nodes() if t != "|"][:30])


def activities():
    launch()
    close = find("Not today", "NOT TODAY")
    if close:
        tap(close)
    tap(scroll_to("ALL ACTIVITIES", top=0.15, bottom=0.8))
    time.sleep(2)
    shot("a1-activities")
    swipe_up()
    shot("a2-scrolled")
    for _ in range(3):
        sh("input", "swipe", str(W // 2), str(int(H * 0.4)), str(W // 2), str(int(H * 0.8)), "250")
    time.sleep(1)
    if not find("Select"):
        return
    tap(find("Running"))
    shot("a3-running")
    tap(find("All"))
    tap(find("Select"))
    shot("a4-select")
    walks = [b for t, b in nodes() if "Walking" in t and b[1] > H * 0.35]
    log("walks", walks)
    for b in walks[:2]:
        tap(b)
    shot("a5-two-selected")
    tap(find("MERGE"))
    shot("a6-merged")


def pages(name, count):
    shot("%s-1" % name)
    for i in range(2, count + 1):
        swipe_up(0.52)
        shot("%s-%d" % (name, i))


def tab(name):
    go = find(name)
    tap(go)
    scroll_top()


def tour():
    launch()
    close = find("Not today", "NOT TODAY")
    if close:
        tap(close)
    pages("home", 6)
    scroll_top()
    for name in ("SLEEP", "RECOVERY", "STRAIN"):
        tap(find(name))
        pages(name.lower(), 6)
        go_back()


def tabs():
    launch()
    close = find("Not today", "NOT TODAY")
    if close:
        tap(close)
    tab("Health")
    pages("health", 3)
    scroll_top()
    tap(scroll_to("HEALTH MONITOR", top=0.08))
    pages("monitor", 2)
    go_back()
    tap(scroll_to("HEART RATE", top=0.08))
    shot("heart-1")
    go_back()
    tap(scroll_to("STRESS MONITOR", top=0.08))
    pages("stress", 3)
    go_back()
    tab("Trends")
    pages("trends", 4)
    scroll_top()
    tap(scroll_to("HRV", "Heart rate variability", "HEART RATE VARIABILITY", top=0.08))
    pages("hrv", 3)


def rows():
    launch()
    close = find("Not today", "NOT TODAY")
    if close:
        tap(close)
    tab("More")
    pages("more", 3)
    for name, slug, count in (
        ("JOURNAL", "journal", 2), ("SLEEP PLANNER", "planner", 2), ("BREATHE", "breathe", 1),
        ("NOTIFICATIONS", "notifications", 2), ("BACKUP AND DATA", "data", 2),
    ):
        scroll_top()
        tap(scroll_to(name, name.capitalize(), top=0.08, bottom=0.8))
        pages(slug, count)
        go_back()
    scroll_top()
    tap(find("synced", exact=False))
    pages("device", 2)
    go_back()


def workout():
    launch()
    close = find("Not today", "NOT TODAY")
    if close:
        tap(close)
    tap(scroll_to("RUNNING", "Running", top=0.1, bottom=0.8))
    pages("activity", 3)
    go_back()
    scroll_top()
    tap(scroll_to("START ACTIVITY", top=0.1, bottom=0.8))
    shot("start-1")
    tap(find("Running") or find("RUNNING"))
    time.sleep(3)
    for _ in range(3):
        ask = find("While using the app", "Allow", "Not now", "Don\u2019t allow")
        if not ask:
            break
        tap(ask)
    pages("live", 2)
    log("live", [t for t, _ in nodes() if t != "|"][:40])


use_demo_backend()
if os.environ.get("ONLY_CHECK_IN") == "1":
    part = os.environ.get("PART", "pages")
    if part == "pages":
        step("check_in", check_in)
        step("activities", activities)
    if part == "tour":
        step("tour", tour)
    if part == "tabs":
        step("tabs", tabs)
    if part == "rows":
        step("rows", rows)
        step("workout", workout)
    sys.exit(0)
if os.environ.get("ONLY_MOTION") == "1":
    step("motion", motion)
    sys.exit(0)
if os.environ.get("ONLY_EDITOR") == "1":
    step("editor", editor)
    sys.exit(0)
step("naps", naps)
if os.environ.get("ONLY_NAPS") != "1":
    step("sleep_bars", sleep_bars)
    step("month_bars", month_bars)

# Third look at the check-in.
