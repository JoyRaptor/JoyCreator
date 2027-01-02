"""Coverage check: every click-listened view built in code needs a hover label.

A view counts as labelled when the same file names it (setContentDescription / setTooltipText / contentDescription= /
tooltipText=) or passes it to a naming helper (describe, named, label, hover, tip, desc, Name), or with words to
CaptureSigns.press, which hands them to SheetKit.label (looked up each time: if it stops doing so, it no longer counts).
Avatar and motion-blur paths are skipped (owned by other lanes). Fails (exit 1) on any unlabelled view.
Run: python -B tools/check_hover_code.py [--list]
"""
import glob
import os
import re
import sys

SKIP_WORDS = ('avatar', 'motion')
NAMERS = r'\w*(describe|named|Name|label|Label|hover|Hover|tip|Tip|Desc|desc)\w*'
CAPTURE_SIGNS = 'app/src/main/java/com/fadcam/ui/capture/CaptureSigns.java'


def press_labels():
    """Does CaptureSigns.press(view, words) still give the view its label?"""
    if not os.path.exists(CAPTURE_SIGNS):
        return False
    s = open(CAPTURE_SIGNS, encoding='utf-8', errors='ignore').read()
    m = re.search(r'static void press\(@NonNull View (\w+), @NonNull CharSequence (\w+)\) \{(.*?)\n    \}', s, re.S)
    return bool(m and re.search(r'^[^/\n]*\bSheetKit\.label\(' + m.group(1) + r', ' + m.group(2) + r'\);', m.group(3), re.M))


PRESS_LABELS = press_labels()
bad = []
roots = ['app', 'studiokit', 'joybrush', 'joybrush-android', 'joybrush-core', 'joybrush-androidkit']
files = []
for r in roots:
    files += glob.glob(r + '/**/src/main/**/*.java', recursive=True) + glob.glob(r + '/**/src/main/**/*.kt', recursive=True)
for f in sorted(set(files)):
    fl = f.replace(os.sep, '/').lower()
    if any(w in fl for w in SKIP_WORDS):
        continue
    s = open(f, encoding='utf-8', errors='ignore').read()
    seen = set()
    for m in re.finditer(r'(\w+)\.setOnClickListener', s):
        v = m.group(1)
        if v in ('this', 'itemView', 'root', 'view', 'v', 'dialog', 'sheet') or v in seen:
            continue
        seen.add(v)
        if re.search(r'\b' + v + r'\s*\.\s*(setContentDescription|setTooltipText)\(', s):
            continue
        if re.search(r'\b' + v + r'\s*\.\s*(contentDescription|tooltipText)\s*=', s):
            continue
        if re.search(NAMERS + r'\(\s*' + v + r'\s*[,)]', s):
            continue
        if PRESS_LABELS and re.search(r'\bCaptureSigns\s*\.\s*press\(\s*' + v + r'\s*,(?!\s*(""|null)\s*\))', s):
            continue
        # only views created in code (declared with new or a builder) count
        d = re.search(r'\b(ImageButton|ImageView|AppCompatImageView|AppCompatImageButton|FrameLayout|LinearLayout|View|TextView)\s+'
                      + v + r'\s*=\s*new|val\s+' + v + r'\s*=\s*(ImageButton|ImageView|View|FrameLayout|LinearLayout|TextView)\(', s)
        if d:
            bad.append((f.replace(os.sep, '/'), v, d.group(1) or 'view'))
if '--list' in sys.argv:
    for f, v, k in bad:
        print(f, v, k)
for f, v, k in bad:
    print('NO HOVER LABEL', f, v, k)
print('hover-code check:', 'FAIL' if bad else 'ok', len(bad))
sys.exit(1 if bad else 0)
