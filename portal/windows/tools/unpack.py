"""Moves the art written into a stylesheet out into files of its own, and lists them for the program.

Run after copying a new stylesheet in: python tools/unpack.py ui/style.css [more.css]
(Long runs of letters inside a stylesheet can also look like a secret key to the repository's guard.)
"""
import base64, hashlib, pathlib, re, sys

root = pathlib.Path(__file__).resolve().parent.parent
pack = root / "ui" / "pack"
pack.mkdir(exist_ok=True)
kinds = {"font/woff2": "woff2", "image/webp": "webp", "image/png": "png", "image/jpeg": "jpg"}


def keep(m):
    data = base64.b64decode(m[2])
    name = f"{hashlib.sha1(data).hexdigest()[:10]}.{kinds[m[1]]}"
    (pack / name).write_bytes(data)
    return f"/pack/{name}"


for css in sys.argv[1:]:
    path = pathlib.Path(css)
    text = re.sub(r"data:([\w/+.-]+);base64,([A-Za-z0-9+/=]+)", keep, path.read_text(encoding="utf-8"))
    path.write_text(text, encoding="utf-8", newline="\n")

used = set()
for css in (root / "ui").glob("*.css"):
    used |= set(re.findall(r"/pack/([0-9a-f]{10}\.\w+)", css.read_text(encoding="utf-8")))
types = {v: k for k, v in kinds.items()}
rows = []
for f in sorted(pack.iterdir()):
    if f.name not in used:
        f.unlink()
        continue
    rows.append(f'    ("/pack/{f.name}", "{types[f.suffix[1:]]}", include_bytes!("../ui/pack/{f.name}")),')
(root / "src" / "pack.rs").write_text(
    "// Written by tools/unpack.py: the art of the designed pages.\n"
    "pub const PACK: &[(&str, &str, &[u8])] = &[\n" + "\n".join(rows) + "\n];\n",
    encoding="utf-8",
    newline="\n",
)
print(len(rows), "files")
