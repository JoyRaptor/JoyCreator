"""Makes the test files beside it, all but the font: python tools/test-library/make_test_files.py"""
import os, struct, zlib
web = os.path.dirname(os.path.abspath(__file__))

def put(path, text):
    with open(path, "w", encoding="utf-8", newline="\n") as f: f.write(text)

put(os.path.join(web, "joy-library.txt"), """# Joy Creator test folder
warm-paper.css = Warm paper
stripes.png = Blue stripes
hill.svg = Green hill
moving.svg = Moving ball
brush.ttf = Brush
broken.ttf = Broken font
""")
put(os.path.join(web, "warm-paper.css"),
    "#stage{background:#f3e3c3 !important}\n#label{color:#c0281c !important;text-decoration:underline}\n")
put(os.path.join(web, "hill.svg"),
    '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 90 160"><rect width="90" height="160" fill="#bfe6ff"/>'
    '<circle cx="45" cy="150" r="60" fill="#2e8b3d"/></svg>\n')
put(os.path.join(web, "moving.svg"),
    '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 90 160"><circle cx="20" cy="80" r="15" fill="#e0a000">'
    '<animate attributeName="cx" values="20;70;20" dur="2s" repeatCount="indefinite"/></circle></svg>\n')
put(os.path.join(web, "broken.ttf"), "this is not a font\n")

w, h = 540, 960
rows = b"".join(b"\0" + (b"\x1e\x50\xc8" if y // 60 % 2 else b"\x78\xb4\xff") * w for y in range(h))
def part(name, body):
    return struct.pack(">I", len(body)) + name + body + struct.pack(">I", zlib.crc32(name + body))
with open(os.path.join(web, "stripes.png"), "wb") as f:
    f.write(b"\x89PNG\r\n\x1a\n" + part(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0))
            + part(b"IDAT", zlib.compress(rows, 9)) + part(b"IEND", b""))

put(os.path.join(web, "test-card.html"), """<!doctype html><!-- faditor-slide-contract v1 --><html><head><meta charset="utf-8"><style>
html,body{margin:0;color:#fff}
#stage{width:1080px;height:1920px;position:relative;overflow:hidden;background:#222}
#label{position:absolute;left:100px;top:800px;font-size:150px}
</style></head><body><div id="stage"><div id="label">Hello there</div></div>
<script src="gsap.min.js"></script><script src="faditor_runtime.js"></script>
<script>const tl = gsap.timeline({ paused: true });
tl.to('#label', { x: 200, duration: 4 });
Faditor.register(tl, 4000);</script></body></html>
""")
