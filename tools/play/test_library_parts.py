"""Run: python -B tools/play/test_library_parts.py   What the libraries' parts check must catch, and must let through."""
import contextlib
import io
import pathlib
import sys
import tempfile

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent.parent))
import library_parts as lp  # noqa: E402

USUAL = ('<provider android:name="androidx.startup.InitializationProvider">'
         '<meta-data android:name="androidx.lifecycle.ProcessLifecycleInitializer" android:value="androidx.startup"/></provider>'
         '<activity android:name="com.fadcam.MainActivity"/><service android:name="cc.joycreator.Something"/>')
CARRIER = "com.google.android.datatransport.runtime."


def number(n):
    out = b""
    while n > 127:
        out, n = out + bytes([n & 127 | 128]), n >> 7
    return out + bytes([n])


def field(n, b):
    return number(n << 3 | 2) + number(len(b)) + b


def packed(node):
    """The same element as a bundle keeps it (with a number field, a source line, in between, as real ones have)."""
    b = field(3, node.tag.encode())
    for k, v in node.at.items():
        b += field(4, field(1, lp.A[1:-1].encode()) + field(2, k.encode()) + field(3, v.encode()) + number(5 << 3) + number(300))
    for k in node.kids:
        b += field(5, packed(k))
    return field(1, b) + field(3, number(1 << 3) + number(7))


def bad(parts, before=""):
    """How many parts have no reason, read as a merged manifest and as a bundle: both must agree."""
    text = f'<manifest xmlns:android="{lp.A[1:-1]}">{before}<application>{parts}</application></manifest>'
    with tempfile.TemporaryDirectory() as t, contextlib.redirect_stdout(io.StringIO()):
        f = pathlib.Path(t) / "AndroidManifest.xml"
        f.write_text(text, encoding="utf-8")
        xml = lp.from_xml(f)
        n = lp.check(xml)
        assert lp.check(lp.from_bundle(packed(xml))) == n, "the bundle reads differently"
    return n


assert bad(USUAL) == 0
assert bad(USUAL + f'<service android:name="{CARRIER}scheduling.jobscheduling.JobInfoSchedulerService"/>') == 0
# the reports' way out: the service, and the sender named in it
assert bad(USUAL + f'<service android:name="{CARRIER}backends.TransportBackendDiscovery"><meta-data '
           'android:name="backend:com.google.android.datatransport.cct.CctBackendFactory" android:value="cct"/></service>') == 2
assert bad(USUAL + f'<receiver android:name="{CARRIER}scheduling.jobscheduling.AlarmManagerSchedulerBroadcastReceiver"/>') == 1
assert bad(USUAL + '<provider android:name="ai.onnxruntime.TelemetryInitializer"/>') == 1
# one nobody has heard of yet, of every kind
for kind in lp.KINDS:
    assert bad(USUAL + f'<{kind} android:name="org.example.New"/>') == 1, kind
assert bad(USUAL.replace("</provider>", '<meta-data android:name="org.example.Start" android:value="androidx.startup"/></provider>')) == 1
# permissions: ours from our own manifests, the known one, a new one
assert bad(USUAL, '<uses-permission android:name="android.permission.CAMERA"/>') == 0
assert bad(USUAL, '<uses-permission android:name="com.fadcam.beta.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"/>') == 0
assert bad(USUAL, '<uses-permission android:name="com.google.android.gms.permission.AD_ID"/>') == 1
# a manifest it cannot read right must not pass as clean
assert bad('<activity android:name="com.fadcam.MainActivity"/>') == 1
print("library parts: ok")
