# P095 template gallery: lobby -> Start one -> "Start from a template" -> the gallery -> a template -> Make my project
# -> Studio opens on a NEW project. Done twice (Slideshow, then Vertical short) to show each makes its own project with
# its own copied stand-ins. RESULT lines say what was seen. (Sourced by run.sh; needs lib.sh + lib_app.sh.)
. "$HERE_LIB/lib_app.sh"

top() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity" | tr -d '\r'; }
in_studio() {
    local i
    for i in $(seq 1 40); do
        top | grep -q "FaditorEditorActivity" && return 0
        sleep 1
    done
    return 1
}
projects() { adb shell run-as "$PKG" ls files/faditor/projects 2>/dev/null | tr -d '\r' | grep -v '^$'; }
newest() { adb shell run-as "$PKG" ls -t files/faditor/projects 2>/dev/null | tr -d '\r' | head -1; }
SIZE=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1); W=${SIZE%x*}; H=${SIZE#*x}
# make <card title> <tag>: from the lobby, open the gallery, open the card, make the project, wait for Studio
make() {
    local title=$1 tag=$2
    tap_text "Start one" >/dev/null 2>&1 || tap_text "=New" >/dev/null 2>&1 || tap_text "New" >/dev/null 2>&1
    settle 4
    wait_for "Start from a template" 15 || { echo "RESULT $tag: no template row on the Start sheet"; return 1; }
    shot "${tag}_start_sheet"
    tap_text "Start from a template" >/dev/null; settle 4
    wait_for "=$title" 20 || { echo "RESULT $tag: card $title not in the gallery"; dump "${tag}_gallery"; return 1; }
    shot "${tag}_gallery"; dump "${tag}_gallery"
    python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -40 > "$OUT/list_${tag}_gallery.txt"
    tap_text "=$title" >/dev/null; settle 4
    shot "${tag}_template_open"; dump "${tag}_template_open"
    python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -60 > "$OUT/list_${tag}_template_open.txt"
    local i
    for i in 1 2 3 4; do
        python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "Make my project" | grep -qv '^0$' && break
        swipe $((W / 2)) $((H * 3 / 4)) $((W / 2)) $((H * 2 / 5)) 400; settle 2; dump
    done
    shot "${tag}_template_bottom"
    tap_text "Make my project" >/dev/null || { echo "RESULT $tag: no Make my project button"; return 1; }
    if in_studio; then
        settle 8
        shot "${tag}_studio"; dump "${tag}_studio"
        python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -80 > "$OUT/list_${tag}_studio.txt"
        echo "RESULT $tag: Studio opened ($(top | grep -o 'FaditorEditorActivity'))"
    else
        echo "RESULT $tag: Studio did not open; top is $(top)"
        shot "${tag}_no_studio"
        adb logcat -d -t 300 > "$OUT/${tag}_logcat.txt" 2>&1 || true
        return 1
    fi
}

through_intro
settle 4
shot lobby
BEFORE=$(projects | wc -l)
echo "projects before: $BEFORE"

make "Slideshow" slideshow
AFTER1=$(projects | wc -l)
NEW1=files/faditor/projects/$(newest)/
echo "RESULT slideshow: projects $BEFORE -> $AFTER1; newest $NEW1"
echo "RESULT slideshow folder: $(adb shell run-as "$PKG" ls "$NEW1" | tr -d '\r' | tr '\n' ' ')"
echo "RESULT slideshow assets: $(adb shell run-as "$PKG" ls "${NEW1}assets" | tr -d '\r' | tr '\n' ' ')"
adb shell run-as "$PKG" cat "${NEW1}project.json" > "$OUT/slideshow_project.json" 2>/dev/null || true
echo "RESULT slideshow json: clips naming template copies = $(grep -o 'template-pic[0-9].jpg' "$OUT/slideshow_project.json" | sort -u | wc -l), canvas $(grep -o '"canvasPreset" *: *"[^"]*"' "$OUT/slideshow_project.json" | head -1), transitions $(grep -o 'CROSS_DISSOLVE' "$OUT/slideshow_project.json" | wc -l)"

# back to the lobby for the second one
adb shell am force-stop "$PKG"; settle 2
launch_app; settle 10
for label in "Continue" "Not now" "Got it"; do tap_text "$label" >/dev/null 2>&1; done
shot lobby_again

make "Vertical short" vertical
AFTER2=$(projects | wc -l)
NEW2=files/faditor/projects/$(newest)/
echo "RESULT vertical: projects $AFTER1 -> $AFTER2; newest $NEW2 (a different folder: $([ "$NEW1" != "$NEW2" ] && echo yes || echo NO))"
echo "RESULT vertical assets: $(adb shell run-as "$PKG" ls "${NEW2}assets" | tr -d '\r' | tr '\n' ' ')"
adb shell run-as "$PKG" cat "${NEW2}project.json" > "$OUT/vertical_project.json" 2>/dev/null || true
echo "RESULT vertical json: canvas $(grep -o '"canvasPreset" *: *"[^"]*"' "$OUT/vertical_project.json" | head -1), texts $(grep -o 'Your title here\|Say what happens' "$OUT/vertical_project.json" | sort -u | tr '\n' ',')"
echo "RESULT slideshow project still has its own copies: $(adb shell run-as "$PKG" ls "${NEW1}assets" | tr -d '\r' | tr '\n' ' ')"
echo "RESULT done"
