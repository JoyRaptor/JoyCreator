# Detect, old and new side by side (FR1-d4 pictures; FR1-d5, d6, d7 kept selectable): the classic gallery is what opens, the
# menu and the pages behind it are ours, and Detect's own menu changes either. Pictures of each for the owner to choose from,
# and CHECK lines that the choice does what it says and is still there after the app was closed.
# Moments are rows written into the throwaway emulator's own store, their pictures drawn here; no camera, no model.
. "$HERE_LIB/lib_app.sh"
start_clean
adb root >/dev/null 2>&1; settle 5; adb wait-for-device
DB="/data/data/$PKG/databases/digital_forensics.db"
SEED="/data/data/$PKG/files/seed"
verdict() { if [ "$2" = yes ]; then echo "CHECK $1: PASS"; else echo "CHECK $1: FAIL"; fi; }
has() { [ "$(python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1")" != 0 ]; }
both() { dump; if has "$2" && ! has "$3"; then verdict "$1" yes; else verdict "$1" no; fi; }
detect() { adb shell am start -n "$PKG/com.fadcam.MainActivity" --es open_overlay detect >/dev/null; settle "${1:-8}"; }
SIZE=$(adb shell wm size | tr -d '\r' | sed -n 's/.*: *\([0-9]*\)x\([0-9]*\).*/\1 \2/p' | tail -1)
WIDE=${SIZE% *}; HIGH=${SIZE#* }
up() { swipe $((WIDE / 2)) $((HIGH * 3 / 4)) $((WIDE / 2)) $((HIGH / 4)) 400; settle 2; }
menu() { tap_text "button_lab_menu"; settle 3; }
row() { tap_text "$1" || { up; tap_text "$1"; } || { up; tap_text "$1"; }; }       # a row of the menu, wherever it has scrolled to
shut() { key 4; settle 2; }

through_intro
detect 8
settle 20
adb shell am force-stop "$PKG"
APPUID=$(adb shell stat -c %u "/data/data/$PKG" | tr -d '\r')
W=/tmp/dchoice; mkdir -p $W
python3 - $W <<'PY'
# Sixteen small drawn scenes: a sky of some hour, ground, and one plain figure. Standard library only.
import random, struct, sys, zlib
w, h = 480, 270
def png(path, px):
    raw = b"".join(b"\0" + bytes(px[y * w * 3:(y + 1) * w * 3]) for y in range(h))
    def chunk(t, d): return struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d) & 0xffffffff)
    open(path, "wb").write(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0)) + chunk(b"IDAT", zlib.compress(raw, 6)) + chunk(b"IEND", b""))
def box(px, x0, y0, x1, y1, c):
    for y in range(max(0, int(y0)), min(h, int(y1))):
        for x in range(max(0, int(x0)), min(w, int(x1))): px[(y * w + x) * 3:(y * w + x) * 3 + 3] = bytes(c)
def disc(px, cx, cy, r, c):
    for y in range(max(0, int(cy - r)), min(h, int(cy + r) + 1)):
        for x in range(max(0, int(cx - r)), min(w, int(cx + r) + 1)):
            if (x - cx) ** 2 + (y - cy) ** 2 <= r * r: px[(y * w + x) * 3:(y * w + x) * 3 + 3] = bytes(c)
SKIES = [((250, 190, 120), (120, 150, 210)), ((130, 190, 240), (200, 225, 245)), ((40, 50, 90), (150, 90, 110)), ((15, 18, 35), (40, 45, 70))]
KINDS = ["person", "car", "dog", "cat"]
for i in range(16):
    r = random.Random(100 + i)
    top, low = SKIES[i % 4]
    px = bytearray(w * h * 3)
    for y in range(h):
        t = y / (h * 0.62)
        c = [int(top[k] + (low[k] - top[k]) * min(1, t)) for k in range(3)] if y < h * 0.62 else [int(v * (0.9 - 0.3 * (y - h * 0.62) / (h * 0.38))) for v in (70, 110, 70)]
        px[y * w * 3:(y + 1) * w * 3] = bytes(c) * w
    box(px, 0, h * 0.44, w, h * 0.62, [int(v * (0.5 + 0.1 * (i % 3))) for v in (95, 80, 70)])          # a wall or hedge behind
    for k in range(3): box(px, 40 + k * 150 + r.randint(-10, 10), h * 0.30, 100 + k * 150, h * 0.62, (60 + 20 * k, 62, 70))
    kind = KINDS[(i * 3 + i // 4) % 4]
    x = r.randint(110, w - 110); g = h * 0.86; ink = [r.randint(20, 60), r.randint(20, 60), r.randint(30, 90)]
    coat = [r.randint(120, 230), r.randint(60, 200), r.randint(50, 200)]
    if kind == "person":
        box(px, x - 16, g - 92, x + 16, g - 34, coat); box(px, x - 15, g - 36, x - 2, g, ink); box(px, x + 2, g - 36, x + 15, g, ink); disc(px, x, g - 106, 13, (225, 185, 150))
    elif kind == "car":
        box(px, x - 80, g - 44, x + 80, g - 12, coat); box(px, x - 46, g - 70, x + 40, g - 44, coat); box(px, x - 38, g - 64, x + 32, g - 46, (170, 200, 220))
        disc(px, x - 48, g - 10, 15, (20, 20, 22)); disc(px, x + 48, g - 10, 15, (20, 20, 22))
    else:
        tall = 30 if kind == "dog" else 20
        box(px, x - 34, g - tall - 22, x + 30, g - tall, coat); disc(px, x + 38, g - tall - 26, 13 if kind == "dog" else 11, coat)
        for lx in (-28, -14, 12, 24): box(px, x + lx, g - tall, x + lx + 6, g, coat)
        box(px, x - 44, g - tall - 30 if kind == "cat" else g - tall - 18, x - 34, g - tall - 12, coat)
    png("%s/p%d.png" % (sys.argv[1], i + 1), px)
    open("%s/p%d.kind" % (sys.argv[1], i + 1), "w").write(kind)
PY
adb shell mkdir -p "$SEED"
NOW=$(( $(adb shell date +%s | tr -d '\r') * 1000 ))
{
    echo "INSERT OR REPLACE INTO media_asset (media_uid,current_uri,display_name,size_bytes,duration_ms,first_seen_at,last_seen_at,link_status) VALUES ('seedm','file://$SEED/take.mp4','Garden take.mp4',1048576,90000,$NOW,$NOW,'LINKED');"
    for i in $(seq 1 16); do
        adb push $W/p$i.png "$SEED/p$i.png" >/dev/null </dev/null
        kind=$(cat $W/p$i.kind)
        case $kind in person) type=PERSON;; car) type=VEHICLE;; *) type=PET;; esac
        at=$((NOW - i * i * 1500000))                                   # from minutes ago to four days back
        sure=0.$((55 + i * 37 % 43))
        echo "INSERT OR REPLACE INTO ai_event (event_uid,media_uid,event_type,class_name,start_ms,end_ms,confidence,priority,detected_at_epoch_ms,first_seen_epoch_ms,last_seen_epoch_ms,sample_count,peak_confidence,media_missing) VALUES ('seede$i','seedm','$type','$kind',$((i * 4000)),$((i * 4000 + 3000)),$sure,1,$at,$at,$at,3,$sure,0);"
        echo "INSERT OR REPLACE INTO ai_event_snapshot (snapshot_uid,event_uid,media_uid,captured_epoch_ms,timeline_ms,event_type,class_name,confidence,image_uri) VALUES ('seeds$i','seede$i','seedm',$at,$((i * 4000)),'$type','$kind',$sure,'file://$SEED/p$i.png');"
    done
} > $W/seed.sql
adb shell chown -R "$APPUID:$APPUID" "$SEED"
adb push $W/seed.sql /data/local/tmp/seed.sql >/dev/null
adb shell "sqlite3 $DB < /data/local/tmp/seed.sql" 2>&1 | tee "$OUT/seed.log"
adb shell "sqlite3 $DB 'select count(*) from ai_event_snapshot'" | tee -a "$OUT/seed.log"
adb shell chown "$APPUID:$APPUID" "$DB" "$DB-wal" "$DB-shm" 2>/dev/null
[ -n "${DETECT_SEED_ONLY:-}" ] && return 0          # detect_save.sh borrows the sixteen moments and the helpers above

# ---- 1. Nothing chosen: the classic gallery opens, the menu is ours
launch_app; settle 8
detect 8
shot old_gallery; both "nothing chosen: the classic gallery opens" "text_lab_stat_count" "detect_wall_count"
dump old_gallery
hold_text "text_gallery_title"; settle 2; shot old_gallery_selecting; tap_text "button_lab_close_selection"; settle 2     # not Back: that leaves Detect, still selecting
menu; shot old_gallery_our_menu; both "nothing chosen: the menu is ours" "detect_menu_close" "row_lab_insights"
dump old_gallery_our_menu
up; shot old_gallery_our_menu_choices; dump old_gallery_our_menu_choices
row "Pinboard"; settle 2; shut; settle 1; shot old_gallery_pinboard
menu; row "Pinboard"; settle 1; shut

# ---- 2. Our pages from the classic gallery (d6, d7, d5)
detect 6
menu; tap_text "hour by hour"; settle 4
shot our_activity; dump our_activity
both "nothing chosen: the activity page is ours" "detect_hours" "forensics_insights"
shut
menu; tap_text "in one file"; settle 4
shot our_export; both "nothing chosen: the export page is ours" "detect_export_save" "button_export_start"
dump our_export
shut; detect 6
tap_text "text_gallery_title"; settle 4
tap_text "look_details" || tap_text "imageViewerMore"; settle 3
shot our_picture_details; dump our_picture_details
shut; shut; detect 6

# ---- 3. Classic pages ticked: the classic menu, summary, export and picture details
menu; row "detect_choice_pages"; settle 1; shut
menu; shot classic_menu; both "classic pages: the classic menu opens" "row_lab_insights" "detect_menu_close"
dump classic_menu
tap_text "row_lab_insights"; settle 4; shot classic_activity; dump classic_activity; shut; detect 6
menu; tap_text "row_lab_export"; settle 4; shot classic_export; dump classic_export; shut; detect 6
tap_text "text_gallery_title"; settle 4
tap_text "look_details" || tap_text "imageViewerMore"; settle 3
shot classic_picture_details; dump classic_picture_details
shut; shut
adb shell am force-stop "$PKG"; settle 1; launch_app; settle 8; detect 8
menu; both "classic pages: still chosen after the app was closed" "row_lab_classic_pages" "detect_menu_close"
shot classic_menu_way_back
tap_text "row_lab_classic_pages"; settle 3          # no swipe here: beside the side menu it closes it
menu; both "classic pages unticked: our menu is back" "detect_menu_close" "row_lab_insights"

# ---- 4. The new photo wall ticked
row "detect_choice_wall"; settle 4
shot new_wall; both "new wall: it opens in place of the classic gallery" "detect_wall_count" "text_lab_stat_count"
dump new_wall
menu; shot new_wall_menu; dump new_wall_menu; up; shot new_wall_menu_look; shut
hold_text "text_gallery_title"; settle 2; shot new_wall_selecting; dump new_wall_selecting; shut; detect 6
menu; row "Pinboard"; settle 2; shut; settle 1; shot new_wall_pinboard
menu; row "=Cards"; settle 1; shut
adb shell am force-stop "$PKG"; settle 1; launch_app; settle 8; detect 8
both "new wall: still chosen after the app was closed" "detect_wall_count" "text_lab_stat_count"
menu; row "detect_choice_wall"; settle 4
shot old_gallery_again; both "new wall unticked: the classic gallery is back" "text_lab_stat_count" "detect_wall_count"
