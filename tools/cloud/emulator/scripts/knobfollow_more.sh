# W1-P007b: an effect knob follows an object from EVERY effects drawer. The title/picture and adjustment-layer drawers
# had the "follows" chip; the main clip's, a picture-in-picture's, a title's own Effects tab and a sprite's did not.
# Project knob_follow_more: a picture clip and two sprites (Star, centre; Moon, top left), the clip and the Star each
# carrying a Brightness card. Checks: the clip's Effects (the toolbar's Adjust tool, nothing selected) shows the
# "An object…" chip and it offers both sprites (VERDICT clip); the Star's Effects (selected, toolbar Motion Blur opens
# its drawer on Effects) offers the Moon and not itself (VERDICT sprite). A title HELLO and an image picture-in-picture, each with a Brightness card, are selected by id through the debug probe (JoybotWriteProbe select) and opened by Motion Blur (VERDICT title, VERDICT pip). Each profile as it starts (phone upright, tablet wide).
. "$HERE_LIB/lib_app.sh"
has() { dump >/dev/null; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" | grep -qv '^0$'; }
vt() { adb shell dumpsys activity top > /tmp/top.txt 2>/dev/null; [ -n "${1:-}" ] && cp /tmp/top.txt "$OUT/top_$1.txt"; true; }
vbox() { python3 "$HERE_LIB/viewtree.py" /tmp/top.txt box "$1"; }
drawer_up() { vt; [ -n "$(vbox ObjectDrawer)" ]; }
idxy() { vt; vbox "$1" | awk '{print int(($1+$3)/2), int(($2+$4)/2)}'; }

A="$HERE_LIB/assets/knob_follow_more"
P=files/faditor/projects/emu-knob-follow-more
adb shell am force-stop "$PKG"; settle 2
adb push "$A/project.json" /data/local/tmp/kfm_project.json >/dev/null
adb push "$A/sheet.png" /data/local/tmp/kfm_sheet.png >/dev/null
adb shell "run-as $PKG mkdir -p $P && run-as $PKG cp /data/local/tmp/kfm_project.json $P/project.json && run-as $PKG cp /data/local/tmp/kfm_sheet.png $P/sheet.png"
probe() { adb shell am broadcast -n "$PKG/com.fadcam.ui.faditor.ai.joybot.JoybotWriteProbe" "$@" >/dev/null; settle 3; }
# pick <id>: select a timeline item by id through the debug probe, then press Motion Blur as a finger would (taps on the
# preview picked the wrong object in 48852427089); the probe's answers are printed
pick() {
    adb logcat -c
    probe --es do select --es id "$1"
    probe --es do press --es label "'Motion Blur'"
    adb logcat -d -s JoybotProbe:I | grep -E "PROBE (select|press)" | sed 's/.*PROBE /INFO probe /'
    settle 4
}
probe --es do watch
launch_app; settle 8
through_intro; settle 4
tap_text "Got it" >/dev/null 2>&1; settle 2
opened=0
for i in 1 2 3; do
    tap_text "Knob follow more" >/dev/null 2>&1 && { opened=1; break; }
    settle 4
done
[ "$opened" = 1 ] || { shot lobby; echo "VERDICT FAIL setup: the project is not in the lobby"; exit 1; }
settle 12
for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done
shot editor

# tool <label>: tap a toolbar tool by its label from a fresh screen list, swiping the tool row along (far and slow,
# then waiting for the glide to stop) when it is off screen. Run 48844028085: a tap from an earlier read landed on a
# neighbour while the row still glided.
tool() {
    local name="$1" row=$(idxy faditor_tools_scroll) k r
    # back to the row's start first (run 48845205745: Motion Blur sits left of Adjust, and only forward swipes ran)
    r=($row)
    [ -n "$row" ] && { for k in 1 2 3 4 5 6; do adb shell input swipe $(( ${r[0]} * 3 / 10 )) ${r[1]} $(( ${r[0]} * 17 / 10 )) ${r[1]} 150; done; settle 4; }
    for k in $(seq 1 14); do
        udump "tool_${name// /_}_$k"
        if [ "$(python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "=$name")" != 0 ]; then
            python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "=$name" 0 | while read -r x y; do adb shell input tap "$x" "$y"; echo "tap tool '$name' at $x,$y"; done
            return 0
        fi
        [ -n "$row" ] && { adb shell input swipe $(( ${r[0]} * 17 / 10 )) ${r[1]} $(( ${r[0]} * 3 / 10 )) ${r[1]} 800; settle 4; }
    done
    return 1
}
# udump <label>: the screen list, retried until it is not empty; kept as ui_<label>.xml
udump() {
    local i
    for i in 1 2 3 4; do
        dump "$1"
        [ -s /tmp/ui.xml ] && grep -q '<node' /tmp/ui.xml && return 0
        echo "INFO empty screen list ($1, try $i)"; settle 2
    done
    return 1
}
# chip <name>: find the follows chip inside the open drawer, scrolling the drawer's body down, then tap it; the
# pop-up's words go to /tmp/menu.txt
chip() {
    local i n="$1"
    for i in 1 2 3 4; do
        udump "${n}_look$i"
        if [ "$(python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "An object")" != 0 ]; then
            python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "An object" 0 | while read -r x y; do adb shell input tap "$x" "$y"; done
            settle 3; udump "${n}_menu"; shot "${n}_menu"
            python3 "$HERE_LIB/uia.py" list /tmp/ui.xml > /tmp/menu.txt
            # close the pop-up list (48856968980: the Star's list was still open when the title step began)
            key KEYCODE_BACK; settle 2
            return 0
        fi
        local d=$(vt; vbox ObjectDrawer)
        [ -n "$d" ] || return 1
        set -- $d
        adb shell input swipe $(( ($1 + $3) / 2 )) $(( $4 - 60 )) $(( ($1 + $3) / 2 )) $(( $2 + ($4 - $2) / 3 )) 600; settle 2
    done
    return 1
}
words() { grep -c -- "$1" /tmp/menu.txt; }

# 1. the main clip: Adjust with nothing selected opens its Effects
if tool Adjust; then settle 5; else echo "INFO no Adjust tool"; fi
shot clip_drawer
if ! drawer_up; then echo "VERDICT FAIL clip setup: the Adjust tool opened no drawer"
elif chip clip; then
    s=$(words Stars); m=$(words Moons)
    echo "INFO clip menu: Stars $s, Moons $m"
    if [ "$s" -ge 1 ] && [ "$m" -ge 1 ]; then echo "VERDICT PASS clip: the main clip's Brightness knob can follow either sprite"
    else echo "VERDICT FAIL clip: the chip's list lacks a sprite (Stars $s, Moons $m)"; fi
else shot clip_nochip; echo "VERDICT FAIL clip: no follows chip in the main clip's Effects"; fi
key KEYCODE_BACK; settle 2
drawer_up && { tool Adjust; settle 3; }
drawer_up && { key KEYCODE_BACK; settle 2; }

# 2. the Star: select it (tap the picture's centre), then the Motion Blur tool opens its drawer on Effects
c=$(idxy player_container)
[ -n "$c" ] && { set -- $c; adb shell "input tap $1 $2"; settle 2; }
tool "Motion Blur"; settle 5
udump star_tabs; python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "=Effects" 0 | while read -r x y; do adb shell input tap "$x" "$y"; done; settle 3
shot star_drawer
if ! drawer_up; then echo "VERDICT FAIL sprite setup: no drawer for the Star"
elif chip star; then
    s=$(words Stars); m=$(words Moons)
    echo "INFO star menu: Stars $s, Moons $m"
    if [ "$m" -ge 1 ] && [ "$s" = 0 ]; then echo "VERDICT PASS sprite: the Star's knob can follow the Moon, not itself"
    else echo "VERDICT FAIL sprite: the list is wrong (Stars $s, Moons $m)"; fi
else shot star_nochip; echo "VERDICT FAIL sprite: no follows chip in the Star's Effects"; fi
shut

# at <fx> <fy>: the screen point of a spot on the square picture (fractions), fitted inside the preview's box
at() {
    vt
    vbox player_container | awk -v fx="$1" -v fy="$2" '{w=$3-$1; h=$4-$2; s=(w<h)?w:h; x0=$1+(w-s)/2; y0=$2+(h-s)/2; print int(x0+fx*s), int(y0+fy*s)}'
}
# header: the open drawer's name (the item the drawer belongs to) and its tab names, from the first look
header() { python3 "$HERE_LIB/uia.py" list "$OUT/ui_fxtab_$1.xml" 2>/dev/null | grep -E "Tap to name this item|^ \| (Mask|Blend mode|Chroma key|Text|Style) \|" | cut -c1-60 | tr '\n' ';'; }

# shut: close any open drawer by its ✕ (run 48850488035: Back left the title's drawer up, so the PiP step read it)
shut() {
    local k
    for k in 1 2 3; do
        drawer_up || return 0
        udump shut; python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "=Close" 0 | while read -r x y; do adb shell input tap "$x" "$y"; done
        settle 2
    done
}
# fxtab: choose the open drawer's Effects tab (48850488035: a tap on the title opened its drawer on Text)
# fxtab <name>: wait until the open drawer is <name>'s (its name field), then choose its Effects tab
# (48856968980: Effects was tapped on the title's drawer just before the PiP's replaced it)
fxtab() {
    local k
    for k in 1 2 3 4 5 6; do
        udump "fxtab_${1// /_}"
        python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -q "^$1 | Tap to name this item" && break
        settle 2
    done
    python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "=Effects" 0 | while read -r x y; do adb shell input tap "$x" "$y"; done; settle 3
}

# onfx <label> <name> <expect...>: on the Effects screen fxtab chose for drawer <name>, read at once (the old build's
# title drawer later fell back to its Text tab, 48860535496): the Brightness card must show; VERDICT PASS when its
# follows chip is there too, FAIL when not. Then the chip's list is opened (two tries) and checked against <expect>.
onfx() {
    local label="$1" name="$2" f="$OUT/ui_fxtab_${2// /_}.xml" k x y
    shift 2
    udump "onfx_$label"; f=/tmp/ui.xml; cp /tmp/ui.xml "$OUT/ui_onfx_$label.xml"
    if ! python3 "$HERE_LIB/uia.py" list "$f" | grep -q "^$name | Tap to name this item"; then
        echo "VERDICT FAIL $label setup: the open drawer is not $name's"; return
    fi
    if [ "$(python3 "$HERE_LIB/uia.py" count "$f" "=Brightness / Exposure")" = 0 ]; then
        echo "VERDICT FAIL $label setup: $name's Effects with its Brightness card did not show"; return
    fi
    if [ "$(python3 "$HERE_LIB/uia.py" count "$f" "An object")" = 0 ]; then
        shot "${label}_nochip"; echo "VERDICT FAIL $label: $name's Effects has its Brightness card but no follows chip"; return
    fi
    echo "VERDICT PASS $label: $name's Effects offers a follows chip on its Brightness knobs"
    read -r x y <<<"$(python3 "$HERE_LIB/uia.py" tap "$f" "An object" 0)"
    for k in 1 2; do
        adb shell input tap "$x" "$y"; settle 4
        udump "${label}_menu$k"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml > /tmp/menu.txt
        grep -q "Tap to name this item" /tmp/menu.txt || break
    done
    shot "${label}_menu"
    if grep -q "Tap to name this item" /tmp/menu.txt; then echo "INFO $label: the chip's list did not open on screen"
    else
        echo "INFO $label menu: Stars $(words Stars), Moons $(words Moons), HELLO $(words HELLO)"
        local want ok=1
        for want in "$@"; do
            case "$want" in
                !*) [ "$(words "${want#!}")" = 0 ] || ok=0;;
                *) [ "$(words "$want")" -ge 1 ] || ok=0;;
            esac
        done
        [ "$ok" = 1 ] && echo "VERDICT PASS $label list: offers $*" || echo "VERDICT FAIL $label list: wanted $*"
        key KEYCODE_BACK; settle 2
    fi
}

# 3. the title HELLO: select it (probe), then Motion Blur opens its drawer; fxtab chooses Effects
pick emu-title
fxtab HELLO
shot title_drawer
onfx title HELLO Stars Moons '!HELLO'
shut

# 4. the picture-in-picture: the same
pick emu-pip-0000-4000-8000-000000000002
fxtab "Video overlay"
shot pip_drawer
onfx pip "Video overlay" Stars Moons HELLO
shut
echo "script done"
