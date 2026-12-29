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
| `bar_watch {to, on}` | begin or end hearing about that PC's windows |
| `input {to, ev:[…]}` | as before; new events below, in order with keys, clicks and text |

New events in `ev`:
| Event | Does on the PC |
|---|---|
| `{t:"bar", do:"mask"}` | one tap of vkE8, a key nothing listens to |
| `{t:"bar", do:"chars", s:"…"}` | each character as a virtual key press (`VkKeyScanExW` with the layout of the window in front); Unicode only for what that layout does not have. Never logged |
| `{t:"bar", do:"switch", window:"<id>"}` | bring that window to the front, out of minimized too |
| `{t:"bar", do:"pin", app:"<app id>"}` | remember where that open program lies, so that it can be started later |
| `{t:"bar", do:"launch", app:"<app id>"}` | switch to its window if it has one, else start it. Only programs that were pinned; the phone never names a path |
| `{t:"bar", do:"lock"}` | `LockWorkStation` |
| `{t:"bar", do:"obs", ask:"ToggleRecord"}` | an obs-websocket request |

## Engine -> phone, events
- `bar {to, front:{window, app, name, profile, terminal_claude}, windows:[{window, app, name, title, profile}]}`: at once
  after `bar_watch`, then at each change, at most four times a second. `windows` is in the order opened: by the start of
  their program the first time, new ones at the end, and it never reshuffles. `profile` is an id of the data file, or "".
- `bar_icon {to, app, png}` (base64): once for each program and watch.
- `bar_said {to, do, error}`: only when something could not be done, in plain words.

## Safety
The PC lets go by itself when a device that holds something says nothing for 2 seconds, says goodbye, or loses its
right. When it lets go of Alt or Win that way it taps the mask key first, so no menu and no Start opens.
