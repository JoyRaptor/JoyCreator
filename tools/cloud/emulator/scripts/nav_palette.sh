# DR2-e (12-09): the lobby's search palette (swipe down, or the magnifier) and hold-to-fan floor words.
# Shots: the palette opened by a swipe, a typed query, the magnifier's palette with a slip in the query, a held floor
# word's fan (middle word Bits, edge word Setup), and a hold-and-slide that picks the fan's middle child (Torch).
. "$HERE_LIB/lib_app.sh"
say() {
    dump "$1"
    echo "== $1"
    python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -40
}
# centre <needle>: "x y" of the first match, or nothing
centre() { dump; python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "$1" 0 | head -1; }
# hold_shot <x> <y> <ms> <name>: hold there and take a shot while the finger is still down
hold_shot() {
    adb shell input swipe "$1" "$2" "$1" "$2" "$3" &
    local p=$!
    sleep 1.8
    shot "$4"
    wait "$p"
}

through_intro
settle 5
shot lobby
say lobby

# 1. A downward swipe on the lobby (over the hero) opens the palette.
swipe 540 620 540 1450 350
settle 3
shot palette_from_swipe
say palette_from_swipe

# 2. Type: it matches as you type.
adb shell input text "torch"
settle 2
shot palette_typed_torch
say palette_typed_torch
key 4; settle 1      # the keyboard
key 4; settle 2      # the palette
shot palette_closed

# 3. The magnifier opens the same palette; a slip in the query still finds the room.
tap_text "Search everything" || echo "no magnifier found"
settle 3
adb shell input text "joy%sbrsh"
settle 2
shot palette_button_slip
say palette_button_slip
key 4; settle 1
key 4; settle 2

# 4. Hold the middle floor word: its children fan out above the thumb. Let go on the word: nothing opens.
XY=$(centre "=Bits")
[ -z "$XY" ] && XY=$(centre "Bits.")
if [ -n "$XY" ]; then
    set -- $XY
    BX=$1; BY=$2
    echo "Bits at $BX,$BY"
    hold_shot "$BX" "$BY" 3500 fan_bits_open
    settle 2
    shot fan_bits_let_go_on_word
    say fan_bits_let_go_on_word

    # 5. Hold, then slide straight up to the middle child (Torch, 140 dp up) and let go there: Torch opens.
    UP=$((BY - 276))
    adb shell input swipe "$BX" "$BY" "$BX" "$UP" 6000 &
    P=$!
    sleep 4.5
    shot fan_bits_sliding_to_torch
    wait "$P"
    settle 3
    shot fan_bits_picked_torch
    say fan_bits_picked_torch
    key 4; settle 2
else
    echo "no Bits floor word found"
fi

# 6. Hold the edge word (Setup): four children lean in from the right edge.
XY=$(centre "=Setup")
[ -z "$XY" ] && XY=$(centre "Setup.")
if [ -n "$XY" ]; then
    set -- $XY
    hold_shot "$1" "$2" 3500 fan_setup_open
    settle 2
    shot fan_setup_let_go
else
    echo "no Setup floor word found"
fi

# 7. A plain tap on a floor word still goes where it always went (Bits: Settings on its tools).
tap_text "=Bits" || tap_text "Bits."
settle 3
shot tap_bits_unchanged
say tap_bits_unchanged

adb logcat -d | grep -E "FATAL|AndroidRuntime|NavRouter" | tail -30
echo "script done"
