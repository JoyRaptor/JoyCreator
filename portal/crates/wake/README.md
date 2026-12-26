# wake

Wake-on-LAN for Joy Portal (job 18). Not wired into the engine yet. Changes no setting.

| Call | What it does |
|---|---|
| `adapters()` | This PC's real wired and wireless adapters: name, address (`MacAddress`), IPv4. Windows only. A paired device remembers the `mac`s (`to_string` / `parse`). |
| `wake(&macs)` | Sends the wake packet to each local network's broadcast address, ports 9 and 7, three times. Returns packets sent. Where adapters cannot be listed (Android), uses 255.255.255.255. |
| `check()` | Per adapter: `Yes`, `No` or `Unknown`, with a plain sentence. Uses `powercfg /devicequery wake_armed` and the driver's magic packet setting; no administrator needed. |

A sent packet is not proof of waking: only hearing from the computer again is.
`check()` cannot see the firmware's wake settings. Adapter addresses identify a
computer: send them only to paired devices and never log them.
On Android the wake sender may need the app to allow broadcast; untried.

Tests: `cargo test -p joyportal-wake` (packets go to loopback only).
Untried: waking any real computer, from sleep or off.
