"""Which parts of a RELEASE build can another app on the phone open or send to? Only the ones listed here, each with its
reason. Anything else that is open fails the check, so a new door is a decision and not an accident. The other way round
too: a message this app sends goes to this app only (setPackage), or every app on the phone could hear it.

Usage:
  python -B tools/check_open_doors.py                     the source manifests as a release merges them, and the code
  python -B tools/check_open_doors.py --merged F.xml ...  real merged release manifests (Gradle's own; libraries included)

A door only a phone or emulator script needs belongs in app/src/debug/AndroidManifest.xml, which no release merges.
"""
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

A = "{http://schemas.android.com/apk/res/android}"
T = "{http://schemas.android.com/tools}"
ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "tools"))   # (python -I leaves it out)
import library_parts  # noqa: E402
SRC = ROOT / "app" / "src"

# name (without the package) -> why another app must reach it, and what it can do there
ALLOWED = {
    "cc.joycreator.portal.PortalShareActivity": "Share to Joy Portal; refuses this app's own files, and nothing goes until a device is picked",
    "cc.joycreator.portal.PortalAddActivity": "Joy Portal in the text selection menu; takes only the text it is handed and says so on screen",
    "com.fadcam.SplashActivity": "the launcher starts the app here; it reads nothing it is sent",
    "com.fadcam.joyfolder.studio.ShareInActivity": "Share to Joy Creator; refuses this app's own files from outside (OutsideDoor)",
    "com.fadcam.ui.player.OpenWithActivity": "Open with, for sound, video and pictures; same refusal; it only plays or shows",
    "cc.joycreator.textlab.PackOpenActivity": "opening a .joypack; same refusal; installs only on the person's tap",
    "cc.joycreator.joybrush.android.quicksketch.QuickSketchNote": "Android's note button; off until the person turns it on",
}
# An icon the launcher shows (off until it is the chosen icon). Android requires these to be open.
ICON_ALIAS = re.compile(r"^com\.fadcam\.MainActivity\.\w+Icon$")
# Open, but only to the holder of a permission that only Android itself (or the shell, for the last) can hold.
SYSTEM_ONLY = {
    "android.permission.BIND_QUICK_SETTINGS_TILE", "android.permission.BIND_JOB_SERVICE",
    "android.permission.BIND_ACCESSIBILITY_SERVICE", "android.permission.DUMP",
    "android.permission.BIND_NOTIFICATION_LISTENER_SERVICE",
}
KINDS = ("activity", "activity-alias", "service", "receiver", "provider")


def full(name):
    return "com.fadcam" + name if name.startswith(".") else name if "." in name else "com.fadcam." + name


def parts(path):
    app = ET.parse(path).getroot().find("application")
    out = {}
    for kind in KINDS:
        for e in app.findall(kind) if app is not None else []:
            out[(kind, full(e.get(A + "name")))] = e
    return out


def merged_from_source(flavour):
    """main with the flavour laid over it: enough for a part's name, whether it is open, and its permission."""
    have = {k: dict(v.attrib) for k, v in parts(SRC / "main" / "AndroidManifest.xml").items()}
    for d in (flavour, "release", flavour + "Release"):
        f = SRC / d / "AndroidManifest.xml"
        if not f.exists():
            continue
        for k, e in parts(f).items():
            if e.get(T + "node") == "remove":
                have.pop(k, None)
            else:
                have.setdefault(k, {}).update(e.attrib)
    return have


def doors(have, label):
    bad = 0
    print(f"{label}:")
    for (kind, name), at in sorted(have.items(), key=lambda x: x[0][1]):
        if at.get(A + "exported") != "true":
            continue
        perm = at.get(A + "permission") or at.get(A + "readPermission")
        if perm in SYSTEM_ONLY:
            print(f"  ok    {kind} {name}: only Android may use it ({perm.split('.')[-1]})")
        elif name in ALLOWED:
            print(f"  ok    {kind} {name}: {ALLOWED[name]}")
        elif kind == "activity-alias" and ICON_ALIAS.match(name):
            if at.get(A + "enabled") == "false":
                print(f"  ok    {kind} {name}: a launcher icon")
            else:
                bad += 1
                print(f"  FAIL  {kind} {name}: an icon that is on without being chosen")
        else:
            bad += 1
            print(f"  FAIL  {kind} {name}: any app can open this, and no reason is listed")
    return bad


def argument_text(src, start):
    """The arguments of a call whose opening bracket is just before start."""
    depth, i = 1, start
    while depth and i < len(src):
        depth += {"(": 1, ")": -1}.get(src[i], 0)
        i += 1
    return src[start:i - 1]


def top_commas(s):
    depth = n = 0
    for c in s:
        if c in "([{":
            depth += 1
        elif c in ")]}":
            depth -= 1
        elif c == "," and depth == 0:
            n += 1
    return n


def sources():
    """Every source file of the app and its parts, comments blanked out, lines kept."""
    roots = [SRC / "main", ROOT / "joybrush-android" / "src" / "main", ROOT / "studiokit" / "src" / "main"]
    for f in (f for r in roots if r.exists() for f in r.rglob("*") if f.suffix in (".java", ".kt")):
        raw = f.read_text(encoding="utf-8", errors="replace")
        if "registerReceiver" in raw or "Broadcast(" in raw:
            yield f, re.sub(r"//[^\n]*|/\*.*?\*/", lambda m: re.sub(r"[^\n]", " ", m.group()), raw, flags=re.S)


# A message kept inside the app: sent to its package, or to one named part of it.
KEPT = r"\.\s*(setPackage|setComponent|setClass|setClassName)\s*\(|\bIntent\(\s*[^(),]+(\(\))?\s*,\s*[\w.]+(\.class|::class)"
SEND = re.compile(r"\bsend(?:Ordered|Sticky|StickyOrdered)?Broadcast(?:AsUser|Sync)?\(")


def open_sends(src):
    """Where a source sends a message any app can hear, and how many sends it has in all."""
    found, seen = [], 0
    for m in SEND.finditer(src):
        line = src[src.rfind("\n", 0, m.start()) + 1:m.start()]
        if re.search(r"\b(void|boolean|fun)\s+$", line):
            continue        # the making of a method, not a call
        if re.search(r"LocalBroadcastManager[^;]*$|\b(lbm|localBroadcastManager)\s*\.\s*$", src[max(0, m.start() - 200):m.start()]):
            continue
        seen += 1
        what = argument_text(src, m.end())
        if re.search(KEPT, what):
            continue
        name = re.match(r"\s*(\w+)\s*(,|$)", what)
        if name:
            # From where this message was last made, up to where it is sent.
            made = [k.start() for k in re.finditer(r"\b" + name.group(1) + r"\s*=[^=]|[\w>]\s+" + name.group(1) + r"\s*[,)]", src[:m.start()])]
            since = src[made[-1]:m.start()] if made else ""
            first = since.split(";", 1)[0]
            if re.search(KEPT, first) or re.search(r"\b" + name.group(1) + r"\b[^;=]*?\.\s*(setPackage|setComponent|setClass|setClassName)\s*\(", since):
                continue
        found.append(m.start())
    return found, seen


def senders():
    bad = seen = 0
    for f, src in sources():
        found, n = open_sends(src)
        seen += n
        for at in found:
            bad += 1
            print(f"  FAIL  {f.relative_to(ROOT).as_posix()}:{src.count(chr(10), 0, at) + 1}: any app can hear this; add .setPackage(getPackageName())")
    print(f"messages sent: {seen} looked at, {bad} any app can hear")
    if seen < 40:
        print("  FAIL  too few messages found: the check is not reading the code")
        bad += 1
    # The check itself: what it must catch and what it must let through.
    for want, code in [
        (1, 'Intent i = new Intent(X); sendBroadcast(i);'),
        (1, 'sendBroadcast(new Intent(X));'),
        (1, 'Intent i = new Intent(X); i.setPackage(p); sendBroadcast(i); i = new Intent(Y); sendBroadcast(i);'),
        (1, 'Intent i = new Intent(X); i.putExtra("a", 1); c.sendOrderedBroadcast(i, null);'),
        (0, 'Intent i = new Intent(X).setPackage(p); i.putExtra("a", 1); sendBroadcast(i);'),
        (0, 'Intent i = new Intent(X); i.putExtra("a", 1).setPackage(getPackageName()); sendBroadcast(i);'),
        (0, 'void s(Intent i) { i.setPackage(p); sendBroadcast(i); }'),
        (1, 'void s(Intent i) { sendBroadcast(i); }'),
        (0, 'sendBroadcast(i.setPackage(getPackageName()));'),
        (0, 'sendBroadcast(new Intent(this, Foo.class));'),
        (0, 'LocalBroadcastManager.getInstance(this).sendBroadcast(i);'),
    ]:
        if len(open_sends(code)[0]) != want:
            print(f"  FAIL  the check misreads: {code}")
            bad += 1
    return bad


def listeners():
    """Listeners made while the app runs. Before Android 13 one made without a flag hears every app, on any phone."""
    bad = seen = 0
    for f, src in sources():
        for m in re.finditer(r"\bregisterReceiver\(", src):
            args = argument_text(src, m.end())
            before = src[max(0, m.end() - 200):m.end()]
            at = f"{f.relative_to(ROOT).as_posix()}:{src.count(chr(10), 0, m.end()) + 1}"
            local = re.search(r"LocalBroadcastManager[^;]*$|\b(lbm|localBroadcastManager)\s*\.\s*registerReceiver\($", before)
            if local or re.match(r"\s*null\s*,", args):
                continue
            seen += 1
            if "RECEIVER_NOT_EXPORTED" in args:
                continue
            if "RECEIVER_EXPORTED" not in args and top_commas(args) == 1 and "gpsFilter" in args:
                continue    # Android's own location-switch signal: no other app is allowed to send it
            bad += 1
            print(f"  FAIL  {at}: this listener hears any app; use ContextCompat with RECEIVER_NOT_EXPORTED")
    print(f"listeners made while running: {seen} looked at, {bad} open to other apps")
    if seen < 20:
        print("  FAIL  too few listeners found: the check is not reading the code")
        bad += 1
    return bad


def main(argv):
    if argv[:1] == ["--merged"]:
        if not argv[1:]:
            print("FAIL: no merged manifest given")
            return 1
        bad = 0
        for p in argv[1:]:
            have = {k: v.attrib for k, v in parts(p).items()}
            bad += doors(have, p)
            if len(have) < 40:
                print("  FAIL  too few parts: this is not the whole app's manifest")
                bad += 1
            bad += library_parts.check(library_parts.from_xml(p))
            app = ET.parse(p).getroot().find("application")
            if app.get(A + "debuggable") == "true":
                print("  FAIL  this is a debug build's manifest")
                bad += 1
    else:
        bad = sum(doors(merged_from_source(v), f"{v} release, from source") for v in ("default", "play")) + listeners() + senders()
    print(f"open-doors: {'0 failed' if not bad else str(bad) + ' failed'}")
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
