#!/usr/bin/env python3
"""Control your own Android phone from your laptop, using adb and scrcpy.

First turn on Developer options > Wireless debugging on the phone.
Turn it off again to cut all access.
"""
import shlex, subprocess, sys, time

HELP = """pair IP:PORT         pair once (the phone shows the code)
connect IP:PORT      connect
keep IP:PORT         reconnect whenever the link drops
screen               mirror and control the phone
record FILE.mp4      mirror and record
music                play the phone's audio on the laptop (Android 11+)
apps                 list apps
open PACKAGE         open an app
ls [PATH]            list files, hidden ones included
pull PHONE LOCAL     copy from phone
push LOCAL PHONE     copy to phone (also replaces a file)
rm PHONE             delete one file, after you confirm
sms NUMBER TEXT      fill in a text; you press Send on the phone"""


def run(*cmd):
    return subprocess.run(cmd).returncode


def shell(*args):
    return run("adb", "shell", " ".join(shlex.quote(a) for a in args))


def keep(addr):
    while True:
        state = subprocess.run(["adb", "-s", addr, "get-state"], capture_output=True, text=True)
        if state.stdout.strip() != "device":
            run("adb", "disconnect", addr)
            run("adb", "connect", addr)
        time.sleep(5)


def remove(path):
    return shell("rm", "--", path) if input(f"Delete {path} from the phone? [y/N] ") == "y" else 1


COMMANDS = {
    "pair": (1, lambda a: run("adb", "pair", a)),
    "connect": (1, lambda a: run("adb", "connect", a)),
    "keep": (1, keep),
    "screen": (0, lambda: run("scrcpy", "--stay-awake")),
    "record": (1, lambda f: run("scrcpy", f"--record={f}")),
    "music": (0, lambda: run("scrcpy", "--no-video", "--no-control")),
    "apps": (0, lambda: run("scrcpy", "--list-apps")),
    "open": (1, lambda p: run("scrcpy", f"--start-app={p}")),
    "ls": (None, lambda p="/sdcard/": shell("ls", "-la", "--", p)),
    "pull": (2, lambda s, d: run("adb", "pull", s, d)),
    "push": (2, lambda s, d: run("adb", "push", s, d)),
    "rm": (1, remove),
    "sms": (2, lambda n, t: shell("am", "start", "-a", "android.intent.action.SENDTO",
                                  "-d", f"smsto:{n}", "--es", "sms_body", t)),
}

if __name__ == "__main__":
    name, args = (sys.argv[1:2] or [""])[0], sys.argv[2:]
    count, action = COMMANDS.get(name, (0, None))
    if action is None or (count is not None and len(args) != count) or (count is None and len(args) > 1):
        sys.exit(HELP)
    sys.exit(action(*args))
