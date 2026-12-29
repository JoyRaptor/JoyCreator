"""Every part of the finished app's manifest that a library brought along, each with its reason to be there.

A library can add services, receivers, start-up entries and permissions to the app without a word. In 12-2026 the face
library was found to bring a carrier that reports use of the app to Google. Nothing of ours names such a part, so only a
look at the finished (merged) manifest shows it. Anything here that has no reason in the lists below fails the check, so a
new part, brought by a new library or a new version of one, is a decision and not an accident.

Used by  tools/play/check_play_bundle.py       (a Play bundle, or a merged manifest)
         tools/check_open_doors.py --merged    (Gradle's own merged release manifests, both builds)
"""
import xml.etree.ElementTree as ET
from pathlib import Path

A = "{http://schemas.android.com/apk/res/android}"
SRC = Path(__file__).resolve().parent.parent / "app" / "src"
OURS = ("com.fadcam.", "cc.joycreator.")

# (kind, name) -> which library brings it, and why it may stay. Each reason was read in the library's own code or in the
# merged manifest (12-25-2026, the versions of that day); where nobody has looked, it says "not read".
ALLOWED = {
    ("provider", "androidx.core.content.FileProvider"):
        "our own entry: hands a file to the app a person picks in Share",
    ("meta-data", "android.app.shortcuts"):
        "our own entry: the launcher icon's shortcuts (the Play build has none)",
    ("activity", "com.journeyapps.barcodescanner.CaptureActivity"):
        "the QR reader's own scan screen; closed to other apps, and nothing of ours opens it",
    ("service", "androidx.camera.core.impl.MetadataHolderService"):
        "CameraX: switched off, never runs; it only holds the name of the camera setup",
    ("service", "androidx.room.MultiInstanceInvalidationService"):
        "Room, which keeps our lists of films: only for a database open in two processes; closed to other apps",
    ("receiver", "androidx.profileinstaller.ProfileInstallReceiver"):
        "speeds up the first starts; only Android's own shell may call it",
    ("service", "com.google.android.datatransport.runtime.scheduling.jobscheduling.JobInfoSchedulerService"):
        "the face library's carrier. A job from an older version of the app, or its old store, can still call this. Without "
        "TransportBackendDiscovery it has nowhere to send, and it deletes what it finds",
    ("provider", "androidx.startup.InitializationProvider"):
        "starts the entries below when the app opens",
    ("startup", "androidx.emoji2.text.EmojiCompatInitializer"):
        "newer emoji on older phones: asks the font service that came with the phone for one fixed font name, nothing else; has no connection of its own",
    ("startup", "androidx.lifecycle.ProcessLifecycleInitializer"):
        "tells the app when it comes forward or goes away",
    ("startup", "androidx.profileinstaller.ProfileInstallerInitializer"):
        "speeds up the first starts; works on this phone only",
    ("startup", "okhttp3.internal.platform.PlatformInitializer"):
        "OkHttp: only remembers the app for later; opens no connection at the start",
    ("uses-library", "androidx.camera.extensions.impl"): "CameraX: the phone maker's own camera extras, if there are any; the maker's code is not read",
    ("uses-library", "androidx.window.extensions"): "folding phones: where the fold is; the phone's own code, not read",
    ("uses-library", "androidx.window.sidecar"): "the same on older ones; the phone's own code, not read",
}
# Permissions a library adds. Those our own manifests ask for are read from there.
PERMISSIONS = {
    "DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION": "androidx.core: keeps other apps out of our own listeners",
}
KINDS = ("activity", "activity-alias", "service", "receiver", "provider", "uses-library", "meta-data")


class Node:
    """One element: its name, its android: attributes, its children."""
    def __init__(self, tag, at, kids):
        self.tag, self.at, self.kids = tag, at, kids

    def all(self, tag):
        return [k for k in self.kids if k.tag == tag]


def from_xml(path):
    def node(e):
        at = {k[len(A):] if k.startswith(A) else k: v for k, v in e.attrib.items()}
        return Node(e.tag, at, [node(k) for k in e])
    return node(ET.parse(path).getroot())


def _fields(b):
    i = 0

    def number():
        nonlocal i
        n = shift = 0
        while True:
            c = b[i]
            i += 1
            n |= (c & 127) << shift
            if c < 128:
                return n
            shift += 7
    while i < len(b):
        key = number()
        kind = key & 7
        if kind == 0:
            value = number()
        elif kind == 2:
            size = number()
            value, i = b[i:i + size], i + size
            if len(value) != size:
                raise ValueError("cut short")
        elif kind in (1, 5):
            size = 8 if kind == 1 else 4
            value, i = b[i:i + size], i + size
        else:
            raise ValueError(f"not a bundle's manifest (field type {kind})")
        yield key >> 3, value


def from_bundle(b):
    """A bundle keeps its manifest as protobuf (aapt2's Resources.proto: XmlNode, XmlElement, XmlAttribute)."""
    def element(raw):
        tag, at, kids = "", {}, []
        for f, v in _fields(raw):
            if f == 3:
                tag = v.decode()
            elif f == 4:
                a = {k: w for k, w in _fields(v)}
                at[a.get(2, b"").decode()] = a.get(3, b"").decode()
            elif f == 5:
                kids += [element(w) for k, w in _fields(v) if k == 1]
        return Node(tag, at, kids)
    return next(element(v) for f, v in _fields(b) if f == 1)


def own_permissions():
    names = set()
    for f in SRC.glob("*/AndroidManifest.xml"):
        names |= {e.get(A + "name") for e in ET.parse(f).getroot().iter() if e.tag in ("uses-permission", "permission")}
    return names


def foreign(manifest):
    """(kind, name) of everything in the finished manifest that is not ours."""
    out = []
    for tag in ("uses-permission", "uses-permission-sdk-23", "permission"):
        own = own_permissions()
        out += [("permission", n.at.get("name", "")) for n in manifest.all(tag) if n.at.get("name") not in own]
    app = manifest.all("application")[0]
    for kind in KINDS:
        for n in app.all(kind):
            name = n.at.get("name", "")
            if not name.startswith(OURS):
                out.append((kind, name))
            for m in n.all("meta-data"):
                inner = m.at.get("name", "")
                if m.at.get("value") == "androidx.startup":
                    out.append(("startup", inner))
                elif inner.startswith("backend:"):
                    out.append(("backend", inner))
    return sorted(set(out))


def reason(kind, name):
    if kind == "permission":
        return PERMISSIONS.get(name.rsplit(".", 1)[-1])
    return ALLOWED.get((kind, name))


def check(manifest):
    """Prints the list; returns how many parts have no reason."""
    bad = 0
    parts = foreign(manifest)
    print(f"Parts brought by libraries: {len(parts)}")
    for kind, name in parts:
        why = reason(kind, name)
        print(f"  ok    {kind} {name}: {why}" if why else
              f"  FAIL  {kind} {name}: not ours, and no reason is listed (tools/library_parts.py)")
        bad += not why
    if ("provider", "androidx.startup.InitializationProvider") not in parts:
        print("  FAIL  the libraries' usual parts are not here: the check is not reading the whole manifest")
        bad += 1
    return bad
