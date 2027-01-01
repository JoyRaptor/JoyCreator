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
| Ring | `t:'ring'`, `items` | `kind:"ring"`, `items`: at most six `{steps, label}`, from the top, clockwise; a place may be empty. A quick tap on a picture is that tool; held, the wheel opens and the finger slides to it |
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
- It ends with the first press (keys held together count as one), after 15 seconds, when the phone cancels, or when the link breaks.
  The page cancels as soon as he touches anything else on it.
- The computer shows that it listens. Nothing before or after that press is taken, and mouse clicks never are.
- Only Portal's own window listens: it comes forward with "Press the keys for ..." and a Cancel, and afterwards the program that was in
  front comes back to the front. Chords Windows keeps for itself come from a list.
- Mostly it is not needed: the page has a whole keyboard of its own, and one tap on it is enough.
- There is no command for it yet. The page needs: start, cancel, and the answer (`{"keys":"ctrl+j"}`, or that nothing came).

## Controls: the home and the pad that runs

`portal/ui/controls.js` draws them, in the drawer above the page's own touchpad or over the whole screen. There is no touchpad page any
more: the touchpad below is always the real one, and a touchpad in a pad is a part like any other, with the same speed.

- **The home** is a honeycomb: Add (dotted), AutoX, then his pads, each with its program's icon and a gradient of its own. Two rows in the
  drawer, going on to the right; more only when he pulls the drawer much taller. On the whole screen the full names stand below.
- **A tap** runs a pad and it stays until he leaves it, whatever comes in front on the computer. **AutoX** runs the first pad in his order
  that fits the program in front and changes with it, never while a finger is down anywhere on the page.
- **Hold:** Rename, Customize, Delete (with Undo). **Hold and move:** the pad takes the nearest place and the others make room.
- **One level up, exactly one:** a question or the three things of a held pad, then the pad that runs, then the whole screen, then the
  room. The phone's Back does that, and so does the name of a pad.
- The sign with two arrows, lower right, makes it the whole screen and small again; so does pulling the grip further than the drawer goes.
- The order, the gradients and the drawer's height for a pad are kept on the phone (`portalPadOrder`, `portalPadHues`, `portalPadTall`).
- A part without steps shows only while the pad is being changed.

**The program on the computer.** The page hears the open windows the way the key bar does (`bar_watch` with `by: "pads"`, KEYBAR.md), only
while Controls is on the screen. An older computer does not tell them: then its list of open programs says what is open, and nothing can be
brought forward or opened from here.

- The icon beside the name is lit when the program is in front and dim when it is behind; a tap on it brings it forward, the window he used
  last. Of a website only a window's title tells, so where none is known the icon claims nothing.
- A tap on a pad whose program can do nothing behind another brings it forward at once. Players (`PLAYERS` in `padbook.js`) and pads with
  only the keyboard's sound keys stay behind; a second quick tap brings them forward.
- Not open: the pad says so and offers Open, also for a program never seen open. Not installed: it says that instead.
- AutoX brings nothing forward.
- "Opens by itself with", while a pad is changed, is its list of programs: at most eight, and the first is the one Open starts.

**What a player's keys look like.** Each kind has its own shape on every player (`OWN_SHAPES` in `padparts.js`): play is a round lens,
back and next its two wings, stop has eight sides, the whole screen four corners, what is said a speech bubble, a shelf of films or songs a
ticket, finding a lit field. Round the joystick of a theater, from the upper left: about it, options, and under the thumb back and home.
- *Jellyfin:* its own program on the computer, keys from its `resources/inputmaps/keyboard.json`. Not tried there yet. In a browser it knows
  only arrows, Enter, back and the media keys, so the pad is not offered there.

**Films** (Kodi's pad, `padfilm.js`; in the engine `films.rs` and `kodi.rs`, contract 1.25, CONTRACT.md "Films"). The page asks only while the pad is seen. An error to the first
`film` means an older computer: the pad is then a plain remote. Kodi answers programs on its own computer by JSON-RPC without any setting.
- `film {to, watch:true|false}` gives the event `film {to, title, sub, at, length, playing, wide, logo}` at once and whenever one of them changes
  (`at` and `length` in ms, `at` also after a jump); nothing running: `film {to}` alone. `wide` is the fan art, `logo` the title art with a
  clear ground (may be empty). Pictures are names in the phone's `/preview/`, as from `files_preview`; `wide` about 1080 wide.
- What the events carry comes again when a picture has arrived: an empty `wide`, `logo` or `art` may be filled a moment later.
- A `seek` or `play` that failed there: the event `film_failed {to, do, error}`. The calls themselves only say that it was sent.
- An id is `m` or `s` and a number. A film goes on where it was left; a show plays its first episode not seen.
- A picture comes out of Kodi's own cache of pictures (`Textures.GetTextures`, then its `Thumbnails` folder, only read): its
  `PrepareDownload` answers through its web server alone. Before
  Kodi made a copy, a picture beside the film on a drive here is read itself; one on the web comes once Kodi has it. The
  folders looked in: `%APPDATA%\Kodi` and that of the store's Kodi, each with its profiles; and
  `portable_data` beside an open one.
- `film {to, do:"seek", at}` (`Player.Seek`), `film {to, do:"play", id}` (`Player.Open`).
- `film_find {to, words}` gives the event `film_find {to, words, items:[{id, name, sub, art}], error?}`: films and shows with the words in
  their name, at most 60, `words` as they were asked; without words what was added last. `art` is the poster, about 360 wide.
- Words, titles and pictures are never logged.
- Tried against a real Kodi 21.3, all over TCP 127.0.0.1:9090, which it opens by itself (`services.esenabled` is on from the start). What was
  learned: `Player.Seek` answers the time asked for, the film stands at the picture before it, so read `Player.GetProperties` again about half
  a second later. Kodi keeps its own copy of every picture it has shown: `Textures.GetTextures {filter url is}` gives `cachedurl`, a file below
  `userdata/Thumbnails` (`portable_data` beside the program if there is one, else `%APPDATA%\Kodi`); before that `image://` + the
  escaped path or address. `image://Default…` and `image://video@…` are no art. Without a film `Player.GetActivePlayers` is empty. `movieid`
  and `episodeid` can be opened by `Player.Open`. Words: `VideoLibrary.GetMovies` with `{field:title, operator:contains}`.
- Right and left during a film are jumps that grow with each quick repeat (10 s, 30 s, 1 min … half an hour), so a lean of the joystick is one
  jump while a film runs (`hands.calm`).
- All keys of the pad do there what they say, in the library and during a film. Back and next do nothing when one film without chapters runs.

**ZBrush's brushes** (contract 1.25, CONTRACT.md "Brushes"). `brushes {to}` gives the event `brushes {to, all:[{id, name}], now:null, error?}`
and then `brush_now {to, now, error?}`. `brush_pics {to, ids}` (at most 40) gives `brush_pic {to, id, png}` for each, `png` null without one;
the phone's engine keeps them in `brush-pictures/`, so they cross once. `brush_pick {to, id}` gives `brush_now`. In the computer
(`win-host/src/zbrush.rs`) ZBrush is spoken to by a small script handed to the running program, which takes one to two seconds each: one to
take a brush, one to ask which is in use. A script's file is never removed: ZBrush may open it late and would show an error. Nothing is
handed to a ZBrush that is starting, busy or showing a question, and nothing here starts one.

On the pad (`portal/ui/padbrush.js`): on the whole screen a row of five pictures and "All", small and sideways the Draw key shows the brush he
has and holding it brings the same six. Tapping a brush is drawing. Lit: he has it and draws; a thin outline: he has it, and Move, Scale or
Rotate is on. Without a list from the computer the pad keeps its Draw and Brushes keys (parts marked `brush:'old'` and `brush:'new'` in
`padbook.js`). In the editor the row is "Last five" (one taken from All comes first, one tapped in the row stays) or "My five" (`job:'My five'`:
nothing moves, holding one puts another in its place). The five are kept on the phone, for each computer. The PC's own page does not load this
file yet and shows the old keys.

## In the real app (2026-12-26)

`portal/ui/padbook.js` holds the ready pads and turns a pad of the page into the engine's form and back; `padroom.js` is the screen and the
one editor, drawn with the theme editor's own parts.

- A ready pad is written nowhere until he presses something on it. Its keys were not checked in the programs: each part stays marked until it
  ran once. More than three such parts are said in one sentence, not with a mark on each.
- What must be allowed is asked at the first press, with the engine's own words for the steps.
- Every leaving sends `letgo`: another program, another pad, the editor, another screen, the app going away.
- In the drawer and held sideways a pad opens like a book: what is above lies under the left thumb, what is below under the right one (`sideways` in `padbook.js`,
  cut where no part lies across). Nothing of that is saved.
- A stick holds its keys with `input` as long as it leans; one that must be allowed first runs through the engine.
- A slider or dial says no value, because the program's own is not known. It goes back to its middle when let go.
- A color or style on a slider: `look` is `{color, style, shape}` with `tall`, `wide` or `dial` as the shape.
- More times, the next tap and "If" stand under "More" of a button, each shown only once it is used. The page counts: a second tap, another
  pad or leaving ends a run. Conditions are the open tab and the program in front; `switch` is what a switch already does, `mode` waits
  for an add-on. A list in `shifted` is carried through unchanged.

The keys can also be pressed on the computer (`key_listen`): the phone says it is waiting, the PC window shows what it hears. While the 3D
handle scrubs, `iflost` is on: a computer that loses the phone in the middle gives the change up with Escape.

## The parts as pieces (2026-12-31)

`padparts.js` draws every part and says where it stands. It writes nothing on a pad.

- **Pieces:** `loop` (a hollow ring), `half` (a hollow half circle: `side` l, r, t, b, or `o` for all round), `ball`, `giz`, `btn`, `scr` (a
  scrub key), `mod` (a hold key), `bar`, `hbar`, `vol`, `word`, `ribbon`, `tips`, `pile`, `cross` and the older ones. Each has its own place,
  size, style, color and job. To the engine each is one of the older kinds with its name in `form` (CONTRACT.md, "Format 3").
- **Where they stand.** `nest()` lays out ready pads that nobody has changed, and nothing else: what has one middle stands inside one another.
  When he opens a pad to change it, `bake()` writes each part's place and size down for both layouts, at the size he uses the pad in; it is
  saved with his first change. From then on, and for every pad he had before, `stand()` draws each part where its own place says: no jumping
  into a ring, no regrouping at loading, saving or in the other size. `fit` and `fitw` (upright and wide) keep only how a part is drawn: `i`
  inside a round thing, `k` a ball between corner keys, `s` a short arc, `c<corner>,<x>,<y>,<radius>` the circle a corner key is cut to.
- **Which one gets the finger:** the one drawn on top. Hollow parts lie lowest, all others in the order of the list. A hollow part is touched
  on its band only, so its middle is free; of a corner key only what is drawn counts, not the piece cut away.
- **Corner keys** keep their shape in `look.corner`: `hug`, `quarter`, `wedge`, `chop`, `drop`, `bracket`; without one, the pad's, then the theme's.
- **Two layouts:** `x y w h` is the upright one, `wide` the other, for the drawer and the phone on its side. A page has the wide layout when
  each of its parts has a place there; else it is opened like a book, as before. The editor shows the upright one only, so what he moves there
  does not move in the drawer. A part he adds gets the first free place in the wide layout.
- **Old pads:** a pad with the old 3D handle is shown with its outer ring and its two corner keys as parts of their own (`apart()`). They are
  added at the end, so every number a part had stays. The saved form is left alone until the first press or change stores the new one.

- **How a part is made,** kept on the part (`own`) and passed on unharmed; a value that makes no sense looks like none (`made()`). Without them a
  part is drawn exactly as before (`barO`, `ringO` in `kit.js` hand over to `bar` and `ring`).
  - `n` notches (0 smooth, 2 to 100; a ring 4 to 120), `tk` thickness (.15 to 3; a ring 3.5), `tp` taper (-1 to 1), `len` and `turn` (half circles, in
    radians). A bar or half circle with notches stands on one of them. A ring shows its notches only in the style of ticks.
  - `sn` clicks (1 to 90 degrees) of a ring, a dial or a ball in use: only whole ones count, each is felt, and what is left over waits.
  - `kind` of a ball: `globe`, `xyz`, `cube`, `gyro`, `stars`, `dots` (`BALLS` in `kit.js`); of the handle: `still` or `turn`, which is the xyz ball. They
    all turn with one view and drag the mouse there alike; the rings of the gyro and the sides of the cube are looks, with no job of their own.
- **The letters of an xyz ball:** pulled, a letter moves along that direction, and the ball stays still. Its job is his own keys (`items` of the part: X
  out, X in, Y out, Y in, Z out, Z in; one step for each 14 px) or, where the program has a plug that moves along it, that (as the arrow of the 3D
  handle, with the same question first). The letters lie as that program names its directions. One without a job is dim: tapped it offers to
  set one, dragged the ball turns. Pictures: only what turns is drawn again, at most once a frame (`spin()`).

- **A pad saved without places written down:** one made from a ready pad (`unlaid()`: its round things stand exactly where the ready pad has
  them) is laid out as the ready one, whatever was changed on its keys. A ball is touched inside the circle that is drawn, never on its box.
- **In the small layout** a key clearly taller than wide is rounded, whatever its shape. A word that does not fit gets a little smaller, then its
  short form (`BRIEF` in `padbook.js`), then narrower letters. The 3D handle is larger there, with thicker grips.
- **A slider claims only what the computer said.** Known are the computer's volume (sliders whose steps are `media louder`) and the time, when the
  window in front carries the title that is heard (`playsHere()`). All others are an outline with a mark in the middle until a finger moves them.

**What they do.**

- **Hold keys** go down when the finger lands and up when it leaves; a finger between two holds both. They do not stay down after a tap.
  Every way out (`letgo`: closing, background, another pad, the editor) lets them go, and the engine does it itself when the link is silent.
  What is written under them follows the page and the tool: `own` of the pad has `<page>.Shift`, `Transform.Shift`, `both.CtrlShift`.
- **Scrub keys** keep their job each for itself: `job` is its name, and the button, keys or steps it stands for are on the part. Tapped while a pad is
  changed they offer Turn view, Turn model, Move, Scale, Zoom, Size, Time and Any shortcut; the last, and any job Portal has no keys for in that
  program, asks for the keys to the right and to the left. ZBrush's Rotate turns the view.
- **Families** (`more`): held for a quarter of a second a key shows its relatives, the finger slides onto one or taps it after.
- **`opens`, `role`:** Transform waits for Done or Cancel; until then Undo and Redo give their places to those (`during`).
- **Players** whose window is behind get media keys there; before any other key the window is brought to the front.
- Sliders show no number of the program's, only how far the finger went. Opacity goes out in tens when the finger rests.
- **`needs`:** the program has no key for it. It is shown dim, and a tap says so and offers to set one.

**Keys nobody has checked in the programs.** None of the ready pads was tried in its program yet. Beyond that:

- *Photoshop, no key by default, so dim:* the five brush tips, layer mask, snap, flip, and the modes Darker Color, Lighter Color, Subtract and Divide. A single
  tool of a family cannot be called either: "Next kind" is Shift and the tool's letter.
- *Photoshop, not found on Adobe's own current list:* Ctrl+L, Ctrl+U, Ctrl+B, Ctrl+I, Ctrl+Shift+U, Ctrl+Shift+L as auto tone, Ctrl+Alt+L, M and U,
  Ctrl+Shift+X, Ctrl+Alt+F, Ctrl+Alt+T, Ctrl+A, Shift and a letter for the next tool, Ctrl+Shift+B, I, U and K in text, the arrows for tracking, leading and
  baseline, F, Tab, Ctrl+Tab, Ctrl+Alt+Shift+S, and R held to turn the view. Ctrl+/ and Ctrl+, are on the list of the web version only. Digits set
  a layer's opacity only while the Move tool or a selection tool is on.
- *ZBrush:* turning with the right button needs right-click navigation switched on. Power (intensity) has no key.
- *Kodi:* keys from its own `system/keymaps/keyboard.xml`. Escape leaves the library at once, Backspace goes up one folder. The joystick
  (`rush`) taps an arrow again and again, faster the further it leans; a tap on it is Enter. Not tried with a real Kodi yet.
- *VLC:* A–B repeat has no key. *Media Center:* Repeat has none.
- *After Effects:* Alt+Shift+P, S and R, and P, S and R alone, are from memory. *Krita:* so are Space, Ctrl+Space and Shift+Space with the mouse.

## Controllers, on the PC

The tab "Controls" of the PC window shows the controllers plugged in and the pads for the phone. It opens the phone's own editor:
`portal/windows/ui/hub.html` loads the files of `portal/ui` as they are, and `hub.js` adds two things only a PC has, a controller whose
presses put its parts on the canvas and a real keyboard to teach with. `hubbridge.js` sends its commands through the window (`app.js`).

- A set is a pad for the program `joyportal.controller` (none is called that, so it follows nothing) and the engine's `controller_map`. The
  phone leaves such pads out of its list. What must be allowed is asked once, for all buttons together, when the set is saved.
- One at a time: the button comes to its place and opens; the next press waits until it is closed. All at once: they fall in anywhere.
- A press never chooses anything, it only adds a part or lights the one that is there. Keys are pressed on the keyboard or picked.
- A trigger is a leaf, a shoulder a pill, the four a squircle. They are names of places: `a` is the lowest one, whatever is printed on it.
- The tab is only there when `controllers` answers and `/pad/art/bot.png` is served.

Served by the window's program (`page.rs`): `/pad/hub.html`, `/pad/hub.js`, `/pad/hubbridge.js`, `/pad/hub.css` from `portal/windows/ui`;
every other `/pad/<name>` from `portal/ui` (`mixer.css home.css padroom.css colour.js icons.js kit.js screens.js screens2.js app.js padbook.js
padplugs.js padhandle.js padparts.js padroom.js` and `art/`).

Wanted from the engine: `apps` without `to` for this very PC, so that a pad can be started here for a program that is open; nothing run for
a controller while Portal's own window is in front, or a button that is being taught also presses its old keys; sticks (`mouse`, or four
directions held while it leans); hold and double tap.

## Joybot on both pages: what the pages wait for

The pages are ready and stay as they were until these exist. None of them is in CONTRACT.md yet; the names are a proposal.

**Phone.** His button (upper right) asks the app `joybot {from:[left, top, width, height]}`, the place of the button in page pixels. The app
opens Joy Creator's own chat (`RoomChat.open`) out of that place and answers `{open:true}`. Refused, or anything else: the list of settings
opens, as today. The chat's own settings button should send the page the event `joybot_settings`, which opens that list. The three new
cards on the phone (a file on its way, the steps of a control, a starting pad) belong in the chat itself, from its own parts.

**PC.** The window has a copy of that chat. It draws what it is told and decides nothing.

| Command or event | What |
|---|---|
| `joybot {}` | `{lines, ideas, busy, model}`; refused: his button opens the settings |
| `joybot_say {text}`, `joybot_stop {}` | what the person wrote; stop |
| `joybot_do {id}` | an idea or a card's button was pressed |
| event `joybot` | any of `line` (new, or in the place of the one with its `id`), `ideas`, `busy` (what he is doing, empty when done), `model` |

A line is `{id, who:"me"/"bot"/"tool", text}` or `{id, card:{title, details?, job?, steps?, parts?, buttons:[{id, label, hint, best?}]}, old?}`:
`job` draws the line between the two devices, `steps` are words, `parts` a small picture of a pad. `old` switches its buttons off.

**"Watch me."** Event `keys_watch {on, left, to?}` on both devices, `left` in seconds: a red sign "Joybot is watching your keys" with the
time and Stop, over every page. Stop is `keys_watch_stop {to?}`. The signs do not end by themselves when the time is over: only the event
takes them away, so that a sign never goes while the keys are still watched. The PC's sign is inside its window: **while that window is
closed or behind another, a sign on top of everything is still needed** before the switch is turned on.

## The 3D handle: one element for every program

`kind:"handle"`, no steps. It is the handle itself and never puts a program into a mode: arrows move, boxes scale, quarter rings turn on
X, Y and Z, the outer ring turns about the screen. It knows nothing of any program. Each program has a plug, a small file that carries out
what the handle says. The two are kept apart below; neither borrows a field from the other.

### The element's own fields

On the pad: `kind`, place and size, `look`, `tab`, like any part. Nothing about a program, no keys.

What it says, and all it says: `{"handle":"move"|"scale"|"turn", "axis":"x"|"y"|"z"|"view", "by":number, "phase":"start"|"go"|"keep"|"undo"}`.

- `by` is always the whole change since `start`, never a step, so a lost message does no harm: units for move, a factor for scale, degrees
  for turn. `view` goes with turn only.
- `keep` on letting go. `undo` when he lets go on the cross, the link breaks, or the phone goes away: the thing goes back as it was. While
  the finger is on the cross but still down, `by` is 0 (1 for scale).
- `snap` stays on the phone and rounds `by`: 0.25 units, 0.1, 15 degrees.
- The finger may leave the element. The touched part lights up, the others step back, the amount is shown.

What it is told: which way is up in the program, and which parts the plug has: `{"up":"z", "move":"xyz", "scale":"xyz", "turn":"xyzv"}`
(`v` is the screen). It names and colors its axes for that itself, so with Z up the arrow that points away is Y, and `axis` is always the
program's own letter. A part that is missing is not drawn. A program without a plug is offered it on the phone, to be taught.

### The plug's fields (proposal: a file for each program, filled in without code)

| Field | Meaning |
|---|---|
| `program`, `up` (`y` or `z`) | which program, and which way is up there; `up` is passed on to the handle |
| `move`, `scale`, `turn`, each with `x y z` (`turn` also `v`) | one entry for each part the program can do; the list the handle is told is read from these |
| in an entry: `way` (`pointer`, `value` or `addon`) | how the scrub is carried: keys and pointer movement, typing a value, or an add-on that sets values |
| in an entry: `start`, `keep`, `undo` | steps, as on a pad |
| in an entry: `per`, `flip` | how much pointer movement, or how large a value, one unit of `by` is; and whether it runs the other way |
| `snap` | steps to put the program's own snapping on or off, if it needs that |

A plug from elsewhere is data: what it types or presses asks first, by the same rules as a pad.

In the real app: `padhandle.js` is the handle, `padplugs.js` holds the plugs and the one function that reads them. The first plug is
Blender's, with `way: "value"`: it presses G, S or R and the axis, types the amount again as it changes (each amount as one message, the next
after its answer, only the digits that differ), then Enter or Esc. All of it goes through `input`; it asks once for each computer. **Not tried in Blender yet.** To
check there: that the mouse must rest over the 3D view, that the minus key turns the sign over, and which way a turn about the screen goes
(`flip`). ZBrush has no plug yet, so its Model tab has Move, Scale and Rotate buttons. The playable page still shows a stand-in cube there.

**Teaching it a program** (2026-12-26): the handle can be added to any program's pad on the phone. Its sheet asks "How do you move along X
in …?"; the keys come from the keyboard sheet or are pressed on the computer; "G, X" for X fills in Y and Z as a guess. Then whether the
amount is typed or the mouse moved, and "Try it": a small change on the computer that waits there for "Yes", "The other way", "Nothing
happened" (and "Too little", "Too far" with the mouse), and is then given up again. What he taught comes before a plug that came with
Portal and has `taught: 1`. It is kept in the phone's page (`portalTaught`), so **the other devices do not have it yet**: that needs a
place in the engine, a file for each program beside the pads. Programs where the pointer must drag a handle of their own cannot be taught.

## Changing a pad where it stands, on the phone (2026-12-31, `padbuild.js`)

- Holding the pad's name or icon for 420 ms, or Customize in the home, opens it. It always goes to the whole screen; the green check goes back
  to exactly where he was: small stays small, from the home it returns into its cell. Add opens an empty pad, for the program in front when that has
  none yet. An empty one is not saved.
- The pad has the size it is used in. The drawer lies over its lower part (on its side: its right part), drops away while something is moved or
  sized, and the pad is pushed up when what is chosen would lie under it. An empty spot pushes the pad by hand.
- Whole screen and Small are changed separately. One part keeps one job and one look in both; taken away in one it stays in the other. A small layout
  that was only worked out is written down at the first change in it. A bar turned over in one layout becomes a part of its own there.
- Every part is free: place and size are its own, nothing jumps into a ring. Held for 380 ms a ring, or anything in it, is taken with all around it.
- The magnet (kept on the phone as `portalMagnet`): tap on or off, hold for Fine 4 pt and 5°, Medium 8 and 15°, Coarse 16 and 45°.
- A part of a kind this editor does not know is a box: it is moved, sized and deleted, and its data is left alone.
- While a finger moves something only the moved parts are shifted (CSS `translate`); they are drawn again when it lifts.
- The frame and the magnet go by what is drawn (`drawn`), not by the empty place round it. The size dot and the X lie outside the corners, each
  takes a finger over 44 points, lies above the other parts and stays on the screen.
- "Style" and "Parts" at the right of the drawer's top row go from the list of parts to the looks of the chosen one and back. While nothing is
  chosen "Opens by itself with" stands there.
- While the name is typed the drawer, the magnet, Undo and the check are away. The keyboard's Done is Save.
- A pad whose program is not open is shown dim and takes no finger; its head says so, with Open beside it.
- "More" opens the older sheet with everything else a part can do: hold, double tap, conditions, letters. The PC's page keeps the older editor.

## The editor, as the owner described it (2026-12-26)

In the playable page now:

- A small pencil beside the program's icon makes the pad live. Then there are only undo, add and a tick.
- Add, Button, a key: done. An empty button opens the keyboard by itself.
- Each part has one panel with two words, **Does** and **Looks**. Chosen over a hand and an eye on every part, which would put two more
  signs on each of them.
- Looks: color, shape and style, for this part, this pad or all pads. The real page takes them from the theme editor.
- The keyboard shows one group at a time: letters, F keys, arrows, numbers, media, rare (F13 to F24, Menu, Pause and so on). Left and
  right Ctrl, Shift, Alt and Win are always there, apart from each other.
- Tabs for modes. A part is on one tab or on every tab; an empty tab goes away by itself.
- A switch changes what other buttons do, while it is held or until it is tapped again. While it is set up, a line is drawn to each button
  it changes; he taps a button and picks what it becomes. Changing the tab or the program always ends it.

Engine fields for these (proposals):

| Field | Meaning |
|---|---|
| `tabs: ["Sculpt", "Model"]` on the pad, `parts[].tab` | at most 8 names; the part's place in that list, left out when it is on every tab |
| `kind:"shift"`, `stays:true` | a switch that stays on until it is tapped again |
| `parts[].id`, `shifted: [{by, steps, label}]` | for more than one switch on a tab: `by` is the id of the switch. The page has one a tab so far |
| `parts[].look`, `look` on the pad: `{color, shape, style}` | names from the theme editor, unknown ones ignored |
| Key names | `rctrl rshift ralt rwin win`, `f13` to `f24`, `menu pause print capslock numlock scrolllock`, the number pad apart from the digits, media louder, quieter and stop, web back, forward and reload |

In the page since 2026-12-26, apart from the last and the drawn line of "If":

- **Steps and a limit:** a sequence that runs once for each tap, a set number of times, or until he lets go. `steps`, `times` (1 to 50),
  and one `every` (ms) for the time between them, never a list of time slots.
- **First this, then that:** each tap does the next thing and comes round again, shown as small dots on the button.
  `turns: [{steps, label}]`, at most 6, and `turnsBack: true` when the program in front changes.
- **If, then:** only for what is truly known: which program or site is in front, which tab is open, whether a switch is on, and later what a
  program's own add-on tells (its tool or mode). `when: [{is:"switch"|"tab"|"program"|"mode", value, steps, label}]`, at most 4, the first that
  is true wins, and `steps` is what happens otherwise. Drawn as a line from the thing it depends on, like a switch.
- **A tab that follows the program's own mode,** once an add-on can tell it: `tabs: [{name, mode}]`.

## Not drawn yet

A button with `ask` that is not `allowed`: the page should show its steps in words with "Allow" at the first press.

## Directions of the 3D handle, and the touchpad as a part (2026-12-26)

- `PadPlugs.axes(plug, called)` gives, for right, up and toward him, `{send, sign, name, turn}`. `send` and `sign` are the program's own and
  the only thing a key comes from; `name` and `turn` are his and touch the picture and its number only (tested for every set of names).
  His choice is kept for each program in `portalAxes`: `{called: "z"|"near"|"far", view: "fixed"|"world"|"own"}`.
- **What the arrows follow.** Nothing. The view: they turn as far as the view was turned with OUR ball (`orbit.per` degrees for one pointer
  step; 0.4 is Blender's own setting, from memory and not measured), and drift once he turns it with the mouse; "Line up, from the front"
  presses the plug's `line` keys and sets both to the front. The object: the axis letter pressed twice (`own: "twice"`); how the object is
  turned cannot be shown and the page says so. True tracking needs a helper in the program.
- **Touchpad:** kind `stick`, `mouse: true`, look.shape `touch`; full trackpad fingers. **Mouse button:** kind `turn`, look.shape `mouse`,
  `button`. A pad for no program and no site with a touchpad in it is the one shown when nothing else fits; he may change it like any other.
- **Number:** kind `label`, look.shape `number`. It tells how far the ring or slider under it stands (else the nearest), 0 to 100, as this page
  counts it and not as the program does. It takes no touch, so the ring under it still turns.

## Searching YouTube

A key with `does: 'search'` (kept in `own`, no steps) opens a line on the phone's keyboard. Nothing goes to the computer until Enter; then the page calls
`web_search {to, site: "youtube", words}`, so it does not matter what is in front there. What he typed stays until a search went through, and a failure is
said above it. How it went comes as the event `web_search {to, how}` or `{to, error}`, a few seconds later; a computer that is too old fails with a sentence.

- A ready pad nobody changed takes the key by itself (`renew`). A pad of his own is never changed for him: he is told once, and "Add the key" opens the editor
  with the key in a free place, which he keeps with the check or leaves out.
- In the editor every key of a YouTube pad offers Search as its job.
