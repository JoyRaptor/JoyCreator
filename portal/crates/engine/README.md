# joyportal-engine

The one engine both apps use. It draws nothing and never touches the system itself.

```rust
let engine = Engine::start(config, on_event)?;   // Config: folders, name, kind, vault, relay, host
let reply = engine.command(r#"{"cmd":"devices"}"#);
engine.stop();
```

`command` never waits for the network and may be called from any thread. Commands and events are those of
`portal/SPEC.md`; ids and jobs are hex strings.

## What the shells must do

- **Vault:** a real one (`WindowsVault` from `joyportal-trust`, Android Keystore). One `data_dir` per vault.
- **Host:** implement what the computer can do. `key_name(usage)` gives `win-host`'s names. `input` and `release_all`
  must return quickly. `browse`, `file` and `preview` must refuse everything outside the allowed folders. Paths
  there are `AllowedFolderName/a/b`.
- **qr** is SVG text: show it as `data:image/svg+xml,…`.
- **Android:** hold a multicast lock, or home discovery finds nothing.
- **Android:** send `network_changed` when the default network changes; the library cannot see it there.
- **Field:** `Host::field` says what has the keyboard; watchers get the event `field {id, field, seq}`.
- **`devices`** also says `slow` (long round trip, or files crawling). `input` takes `{"t":"letgo"}`.
- While the link is stuck, pointer movement and scrolling add up; clicks, keys and text keep their order.
- Commands besides the spec's:

| Command | Args | Why |
|---|---|---|
| `set_mine` | `{id, mine}` | A new device may only send files until this. Both sides must set it to share clips |
| `brought` | `{id}` | `{devices: [{id, name, kind, online}]}`: his own that would go with that one |
| `demote` | `{id, keep?}` | Not mine any more, on all own devices: a guest where it was paired by hand, gone where it was only introduced. `{removed, also}`. `keep`, as in `forget`: which of `brought` stay; not given, as ever. `set_mine {mine:true}` takes it back on all |
| `introduce` | `{on?}` | `{on, demote: true}` (`demote`: that command is there). Own devices come to know each other, whichever two are paired. On unless he switched it off |
| `pair_close` | | The owner left the pairing screen. `pair_answer {yes:false}` does it too |
| `copied` | `{text, private}` | The shell's clipboard watcher. `private` items are dropped |
| `copied` | `{picture, private}` | `picture`: path of a PNG or JPEG, read at once; the shell may delete it after the answer |
| `front` | `{app, title, full}` | The program in front, for devices that watch it |
| `background` | `{on}` | A phone in a pocket with "Stay connected": on when its screen is left, off when it opens. Sleeps until something happens |
| `sleeping` | | Before the device sleeps, so that others show "asleep" |

- **Host::machine:** what outlives a reinstall (`ANDROID_ID` and the package; `MachineGuid` and the data folder). Only
  hashes of it are told. Without it a reinstalled app leaves its old entry behind.
- **Quiet notes, never questions:** `replaced {id, name, old}` (an app installed again took its old place; what a page
  keeps by device id can move from `old` to `id`), `demoted {id, name, by, removed, also}`, `mine_again {id, name, by}`,
  `introduced {id, name, mark, by}`, `removed_by {id, name, by, also}`.
- **Events besides the spec's:** `browse {to, path, items}` and `just_now {to, items}`. The command answers at once
  with what is already known (`browse` adds `pending`); the fresh list follows as the event. Items carry `path` too.
- `on` in clips is a list of device ids, `at` is milliseconds since 1970.
- `input`: `move` in pixels (fractions count), `scroll` 120 a notch, `b` `"left"`…, `k` a key name or USB usage.

## Live screen and pen (contract 1.2)

**State:** watching and the pen work end to end in the engine (tests/screen.rs and tests/pen.rs, made-up screens and
a made-up pen).

### Watching a screen (the viewer: phone or PC)

| Command | Args | Data |
|---|---|---|
| `screens` | `{to}` | `{screens:[{screen,x,y,width,height}]}` as known now; the fresh list follows as event `screens` |
| `watch` | `{to, screen, width, fps, hide?, lock?}` | `{watch}`. `width`: widest picture wanted (pixels of your view), `fps` 1 to 120 (60). `hide` covers the far screen, `lock` locks it afterwards |
| `watch_stop` | `{watch}` | `{}` |
| `watch_end` | `{from?}` | On the **watched** computer: end that device's watch (or every watch). It stays paired; nothing is locked |
| `watch_key` | `{watch}` | `{}`. Your decoder lost its place (surface made anew, error): ask for a key picture |
| `watch_wishes` | `{watch, hide, lock}` | `{}` |
| `input` | `{to, ev:[{t:"to", screen, x, y}]}` | Put the far pointer there: `x`, `y` are 0 to 1 across **that screen** (the whole picture is the whole screen). Then `button` as before. This is "tap where you see" |

| Event | Data |
|---|---|
| `screens` | `{to, screens:[…]}` |
| `watch` | `{watch, to, state:"asking"｜"started"｜"ended", screen?, width?, height?, why?}` |
| `cursor` | `{watch, x, y, visible}` 0 to 1 as above. **The pointer is not in the pictures: draw it yourself** |
| `cursor_shape` | `{watch, width, height, hot_x, hot_y, rgba, kind}` rgba is base64. `kind`: `arrow`, `text`, `link`, `busy`, `move`, `ew`, `ns`, `nwse`, `nesw`, `cross`, `no`; empty when a program draws its own or the computer is older than 1.20 |
| `watched` | (on the computer being watched) `{from, name, on, hidden}`: show "X is watching" |

**Video bytes never go through JSON.** The shell gives the engine a sink, once, any time:

```rust
engine.set_video_sink(Some(Arc::new(my_sink)));   // joyportal_engine::{VideoSink, VideoFormat, VideoPicture}
```

`started(watch, &VideoFormat{width,height,config})` comes before the first picture and again when the size changes;
`picture(watch, &VideoPicture{seq,time_us,key,data})` is one whole H.264 access unit (Annex B), in order, never with a
gap unless a `key` one follows; `ended(watch)`. All on engine threads: copy and return, do not decode there if it can
block. Every key picture carries its parameter sets, so a decoder can start on any of them.

- **Android (JNI crate):** implement `VideoSink` and call Java with `byte[]` (or a direct buffer) into
  `MediaCodec` (`video/avc`, `csd-0` = `config` is optional). Set `KEY_LOW_LATENCY` where there is one,
  `KEY_COLOR_STANDARD` BT.709 and `KEY_COLOR_RANGE` limited: the stream does not say BT.709 itself. Render each output
  at once (`releaseOutputBuffer(i, true)`).
- **Windows viewer:** the page decodes with WebCodecs, which WebView2 does on the graphics chip. The sink queues each
  access unit and the page takes it as bytes (a custom protocol answer, not JSON). `VideoDecoder.configure({codec,
  optimizeForLatency: true, colorSpace: {primaries: "bt709", transfer: "bt709", matrix: "bt709", fullRange: false}})`,
  no `description` (the stream is Annex B). `codec` is `"avc1."` and, in hex, the three bytes after the header byte of
  the SPS unit (the unit whose first byte & 31 is 7) in `config` or in the first key picture. Feed
  `EncodedVideoChunk({type: key ? "key" : "delta", timestamp: time_us, data})`, starting at a key one; draw each frame
  as it comes and close it. After an error, configure again and call `watch_key`.

### Pen (the drawing side)

| Command | Args | |
|---|---|---|
| `pen` | `{to, screen, pts:[[t_us, x, y, pressure, tilt_x, tilt_y, twist, flags], …]}` | `x`, `y`, `pressure` 0 to 1; tilts degrees (right and towards you are above 0); `twist` degrees 0 to 360; `flags`: 1 touching, 2 side button, 4 second side button, 8 eraser, 16 tilt known, 32 twist known. `t_us` any clock that never goes back (the event's own time). Send every point, several to a call. |
| `pen` | `{to, leave:true}` | The pen left the glass's reach. |
| `pens`, `pen_set`, `pen_forget`, `pen_learn`, `pen_feel` | see `portal/PEN.md` | What each pen's ends and buttons do. `pen` takes `pen:{id, name, tilt, pressure, hover?}` too, and flags 64 and 128 for a third and fourth button |

The engine numbers streams and points, and starts a new stream after a cut. A stroke that was lifted by the far side
continues as a new one.

### The computer being watched or drawn on

`Host` gets two new methods with defaults ("not on this device"), so a shell adds one line each:

```rust
fn screens(&self) -> Option<Arc<dyn ScreenSource>> { Some(joyportal_engine::windows_screens()) }
fn pen(&self)     -> Option<Box<dyn PenOut>>       { joyportal_engine::windows_pen() }   // None in a dry run
```

Without them the computer answers "cannot" to `watch` and draws nothing.

`fn pointer_to(&self, x: i32, y: i32)` (desktop pixels) puts the pointer for "tap where you see". Forward it to
`win_host::input::Input::move_to(x, y)`, on the same thread and in the same order as the other input (flush any
smoothing of relative movement first). In a dry run, only say what would happen.

The engine makes the pictures itself: one thread a watch, nothing encoded while the link is behind (so a picture is
never old; a slow link gets fewer and softer ones), bitrate from what the far side reports.

`fetch` takes files and folders. A folder arrives whole under a new name (never over another); a cut goes on by itself
when the device is back (`job` state `waiting`, then `moving`), but not across a restart of the app.

## Movement (contract 1.10, no command changed)

Between 1.10 devices, `move` and `to` in `input` go as datagrams (CONTRACT.md, "Movement that may be lost"): one a call,
newest wins, clicks and keys still wait for the movement before them. Send one `input` per frame with all its events.

## Pads (contract 1.11; the format is in CONTRACT.md)

| Command | |
|---|---|
| `apps` `{to}` | Programs with a window there (own devices): `{pending:true}`, then the event `apps` `{to, apps:[{id, name, version, icon, front, site}]}`; for this device `{apps}` at once |
| `pads` `{}` | The list; also the event `pads` |
| `pad_get` `{id}` | One pad, with `say`, `ask`, `tried`, `allowed` on each part |
| `pad_save` `{pad}` | New without `id`; else with the `version` it was made from. Refused: `{ok:false, error, pad}` with the newer one |
| `pad_delete`, `pad_restore` `{id}` | Gone on all own devices; back, or the earlier copy |
| `pad_allow` `{id, part}` | The owner lets this control (by its number in `parts`) act |
| `pad_run` `{id, part, to}` | Does its steps on an own device; a `hold` lasts to the end of the steps |

## When the computer lets go by itself

Keys and buttons another device holds come up when: the link is silent for 2 s or ends, its app or Portal here closes,
it loses the right, it says `letgo` (the engine says it by itself at `background {on}`), the program in front changes
(not the title), or a pad here is new, changed or deleted. A button pressed in the last second is kept at those two:
it is the click that changed the program; a device that watches the key bar keeps what it holds. A page that switches pads or is left must send `letgo`. Nothing covers Joy
Portal on the computer being killed.

## Clips, what plays, fetching (contract 1.3)

| Command | Data |
|---|---|
| `clip_use` `{id, to?}` | With `to`: that device gets the clip and puts it on its clipboard (it must be 1.3) |
| `clip_text` `{id}` | `{text}`, or `{pending:true}` and then the event `clip_text` `{id, text}` |
| `clip_pin` `{id, pinned}` | Each item of `clips` has `pinned`; a pinned one is never pushed out by newer ones |
| `clip_delete` `{id}`, `clip_restore` `{id}` | Off this device's list only; it can be brought back for 60 seconds |

`clips` items say in `on` which devices hold the whole clip. The list is in memory and ends with the app, except what
is pinned on this device.

## Pins on disk, and limits (no wire change)

| Command | |
|---|---|
| `clip_limits` `{}` or `{pins, megabytes, days, list}` | Sets what is named, for this device, and returns `{pins, megabytes, days, list, used: {pins, megabytes}}`. `pins` 20 to 500 (50), `megabytes` 50 to 2000 (200), `days` 0, 30, 90 or 365 (0: until unpinned; else counted from when it was pinned or last used, and never from before the choice was made), `list` 25 to 500 (100) unpinned clips. Anything else is refused and nothing changes. Lowering a limit on pins deletes nothing; only new pins are refused. A lower `list` trims the ordinary list at once |

Each pinned clip is one file in `pins/` under the data folder, sealed with AES-256-GCM by a key kept where the device
key is (Windows' Credential Manager, the Android Keystore). Unpinning, deleting and forgetting remove the file at once
(an undo writes it again); a damaged file is passed over. A clip marked private is never kept at all. A full store
refuses the new pin: "Pins are full. Unpin something, or allow more room in Joybot's settings." A pin whose content
is not here yet is asked for; if the app ends first it comes back as an entry that is fetched from its owner on use.

`media {to}` answers with what is known and starts listening; each change then comes as the event `media`
`{to, title, artist, playing, volume, position, length}` (milliseconds; `volume` null when unknown). A shell gives
`now_playing` and `media_position` (`win_host::media::position`).

`job` events of incoming files carry `from`, the sender's id; those of outgoing files carry `to`.

`fetch` takes files and folders. A folder arrives whole under a new name, never over another; a cut goes on by itself
when the device is back (`job` state `waiting`, then `moving`), but not across a restart of the app.

## Pictures, long texts, colours (no wire change)

| Command or event | |
|---|---|
| `clips` | Every item: `preview` (line breaks kept, at most 600 characters), `cut: true` when there is more, `chars` when the whole text is here, `color` of the device it was copied on. A picture: `kind:"picture"`, `width`, `height` (0 until it has been here), `size` |
| `clip_picture` `{id, side}` | `{jpeg}` (base64, longest side at most `side`, up to 1024), or `{pending:true}` and then the event `clip_picture` `{id, jpeg}` |
| `clip_use` `{id, to?}` | Pictures too. A shell with `Host::set_clipboard_picture` gets the PNG; without it (Android) the event `paste_picture` `{path}`: a PNG in the engine's own folder, deleted when the clip leaves the list |
| `devices`, `status` | `color: {name, stops:[3 of "#rrggbb"]}`; `devices` is sent again when colours change |
| `devices`, `status` | `power: {plugged, charge: 0..100 or null}` or `null` when not known; on `devices` only for own devices that are online. The shell tells its own with `Engine::set_power` |

Limits: a text up to 16 MB (above it the person is told and it stays on the device), a picture up to 32 MB as PNG and
40 million pixels, 128 MB of unpinned pictures held in memory (pins have their own limit). The newest copy is fetched at once when it did not come with
the offer.

A colour is chosen from the main colourful hue of the device's wallpaper (`set_wallpaper`), ten in all, none twice
among the owner's own devices while there are ten or fewer. Own devices are served by id (those with a gray wallpaper
last): each gets the gradient nearest its hue among those at least 70 degrees from every one already given, and if
none is that far, the one farthest from them. So up to five devices are always at least 72 degrees apart, also with
one wallpaper on all. It is a pure function of those devices and their wishes; two devices agree when they know the same own devices and have seen their wallpapers. A wish is remembered in
`colors.json` while a device is away.

## Drop onto the far screen (contract 1.4)

`drop {to, screen, x, y, paths}` (`x`, `y` 0 to 1 across that screen) gives `{drop}`, then the event `drop`
`{drop, to, sure, name?, job?}`. Not sure: nothing was sent; offer the ordinary send instead. Sure: the files are on
their way (`job`) into the folder `name`. The receiver gets `dropped {from, folder, ok}`; `ok` false leaves the file
in its receive folder. A Windows shell gives `Host::folder_at` = `win_host::dropzone::folder_at(x, y).ok().flatten()`:
an open folder window, a folder icon, or the desktop; anything else is not certain.

### What would a press take hold of?

`screen_feel {to, screen, x, y, rx, ry, n}` (all but `n` 0 to 1 across that screen; `rx`, `ry` how far the finger reaches
to each side; `n` counts up) moves and presses nothing, and gives the event `feel {to, n, what, x, y, full}`: `what` is
`move`, `left`, `right`, `up`, `down`, `upleft`, `upright`, `downleft`, `downright` or `none`; `x`, `y` is where the
pointer has to go down for it; `full` says that the window fills the screen. A question that a newer one overtook gets no
event. A computer older than 1.20 makes the command fail.

## Crossing (edge hopping), wallpapers

| Command | Args | |
|---|---|---|
| `hop` | `{to, edge, along}` | Our pointer left this screen by `edge` (`left` `right` `top` `bottom`), `along` it 0 to 1. Then ordinary `input`. The first time may say the far screens are not known yet |
| `bar_watch` | `{to, on}` | The key bar: the windows of that own computer as the events `bar`, `bar_icon`, `bar_said`, `bar_let_go`, and `{t:"bar"}` events in `input`. All in `portal/KEYBAR.md` |
| `hop_end` | `{}` | Home again; on the visited computer, sends the visitor home |
| `wallpaper` | `{to}` or `{}` | `{jpeg}` base64: theirs as known (then the event `wallpaper {to, jpeg}`), or our own |

Events: `crossing {to, on, along?, edge?, why?}` at home, `visited {from, name, on}` on the visited one. A visited
computer needs `Host::pointer_at`. A shell gives its picture with `Engine::set_wallpaper`.

## Messages (contract 1.6)

| Command | Args | Who |
|---|---|---|
| `text_notice` | `{id, app, who, text, reply}` | Phone shell, for apps the owner chose. Passed to watching own devices, then forgotten |
| `text_replied` | `{req, ok}` | Phone shell, after event `app_text_reply {req, id, text}` |
| `texts` | `{to}` | Computer: start hearing (event `text {to, id, app, who, text, reply}`) |
| `text_reply` | `{to, id, text}` | Computer; then event `text_replied {to, id, ok}` |

## Not built

Screen arrangement, file clips, folders inside clips, thumbnails in lists (they are served, not asked for). A device reached only by the ticket (relay off, no home
discovery) is found again only while the side that showed the code keeps its address; the other side calls it.

## Try two computers

`cargo run -p joyportal-engine --example two_ends -- <folder> <name>` on each. **Test only:** plain-file key.

## Measured

One Windows 11 PC, loopback, debug build with optimised dependencies. Key typed to key arrived, while files arrive on
the same device:

| Load | Median | 99th | Worst |
|---|---|---|---|
| 1 GiB file (10 to 12 s) | 0.6 ms | 6 to 7 ms | 8 ms |
| 3000 small files | 0.4 ms | 0.7 ms | 0.9 ms |

The files lane is now held back by a gate (`portal-net`), so a slow disk no longer makes the conversation's thread wait.
Without the gate the worst here was 13 to 16 ms, so this disk did not reproduce the earlier 170 ms; the gate is shown by
`portal-net`'s `gate` test, not by these numbers. `cargo test -p joyportal-engine --test latency -- --ignored --nocapture`.

## Not tried

Two machines, a real network, home discovery, any relay, a phone, sleep and wake, the real Windows vault.

## Licences

Added here: `qrcode` 0.14 and `getrandom` 0.2, both MIT OR Apache-2.0, which fit GPL-3.0.
