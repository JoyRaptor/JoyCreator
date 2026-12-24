"""BRA-1: the brush files someone brings along from Photoshop, Procreate and Krita, made by us (nobody's brushes are copied).

Each brush asks for one thing its own program would draw, so a test, or an eye, can see whether it came across. The
layouts are the real ones (`make_test_abr.py`, `make_test_procreate.py`, and Krita's as read from its source); the
settings are the ones those programs write.

Usage: py make_arrival_brushes.py <out folder>
Writes: Photoshop set.abr, Photoshop old.abr (version 2), Procreate set.brushset, Krita set.bundle, All sets.zip,
        Broken set.abr (cut off half way), Photoshop set (1).abr (the same set again).
"""
import base64, os, struct, sys, zipfile, zlib

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import make_test_abr as ps
import make_test_procreate as pc


# ---- pictures ---------------------------------------------------------------------------------------

def leaf(w, h):
    """A leaf lying on its side, its stem at the left: wider than tall, and not the same mirrored."""
    def f(x, y):
        u, v = (x + .5) / w, abs((y + .5) / h - .5) * 2
        edge = max(0.0, 1 - (2 * u - 1) ** 2) ** .8 * (.55 + .45 * u)
        vein = v < .07 and u < .9
        return 0 if v >= edge or vein else 255
    return bytes(f(x, y) for y in range(h) for x in range(w))


def png_gray(w, h, gray):
    return pc.png(w, h, lambda x, y: gray[y * w + x])


# ---- Photoshop --------------------------------------------------------------------------------------

def pct(v): return b"UntF#Prc" + struct.pack(">d", v)
def px(v): return b"UntF#Pxl" + struct.pack(">d", v)
def deg(v): return b"UntF#Ang" + struct.pack(">d", v)
def yes(v): return b"bool" + (b"\1" if v else b"\0")
def enum(kind, v): return b"enum" + ps.key(kind) + ps.key(v)


def dyn(control=0, jitter=0, minimum=0, fade=25):
    """One dynamics object as Photoshop writes it: the 25 fade steps are there whatever the control."""
    return ps.objc("brVr", [ps.item("bVTy", ps.long_v(control)), ps.item("fStp", ps.long_v(fade)),
                            ps.item("jitter", pct(jitter)), ps.item("Mnm ", pct(minimum))])


def round_tip(size, hard=100, angle=0, roundness=100, spacing=10):
    return ps.objc("computedBrush", [ps.item("Dmtr", px(size)), ps.item("Hrdn", pct(hard)), ps.item("Angl", deg(angle)),
                                     ps.item("Rndn", pct(roundness)), ps.item("Spcn", pct(spacing)), ps.item("Intr", yes(True)),
                                     ps.item("flipX", yes(False)), ps.item("flipY", yes(False))])


def picture_tip(uid, size, angle=0, spacing=25, flip_x=False):
    return ps.objc("sampledBrush", [ps.item("Dmtr", px(size)), ps.item("Angl", deg(angle)), ps.item("Rndn", pct(100)),
                                    ps.item("Spcn", pct(spacing)), ps.item("Intr", yes(True)), ps.item("flipX", yes(flip_x)),
                                    ps.item("flipY", yes(False)), ps.item("sampledData", ps.text_v(uid))])


def ps_brush(name, tip, *items):
    off = {"Wtdg": yes(False), "Nose": yes(False), "Rpt ": yes(False), "useDualBrush": yes(False)}
    given = {k: v for k, v in items}
    return ps.objc("brushPreset", [ps.item("Nm  ", ps.text_v(name)), ps.item("Brsh", tip)]
                   + [ps.item(k, v) for k, v in {**off, **given}.items()])


def options(opacity=100, flow=100, mode="Nrml"):
    return ps.objc("null", [ps.item("Opct", pct(opacity)), ps.item("flow", pct(flow)), ps.item("Md  ", enum("BlnM", mode))])


def abr(brushes, tips):
    samples = b""
    for uid, w, h, gray in tips:
        entry = bytes([len(uid)]) + uid.encode("ascii") + b"\0" * 10 + struct.pack(">iiii", 0, 0, h, w) + struct.pack(">HB", 8, 0) + gray
        samples += ps.u32(len(entry)) + ps.pad4(entry)
    desc = ps.u32(16) + ps.body("", "null", [ps.item("Brsh", ps.list_v(brushes))])
    data = struct.pack(">HH", 6, 1)
    for name, payload in (("samp", samples), ("desc", desc)):
        data = ps.pad4(data + b"8BIM" + name.encode("ascii") + ps.u32(len(payload)) + payload)
    return data


def photoshop():
    return abr([
        # Shape dynamics are on for the size alone; every other object in the file says "off" with 25 fade steps.
        ps_brush("Ink, pressure size", round_tip(24), ("szVr", dyn(2)), ("minimumDiameter", pct(40)), ("angleDynamics", dyn()), ("opVr", dyn()), ("prVr", dyn())),
        ps_brush("Marker, all controls off", round_tip(40, hard=90), ("szVr", dyn()), ("opVr", dyn()), ("prVr", dyn()), ("toolOptions", options(opacity=60))),
        ps_brush("Watercolor wash", round_tip(60, hard=20), ("szVr", dyn()), ("opVr", dyn(2)), ("prVr", dyn()), ("Rpt ", yes(True)), ("Wtdg", yes(True))),
        ps_brush("Calligraphy 45", round_tip(36, angle=45, roundness=20, spacing=4)),
        ps_brush("Leaves, scattered", picture_tip("leaf", 40, spacing=60), ("szVr", dyn(0, jitter=50)), ("angleDynamics", dyn(0, jitter=100)),
                 ("useScatter", yes(True)), ("scatterDynamics", dyn(0, jitter=200)), ("bothAxes", yes(False)), ("Cnt ", ps.long_v(2)),
                 ("H   ", pct(10)), ("Strt", pct(0)), ("Brgh", pct(20)), ("colorDynamicsPerTip", yes(True))),
        ps_brush("Rope, follows the line", picture_tip("leaf", 30, spacing=90, flip_x=True), ("szVr", dyn()), ("angleDynamics", dyn(6))),
        ps_brush("Tapered pen, fades out", round_tip(20), ("szVr", dyn(1, fade=60))),
        ps_brush("Shadow, multiply", round_tip(50, hard=0), ("toolOptions", options(opacity=40, mode="Mltp")), ("useDualBrush", yes(True))),
        ps_brush("Акварель", round_tip(30, hard=50), ("opVr", dyn(2, minimum=10))),
        ps_brush("筆ペン", round_tip(28, roundness=60, angle=30), ("szVr", dyn(2))),
    ], [("leaf", 200, 100, leaf(200, 100))])


def second(tip, mode, spacing, count=1, thrown=0):
    """Photoshop's Dual Brush: a second tip that breaks up the first."""
    return ("dualBrush", ps.objc("dualBrush", [
        ps.item("useDualBrush", yes(True)), ps.item("Flip", yes(False)), ps.item("Brsh", tip), ps.item("BlnM", enum("BlnM", mode)),
        ps.item("useScatter", yes(thrown > 0)), ps.item("Spcn", pct(spacing)), ps.item("Cnt ", ps.long_v(count)),
        ps.item("bothAxes", yes(True)), ps.item("countDynamics", dyn()), ps.item("scatterDynamics", dyn(0, jitter=thrown))]))


def photoshop_second():
    """BRA-c: each main tip alone, then with a second tip, so an eye can see what the second one does. For the walks; the app's own test files do without it."""
    import random
    rnd = random.Random(7)
    grit = bytes(255 if rnd.random() < .45 else 0 for _ in range(48 * 48))
    return abr([
        ps_brush("A round, alone", round_tip(60, spacing=5)),
        ps_brush("A round, grit darkens", round_tip(60, spacing=5), second(picture_tip("grit", 40, spacing=60), "Drkn", 60)),
        ps_brush("A round, leaves multiply", round_tip(60, spacing=5), second(picture_tip("leaf", 30, spacing=90), "Mltp", 90, 2, thrown=80)),
        ps_brush("A round, small rounds burn", round_tip(60, spacing=5), second(round_tip(12), "linearBurn", 130)),
        ps_brush("B leaf, alone", picture_tip("leaf", 70, spacing=30)),
        ps_brush("B leaf, grit darkens", picture_tip("leaf", 70, spacing=30), second(picture_tip("grit", 40, spacing=60), "Drkn", 60)),
    ], [("leaf", 200, 100, leaf(200, 100)), ("grit", 48, 48, grit)])


def photoshop_old():
    """Version 2, as Photoshop 6 wrote it: no descriptors, a record per brush."""
    def name(s): return ps.u32(len(s) + 1) + ps.u16s(s + "\0")
    round_one = struct.pack(">IHHHhH", 0, 15, 35, 50, 30, 80)
    gray = leaf(48, 24)
    picture = (struct.pack(">IH", 0, 40) + name("Old leaf") + b"\1" + struct.pack(">hhhh", 0, 0, 24, 48)
               + struct.pack(">iiii", 0, 0, 24, 48) + struct.pack(">HB", 8, 0) + gray)
    out = struct.pack(">HH", 2, 2)
    for kind, record in ((1, round_one), (2, picture)):
        out += struct.pack(">HI", kind, len(record)) + record
    return out


# ---- Procreate --------------------------------------------------------------------------------------

def procreate():
    a = {"authorName": "jb-tools test"}
    straight = ["{0, 0}", "{1, 1}"]
    brushes = [
        ({"name": "Studio pen", "maxSize": 0.3, "plotSpacing": 0.03, "dynamicsPressureSize": 0.8, "dynamicsPressureSizeCurve": straight,
          "pencilTaperStartLength": 0.4, "pencilTaperEndLength": 0.4, "shapeRoundness": 1.0}, True, False),
        ({"name": "Soft glaze", "maxSize": 1.0, "plotSpacing": 0.05, "paintOpacity": 0.4, "dynamicsPressureOpacity": 1.0, "shapeRoundness": 1.0}, True, False),
        ({"name": "Chalk", "maxSize": 0.7, "plotSpacing": 0.06, "grainDepth": 0.7, "shapeRoundness": 1.0}, True, True),
        ({"name": "Built-in grain", "maxSize": 0.5, "plotSpacing": 0.06, "grainDepth": 0.5, "bundledGrainPath": "Grain 1"}, True, False),
        ({"name": "Flat, turns with the line", "maxSize": 0.6, "plotSpacing": 0.04, "shapeRoundness": 0.3, "shapeRotation": 1.0}, True, False),
        ({"name": "Confetti", "maxSize": 0.4, "plotSpacing": 0.9, "shapeRoundness": 1.0, "dynamicsJitterHue": 0.5}, True, False),
        ({"name": "Кисть", "maxSize": 0.3, "plotSpacing": 0.05, "shapeRoundness": 1.0}, True, False),
    ]
    shape = pc.png(64, 64, pc.disc(64, False))
    grain = pc.png(64, 64, lambda x, y: (x * 37 + y * 91 + (x * y) % 53) & 255)
    ids = ["7A0C1D2A-0000-4000-8000-0000000000%02d" % i for i in range(len(brushes))]
    files = []
    for uid, (b, s, g) in zip(ids, brushes):
        files += pc.brush_zip({**a, **b}, shape=shape if s else None, grain=grain if g else None, folder=uid + "/")
    files.append(("brushset.plist", pc.plistlib.dumps({"name": "Arrivals", "brushes": ids}, fmt=pc.plistlib.FMT_BINARY)))
    return files


# ---- Krita ------------------------------------------------------------------------------------------

def kpp(name, tip, resources="", engine="paintbrush", **params):
    base = {"PressureSize": "false", "PressureOpacity": "true", "OpacityUseCurve": "false", "OpacityValue": "1", "PressureFlow": "false",
            "PressureRotation": "false", "PressureScatter": "false", "CompositeOp": "normal", "EraserMode": "false", "PaintOpAction": "2"}
    base.update({k.replace("__", "/"): v for k, v in params.items()})
    base["brush_definition"] = tip
    xml = '<Preset paintopid="%s" name="%s" embedded_resources="%d">' % (engine, name, 1 if resources else 0)
    xml += "".join('<param type="string" name="%s"><![CDATA[%s]]></param>' % (k, v) for k, v in base.items())
    xml += ("<resources>%s</resources>" % resources if resources else "") + "</Preset>"

    def chunk(tag, data):
        return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)
    # Qt writes the older text chunk while the words fit Latin-1, and the international one when they do not.
    try: text = chunk(b"zTXt", b"preset\0\0" + zlib.compress(xml.encode("latin-1")))
    except UnicodeEncodeError: text = chunk(b"iTXt", b"preset\0\1\0\0\0" + zlib.compress(xml.encode("utf-8")))
    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", 1, 1, 8, 0, 0, 0, 0)) + text
            + chunk(b"IDAT", zlib.compress(b"\0\0")) + chunk(b"IEND", b""))


def auto_tip(size, ratio=1, fade=1, kind="circle", angle=0, spacing=0.1, auto=None):
    return ('<Brush type="auto_brush" BrushVersion="2" spacing="%s" angle="%s" density="1" randomness="0" useAutoSpacing="%d" autoSpacingCoeff="%s">'
            '<MaskGenerator type="%s" id="default" diameter="%s" ratio="%s" hfade="%s" vfade="%s" spikes="2"/></Brush>'
            % (spacing, angle, 1 if auto else 0, auto or 1, kind, size, ratio, fade, fade))


def sensor(uid, curve="0,0;1,1", **more):
    return '<!DOCTYPE params><params id="%s"%s><curve>%s;</curve></params>' % (uid, "".join(' %s="%s"' % i for i in more.items()), curve)


def gbr(w, h, gray, name):
    n = name.encode() + b"\0"
    return struct.pack(">7I", 28 + len(n), 2, w, h, 1, 0x47494D50, 25) + n + gray


def krita():
    ink = bytes(255 - v for v in leaf(120, 60))  # Krita's grey tips are ink on white
    inside = '<resource type="brushes" name="leaf" filename="leaf.png" md5sum="0"><![CDATA[%s]]></resource>' % base64.b64encode(png_gray(120, 60, ink)).decode()
    files = [("mimetype", b"application/x-krita-resourcebundle")]
    presets = [
        ("Flat pen, turns", kpp("Flat pen, turns", auto_tip(30, ratio=.3, spacing=.05), PressureRotation="true", RotationSensor=sensor("drawingangle", angleOffset="0"))),
        ("Soft airbrush", kpp("Soft airbrush", auto_tip(80, fade=0, spacing=.05), OpacityValue="0.3")),
        ("Square, tilts wide", kpp("Square, tilts wide", auto_tip(40, kind="rect"), PressureSize="true", SizeValue="1", SizeUseSameCurve="false",
                                   SizeSensor=sensor("declination", "0,1;1,0.2"))),
        ("Dotted", kpp("Dotted", auto_tip(16, spacing=1.5))),
        ("Leaf inside", kpp("Leaf inside", '<Brush type="png_brush" BrushVersion="2" filename="leaf.png" scale="0.5" spacing="0.8" angle="0"/>', inside,
                            PressureSize="true", SizeSensor=sensor("pressure"))),
        ("GIMP leaf beside", kpp("GIMP leaf beside", '<Brush type="gbr_brush" BrushVersion="2" filename="leaf.gbr" scale="1" spacing="0.8" angle="0"/>')),
        ("Lost tip", kpp("Lost tip", '<Brush type="png_brush" BrushVersion="2" filename="nowhere.png" scale="1" spacing="0.1"/>', PressureSize="true", SizeSensor=sensor("pressure"))),
        ("Eraser", kpp("Eraser", auto_tip(50), EraserMode="true")),
        ("Scatter small", kpp("Scatter small", auto_tip(20, spacing=.5), PressureScatter="true", ScatterValue="0.5", ScatterSensor=sensor("fuzzy"))),
        ("Blender", kpp("Blender", auto_tip(40), engine="colorsmudge", SmudgeRateValue="0.8", PressureSmudgeRate="true", PressureColorRate="false")),
        ("和筆", kpp("和筆", auto_tip(24, auto=.4), PressureSize="true", SizeSensor=sensor("pressure", "0,0.2;0.5,0.6,is_corner;1,1"), SizeUseSameCurve="false")),
    ]
    for name, data in presets: files.append(("paintoppresets/%s.kpp" % name.replace(" ", "_"), data))
    files.append(("brushes/leaf.gbr", gbr(60, 30, leaf(60, 30), "leaf")))
    return files


def main(out):
    os.makedirs(out, exist_ok=True)

    def put(name, data):
        open(os.path.join(out, name), "wb").write(data)
        print(name, len(data), "bytes")
    whole = photoshop()
    put("Photoshop set.abr", whole)
    put("Photoshop set (1).abr", whole)
    put("Broken set.abr", whole[:len(whole) * 2 // 3])
    put("Photoshop old.abr", photoshop_old())
    put("Second tips.abr", photoshop_second())
    pc.write_zip(os.path.join(out, "Procreate set.brushset"), procreate())
    pc.write_zip(os.path.join(out, "Krita set.bundle"), krita())
    inside = [("sets/", b""), ("sets/__MACOSX/._Photoshop set.abr", b"\0")]
    for n in ("Photoshop set.abr", "Procreate set.brushset", "Krita set.bundle"):
        inside.append(("sets/" + n, open(os.path.join(out, n), "rb").read()))
    inside.append(("sets/read me.txt", b"Thank you"))
    pc.write_zip(os.path.join(out, "All sets.zip"), inside)


if __name__ == "__main__":
    main(sys.argv[1])
