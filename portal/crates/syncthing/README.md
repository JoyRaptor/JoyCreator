# syncthing

Reads the Syncthing already installed on this computer (job 25). Portal does not
contain or replace it. Not wired into the engine yet.

| Call | What it gives |
|---|---|
| `read()` | `Snapshot { folders, devices, errors }` from the default settings folder |
| `read_from(dir)` | The same, with the folder that holds `config.xml` given |
| `config_dirs()` | The default folders looked in (`STHOMEDIR` first) |

A `Folder` has id, label, state, percent, items_left, errors. A `Device` has
name, connected, paused. Failure is a `Problem` whose text is plain words:
`NotInstalled`, `NotRunning`, `Refused`, `NotLocal`, `NeedsHttps`, `TimedOut`,
`Unreadable`.

Rules for whoever wires it in:
- Call only after the owner agreed to Portal reading Syncthing's key.
- The result holds names and file paths: show it here, do not log it, and ask
  before sending it to another device.
- `read` blocks, and Syncthing calls its folder status question expensive
  ([docs](https://docs.syncthing.net/rest/db-status-get.html)): read every 10 s
  or slower, and only while someone is looking.

The key is read from `config.xml` each time, held in memory, sent only to a
loopback address, and never returned. Only GET is used.

Not done: pause and resume (they change Syncthing), "two versions clash"
(conflict copies are not asked for), HTTPS-only setups, a Unix socket, settings
kept somewhere unusual (such as by a tray program).

Tests: `cargo test -p joyportal-syncthing` uses a pretend server and made-up
settings. Never tried against a real Syncthing.
