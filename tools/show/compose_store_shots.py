"""SH2-g: frame raw emulator screens as draft Play store phone screenshots.

Usage:  python -B tools/show/compose_store_shots.py <folder with store_<n>_<room>.png> [out folder]
        (default out: tasks/show/store-drafts)

Each picture: 1080 x 1920 (9:16, so it counts toward Play's recommendation), a room-colour gradient field, one short
caption in a top band, the real screen below it, unedited (scaled only, never stretched). JPEG, no alpha (Play's rule).
Captions and colours follow tasks/show/STORE_SHOTS.md (VisLab is MusicScape, TextLab is TitleScreen since NAME-1);
no "Free", "No ads" or price words on the pictures. Font: Ubuntu (the app's own assets/ubuntu_regular.ttf).
"""
import os
import sys

from PIL import Image, ImageDraw, ImageFont

W, H = 1080, 1920
BAND = 330          # caption band height
MARGIN = 70
FONT = os.path.join(os.path.dirname(__file__), "..", "..", "app", "src", "main", "assets", "ubuntu_regular.ttf")

# room -> (caption, gradient start, gradient end); order = the store order in STORE_SHOTS.md
SHOTS = {
    "studio":      ("Cut video on a timeline", "#35f6bf", "#97fe8b"),
    "joybrush":    ("Pencil, oil and watercolour", "#ff8a3d", "#ffcf4a"),
    "musicscape":  ("Music visuals that move with your song", "#5c43fd", "#35c4f6"),
    "captions":    ("Captions made on your phone", "#4397fd", "#55e0f9"),
    "titlescreen": ("Titles that look like film posters", "#fa3d5d", "#ff008c"),
    "avatar":      ("Turn a drawing into a character", "#cc27ff", "#8c3dfa"),
    "capture":     ("Record your screen, face on top", "#fa3d5d", "#ff6f3d"),
    "joybot":      ("Ask Joybot how, any time", "#cc27ff", "#5c43fd"),
    "library":     ("Your work, in one place", "#4397fd", "#35f6bf"),
    "lobby":       ("One studio, every room", "#ff008c", "#cc27ff"),
}


def hex_rgb(h):
    h = h.lstrip("#")
    return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4))


def gradient(a, b):
    a, b = hex_rgb(a), hex_rgb(b)
    img = Image.new("RGB", (W, H))
    px = img.load()
    for y in range(H):
        for x in range(W):
            t = (x / W * 0.35) + (y / H * 0.65)
            px[x, y] = tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))
    return img


def wrap(draw, text, font, width):
    words, lines, line = text.split(), [], ""
    for w in words:
        trial = (line + " " + w).strip()
        if draw.textlength(trial, font=font) <= width:
            line = trial
        else:
            lines.append(line)
            line = w
    lines.append(line)
    return lines


def compose(raw, room, out_path):
    caption, c0, c1 = SHOTS[room]
    canvas = gradient(c0, c1)
    draw = ImageDraw.Draw(canvas)
    font = ImageFont.truetype(FONT, 76)
    lines = wrap(draw, caption, font, W - 2 * MARGIN)
    y = (BAND - len(lines) * 92) // 2 + 20
    for ln in lines:
        tw = draw.textlength(ln, font=font)
        draw.text(((W - tw) / 2 + 3, y + 4), ln, font=font, fill=(0, 0, 0))      # soft shadow
        draw.text(((W - tw) / 2, y), ln, font=font, fill=(255, 255, 255))
        y += 92
    screen = Image.open(raw).convert("RGB")
    room_h = H - BAND - MARGIN // 2
    scale = min((W - 2 * MARGIN) / screen.width, room_h / screen.height)
    sw, sh = int(screen.width * scale), int(screen.height * scale)
    screen = screen.resize((sw, sh), Image.LANCZOS)
    x = (W - sw) // 2
    shadow = Image.new("RGB", (sw + 24, sh + 24), (0, 0, 0))
    canvas.paste(Image.blend(canvas.crop((x - 12, BAND - 4, x + sw + 12, BAND + sh + 20)), shadow, 0.35),
                 (x - 12, BAND - 4))
    canvas.paste(screen, (x, BAND))
    canvas.save(out_path, "JPEG", quality=90)


def main(src, out):
    os.makedirs(out, exist_ok=True)
    made = []
    for name in sorted(os.listdir(src)):
        if "store_" not in name or not name.endswith(".png"):
            continue
        parts = name[name.index("store_"):-4].split("_", 2)          # store, n, room (the runner puts its own number in front)
        if len(parts) != 3 or parts[2] not in SHOTS:
            continue
        dest = os.path.join(out, "store_%s_%s.jpg" % (parts[1].zfill(2), parts[2]))
        compose(os.path.join(src, name), parts[2], dest)
        made.append(dest)
    for m in made:
        print(m)
    return 0 if made else 1


if __name__ == "__main__":
    sys.exit(main(sys.argv[1], sys.argv[2] if len(sys.argv) > 2 else os.path.join("tasks", "show", "store-drafts")))
