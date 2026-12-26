# A pad for any program: what its page needs

How the pad page works, from a playable page with pretend data. It is not in `portal/ui` yet: that waits for the commands and for
the owner's opinion of the page. The format on the wire is the one in `CONTRACT.md` ("Pads"). Names below that are not there yet
are proposals; the engine's names win, and the page will follow them.

## The parts

Every part has `x y w h` (0 to 1) and `label`. The label is saved only when he named the part himself; otherwise the page makes it
from the steps ("Ctrl Z" is Undo). A list of steps is always the engine's own `[{"keys":"ctrl+j"}, ...]`.

| Part | In the playable page | Proposed for the engine |
|---|---|---|
| Button | `t:'btn'`, `s` | `kind:"key"`, `steps`: what a tap does |
| | `hold` | `onHold`: steps for a long press |
| | `dbl` | `onDouble`: steps for a double tap |
| | `rep` | `repeat`: 2 to 20, that many times a second while it is held |
| | `latch: 1` | `stays: true`: its keys stay down until the next tap |
| | `s2`, `l2` | `shifted: {steps, label}`: what it is while Shift is held |
| Slider, dial | `t:'bar'`, `'hbar'`, `'dial'`, `up`, `down` | `kind:"slider"`, `look:"tall"`, `"wide"` or `"dial"`, `up` and `down`: steps, sent once for each 4% of the way |
| Stick, keys | `t:'stick'`, `up down left right` | `kind:"stick"`, `up down left right`: steps |
| Stick, mouse | `mouse: 1` | `kind:"stick"`, `mouse:true` |
| Ring | `t:'ring'`, `items` | `kind:"ring"`, `items`: at most six `{steps, label}`, from the top, clockwise; a place may be empty |
| Shift | `t:'shift'` | `kind:"shift"`, no steps of its own |
| Turning a model | `t:'ball'` | `kind:"turn"`, `button:"right"` or `"middle"` (ZBrush right, Blender middle) |
| Joybot is not sure | `guess: 1` | `guess:true`; the page hides its mark once `tried` is true or the steps are taught anew |

`onHold`, `repeat` and `stays` exclude each other; `repeat` and `stays` also exclude `onDouble`. The page never writes more than
four steps for one thing; the engine's 16 may stay. Sliders for sound need media steps for louder and quieter.

## How they behave

- **Tap** goes out when the finger lands, unless the button also has a long press or a double tap. Then it goes out on letting go:
  the long press after 380 ms, the double tap within 260 ms.
- **Repeat** sends once at once, then after 420 ms at its speed.
- **Shift** is on only while the finger holds it. A short tap keeps it for the next button only, for 4 seconds at most. There is no
  layer to get lost in. A button without a second meaning keeps its first one.
- **Ring:** it opens under the thumb, sliding to a place and letting go does it, letting go in the middle does nothing.
- **Mouse stick:** slow up to 62% of the way, fast beyond it.
- **Every key is let go** when the phone goes away, the program in front changes or the link breaks. The page lets go too, but it may
  be the page that is gone.

## Listening for one press

Teaching a button means pressing its keys once on the computer. It is the only part of the pads that listens to the keyboard.

- It starts only by his tap on "Press the keys", never by choosing a button or a place in the ring.
- It ends with the first press (keys held together count as one), after 10 seconds, when the phone cancels, or when the link breaks.
  The page cancels as soon as he touches anything else on it.
- The computer shows that it listens. Nothing before or after that press is taken, and mouse clicks never are.
- Better if the press does not reach the program in front. If that needs something heavy, say so first: the choice is open.
- There is no command for it yet. The page needs: start, cancel, and the answer (`{"keys":"ctrl+j"}`, or that nothing came).

## Following the program in front

- The page changes pads by itself, never while a finger is down. "Stay on this pad" holds one: that is kept on the phone, not in the pad.
- In use there is one sign only, the icon of the program it follows; a small lock on it means "stays".
- No pad for the program in front: the touchpad stays, with one line "Make a pad for ..." that can be sent away for that program.
- Adding shows the programs of `apps` by their icons, the one in front first, without those that have a pad.
- Removing a pad shows Undo for 8 seconds (`pad_restore`).
- A part without steps shows only while the pad is being changed.

## Not drawn yet

A button with `ask` that is not `allowed`: the page should show its steps in words with "Allow" at the first press.
