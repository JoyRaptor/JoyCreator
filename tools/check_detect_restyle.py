"""Fails while Smart Detection's screens still wear FadCam's look (FOLD-1, restyle pass 2).

House rules checked: on/off settings are tick boxes (never the robot switch), colours come from the
house palette, settings rows have hover labels, and the paper pinboard decor (torn cards, clips,
tape, hanging string) is off unless the person ticks it.
Run: python -B tools/check_detect_restyle.py
"""
import glob
import io
import os
import re
import sys

APP = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), 'app', 'src', 'main')
RES = os.path.join(APP, 'res', 'layout')
JAVA = os.path.join(APP, 'java', 'com', 'fadcam')


def read(path):
    return io.open(path, encoding='utf-8').read()


LAYOUTS = sorted(glob.glob(os.path.join(RES, '*forensic*.xml'))) + [
    os.path.join(RES, n) for n in ('fragment_lab_sidebar.xml', 'fragment_settings_motion_lab.xml')]
SOURCES = sorted(glob.glob(os.path.join(JAVA, 'forensics', 'ui', '*.java'))) + [
    os.path.join(JAVA, 'ui', n) for n in ('MotionLabSettingsFragment.java', 'MotionLabInfoBottomSheetFragment.java')]

bad = []

for path in LAYOUTS:
    text = read(path)
    name = os.path.basename(path)
    if 'JoybotSwitch' in text:
        bad.append(name + ': on/off still uses the sliding robot switch')
    for hit in sorted(set(re.findall(r'@android:color/(?:white|darker_gray)|\?attr/colorHeading|\?android:attr/colorBackground', text))):
        bad.append(name + ': colour from outside the house palette: ' + hit)
    if 'MaterialButton' in text:
        bad.append(name + ': themed Material button instead of a flat house pill')

for path in SOURCES:
    code = re.sub(r'//[^\n]*|/\*.*?\*/', '', read(path), flags=re.S)
    name = os.path.basename(path)
    if re.search(r'\bColor\.(?:WHITE|BLACK)\b|\bR\.attr\.colorButton\b', code):
        bad.append(name + ': paints with FadCam theme colours')

sidebar = read(os.path.join(RES, 'fragment_lab_sidebar.xml'))
for row in ('row_lab_info', 'row_lab_export', 'row_lab_insights', 'row_lab_hide_thumbnails',
            'row_lab_pinboard', 'row_lab_clip_style', 'row_lab_tape_style'):
    m = re.search(r'<LinearLayout\b[^>]*@\+id/' + row + r'"[^>]*>', sidebar)
    if not m:
        bad.append('sidebar: row missing: ' + row)
    elif 'android:tooltipText' not in m.group(0):
        bad.append('sidebar: row has no hover label: ' + row)
for box in ('row_lab_hide_thumbnails_tick', 'row_lab_pinboard_tick'):
    if not re.search(r'DetectTickBox\b[^>]*@\+id/' + box + '"', sidebar):
        bad.append('sidebar: tick box missing: ' + box)
motion = read(os.path.join(RES, 'fragment_settings_motion_lab.xml'))
for box in ('switch_motion_enabled', 'switch_motion_auto_torch'):
    if not re.search(r'DetectTickBox\b[^>]*@\+id/' + box + '"', motion):
        bad.append('motion settings: tick box missing: ' + box)

smart = read(os.path.join(RES, 'fragment_settings_digital_forensics.xml'))
for box in ('row_df_enabled_tick', 'row_df_overlay_tick', 'row_df_evidence_tick'):
    if not re.search(r'DetectTickBox\b[^>]*@\+id/' + box + '"', smart):
        bad.append('smart detection settings: tick box missing: ' + box)
if 'newInstanceWithSwitch' in read(os.path.join(JAVA, 'ui', 'DigitalForensicsSettingsFragment.java')):
    bad.append('smart detection settings: on/off still hides behind a pop-up switch')
if re.search(r'android:textColor="@color/s_go(?:_end)?"', motion):
    bad.append('motion settings: the monitor is still green terminal text')

adapter = read(os.path.join(JAVA, 'forensics', 'ui', 'ForensicsGalleryAdapter.java'))
if not re.search(r'getBoolean\(\s*PREF_PINBOARD\s*,\s*false\s*\)', adapter):
    bad.append('gallery: the paper pinboard decor is not off by default')
if 'setFlat(' not in adapter:
    bad.append('gallery: cards have no flat house face')
gallery = read(os.path.join(JAVA, 'forensics', 'ui', 'ForensicsGalleryFragment.java'))
if not re.search(r'void onDraw\([^{]*\{\s*if \(!adapter\.isPinboard\(\)\)\s*return;', gallery):
    bad.append('gallery: the hanging string is drawn on flat cards too')

for b in bad:
    print('DETECT LOOK', b)
print('detect restyle check:', 'FAIL' if bad else 'ok', len(bad))
sys.exit(1 if bad else 0)
