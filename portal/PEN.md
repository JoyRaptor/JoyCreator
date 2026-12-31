# The pen: what a page about it needs

Everything here is kept on the device that has the pen, in the engine's `pens.json`. Nothing goes to another device.

## The record of a pen

One for each kind of pen and glass. Android names the glass, not the single pen, so two pens used on one phone share a
record (say so on the page: "pens on this phone").

| Field | Values | Meaning |
|---|---|---|
| `id`, `name` | text | `vendor:product:name`, and Android's name for it. The name is a machine's word (`sec_e-pen`); show a friendlier one |
| `seen` | `{tilt, pressure, hover, eraser: yes/no, buttons: [names]}` | what it was seen to do. Only show settings for what is there |
| `side`, `second`, `third`, `fourth` | `none`, `right`, `middle`, `erase`, `keys:ctrl+z` | what each button does. At first right, middle, none, none. Keys (1 to 4, joined with +) are held as long as the button is |
| `tip`, `eraser` | `draw`, `erase` | what each end does. `eraser: "draw"` is "treat this end as the tip" |
| `swap` | yes/no | left and right change places: the tip is a right click, the button gives the left one |
| `invert` | `[names]` | buttons this pen says the wrong way round (down when up). Learning finds it |
| `early` | yes/no | a button already held when the pen comes near counts too. Off at first, see below |
| `from`, `full`, `bend` | 0 to 0.9, 0.05 to 1, 0.2 to 5 | pressure under `from` is nothing, from `full` on it is all; `bend` above 1 is softer at first, below 1 harder. 0, 1, 1: as the pen says it |

## Commands and events

| Command | Does |
|---|---|
| `pens` | `{pens: [record], learning}`, the last used first |
| `pen_set {id, any fields but id, name, seen}` | changes them, all or none; answers as `pens` |
| `pen_forget {id}` | back to a fresh record when it is next seen |
| `pen_learn {}`, `pen_learn {stop: true}` | "Press the button you mean." The pen draws nothing until it is heard, or for a minute |
| `pen_feel {pen, flags}` | from the shell: a pen on a page here, sent nowhere |
| `app_pen_feel {on}` | to the phone's shell: feed the engine while the page is learning. Turn it off after |
| `app_pen` | opens the plain page with raw numbers and the glass test (`PortalPenActivity`) |

Events: `pens {pens, learning}` when a pen is new or shows something new; `pen_heard {id, what, invert}`, `what` being a
button's name or `eraser`. Then the page asks what it should do and sends `pen_set`; when `invert` is true the name is
added to `invert`.

## Rules the engine keeps

- A button counts when it was seen up and then went down while the pen was near. One that is already down when the pen
  comes near, or goes down in the same moment as it touches, is left out until it was up. So a pen that always claims its
  button draws. The price: a button held before the pen comes near does nothing until pressed again; `early` changes that.
- Where a pen has never been seen above the glass, its button cannot be pressed near it. Then it counts once that pen
  has also touched without it.
- `middle`, for as long as it is held, makes the pen a mouse with its middle button down: Windows' pen has no middle
  button. If it is let go while touching, the pen draws again after the next lift.
- Keys and the middle button need the right to control that computer. Drawing needs only the pen's.

## From the shell

`pen {to, screen, pen: {id, name, tilt, pressure, hover?}, pts}`: flags are those of `crates/engine/README.md` and 64 and
128 for a third and fourth button, as the pen says them. Without `pen` the record is a fresh one and is not kept.

## The page `app_pen`

Shows what Android says before Portal touches it. Scribbling fills patches of the glass; in each the shiver of the lean
is measured, and whether the pen was lost while pressing. Bad in some patches and even elsewhere: the glass. Bad
everywhere: the pen or its reader.
