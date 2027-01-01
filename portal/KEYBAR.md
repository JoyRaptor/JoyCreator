# The key bar, as built

`KEYBAR_SPEC.md` is the owner's word and wins over this file. `ui/keybar-profiles.json` is the data: the phone and the
PC both load that one file. Here is only how the pieces talk.

## Who does what
- **PC:** which window is in front, which profile fits it, the windows open and their icons, every press, letting go.
  Window titles are matched on the PC. A title travels only to an own device with Control, and only where one program
  has more than one window open, so that they can be told apart.
- **Phone:** modes, modifiers, gestures, suggestions, the owner's own keys and choices.

## Phone -> its engine
| Command | Does |
|---|---|
| `bar_watch {to, on, by}` | begin or end hearing about that PC's windows. Only between own devices. Asked again, everything is told again; it goes on by itself after a lost connection. `by` names the screen that asks ("pads" for Controls, nothing for the key bar): it ends when the last one has ended it |
| `input {to, ev:[…]}` | as before; new events below, in order with keys, clicks and text |

New events in `ev`:
| Event | Does on the PC |
|---|---|
| `{t:"bar", do:"mask"}` | one tap of vkE8, a key nothing listens to |
| `{t:"bar", do:"chars", s:"…"}` | each character as a virtual key press (`VkKeyScanExW` with the layout of the window in front); Unicode only for what that layout does not have. What the phone holds stays held: only the Shift, Ctrl or Alt a character still needs is added, and comes up right after it (Ctrl held and "v" is Ctrl+V). Never logged |
| `{t:"bar", do:"switch", window:"<id>"}` | bring that window to the front, out of minimized too |
| `{t:"bar", do:"pin", app:"<app id>"}` | remember where that open program lies, so that it can be started later |
| `{t:"bar", do:"launch", app:"<app id>"}` | switch to its window if it has one, else start it. Only programs that were pinned or that a pad is for; the phone never names a path |
| `{t:"bar", do:"lock"}` | `LockWorkStation` |
| `{t:"bar", do:"obs", ask:"ToggleRecord"}` | an obs-websocket request. For now the answer is `bar_said` "OBS is not connected to Joy Portal yet." |
| `{t:"bar", do:"media", key:"play\|next\|prev\|up\|down\|mute"}` | what the `media` command does, in order with the keys. Needs the right to media |

A PC before contract 1.18 answers both with "That computer needs the newest Joy Portal for its key bar." The other events
of that `input` still go there, so no key stays down.

## Engine -> phone, events
- `bar {to, front:{window, app, name, profile, terminal_claude}, windows:[{window, app, name, title, profile}]}`: at once
  after `bar_watch`, then at each change, at most four times a second. `windows` is in the order opened: by the start of
  their program the first time, new ones at the end, and it never reshuffles. `profile` is an id of the data file, or "".
  `front.window` is "" for the desktop and the task bar (profile `desktop`). While the window switcher is in front, `front`
  stays what it was; a dialog counts as its program's window. `front` can be null.
- `bar` also has `programs: [{app, name}]` once that PC has looked (1 to 3 s after the first watch): the programs of pads,
  `name` "" when it is not installed. Without the key the PC cannot tell. See PADS.md.
- `bar_icon {to, app, png}` (base64): once for each program and watch.
- `bar_said {to, do, error}`: only when something could not be done, in plain words. It reaches only a phone that watches.
  `do:"watch"`: the PC does not tell this device its windows, or no longer does.
- `bar_let_go {to}`: that PC let go of what this phone held, or the connection ended. The lights of held and locked keys
  go out.

## Which window
- At most 40 windows and 40 pinned programs; when full, the program pinned first goes. A pinned program from the Store is
  started by its AppUserModelID.
- Claude Code: `claude.exe` below the terminal's process. Windows Terminal is one process for all its windows and tabs and
  does not say which tab is shown, so it counts only when every tab runs Claude, or when the title says "Claude Code".
  Else it is a `terminal`.

## Safety
The PC lets go by itself when a device that holds something says nothing for 2 seconds, says goodbye, or loses its
right. When it lets go of Alt or Win that way it taps the mask key first, so no menu and no Start opens.

Another program coming to the front lets go of what a device holds there, but not for a device that watches the bar:
Alt stays down while Alt+Tab picks a window, and a locked key stays locked. A key-up that a device sends itself is never
masked: a second PC with a real keyboard wants its menu.
