# Studio edge hunt: every bottom-bar button opened and closed twice, at the Note 9's size, then large text on a small screen.
. "$HERE_LIB/lib_edge_studio.sh"
through_intro; settle 2
media
proj TEST-drawers '{"clips":[c("wide",4000,0),c("tall",3000,1)],"textOverlays":[t(1,"HELLO",0.3)]}'
bar() { dump >/dev/null; python3 - /tmp/ui.xml "$HERE_LIB" "$1" <<'PY'
import sys
sys.path.insert(0, sys.argv[2]); import uia
H = int(sys.argv[3])
for n in uia.nodes(sys.argv[1]):
    if n["b"][1] > H * 0.9 and n["text"]: print(n["text"])
PY
}
sweep() {   # <tag> <width> <height> <what is selected: none|clip|text>
    local tag=$1 W=$2 H=$3 label seen="" page
    open_studio TEST-drawers; see ${tag}_editor; calm "$tag editor"
    for page in 1 2 3 4; do
        for label in $(bar $H | tr ' ' '~'); do
            label=${label//\~/ }
            case "|$seen|" in *"|$label|"*) continue;; esac
            seen="$seen|$label"
            local safe; safe=$(echo "$label" | tr -c 'A-Za-z0-9\n' _)
            case "$label" in Delete) continue;; esac
            tap_text "=$label" >/dev/null 2>&1; settle 3; see ${tag}_${safe}
            key 4; settle 2; in_studio || { say "FAULT $tag $label: one Back left the editor (front: $(front))"; open_studio TEST-drawers; continue; }
            tap_text "=$label" >/dev/null 2>&1; settle 3; see ${tag}_${safe}_again
            key 4; settle 2; in_studio || open_studio TEST-drawers
            calm "$tag $label"
        done
        swipe $((W * 85 / 100)) $((H * 955 / 1000)) $((W * 15 / 100)) $((H * 955 / 1000)) 300; settle 2
    done
    echo "$tag bar buttons: $seen"
}
sweep note9 1080 2220
adb shell settings put system font_scale 1.5; adb shell wm size 720x1440; adb shell wm density 320; settle 4
sweep small 720 1440
open_studio TEST-drawers; export_now small 40; calm "export on the small screen"
adb shell settings put system font_scale 1.0; adb shell wm size 1080x2220; adb shell wm density 315
