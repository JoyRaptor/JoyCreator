# portal-net

The iroh transport for Joy Portal, and the disk side of sending files. `CONTRACT.md` decides lanes,
messages, limits and file rules; this crate carries them. Pairing and rights are the contract's.

## API

| | |
|---|---|
| `IrohNetwork::start(secret, NetOptions)` | `joyportal_link::Network` over iroh, ALPN `joyportal/1`. The key is used, never written or logged |
| `.ticket()`, `.ticket_now()`, `.add_peer(ticket)`, `.forget(id)`, `.add_gate(flag)` | How devices are reached away from the local network; known addresses are kept in `peers.json` |
| `NetOptions` | `relay` (`Default`, `Custom { url, key }`, `Off`), `bind`, `local_discovery` (mDNS), `state_dir`, `paired(id)` |
| `Courier::start(Options)` | The file queue, on its own thread. Returns it and a stream of `JobUpdate` |
| `.send_files(peer, paths)` | One job for each file or folder |
| `.cancel(job)`, `.forget(peer)`, `.waiting_for()`, `.set_receive_dir(dir)`, `.stats()` | |
| `Options::accept` | Asked about each new offer, after the door has checked `SendFiles` |

`IrohNetwork` and `Courier` are plain threads to their caller; do not use `IrohNetwork` inside an async runtime.

**What the engine does** (`tests/common/mod.rs` is a small one):

- Accepts, and dials the devices it wants, again with a pause after a failure. Closes what `link::spares` names.
- Makes a `Talk` on each link and calls `listen`.
- Gives the courier: `Heard::Ready` to `ready`, `Heard::Do` to `heard` (what is not about files comes back),
  `Heard::Lost` to `lost`, `Heard::Closed` to `closed`. On removing a device, `forget`.
- Dials `waiting_for()`. Queued files then go by themselves.

## The connection

One QUIC stream for each of the four lanes, opened by the dialler, first byte the lane number. Lower lanes are
sent first. Each lane has its own flow-control window, and the connection window holds all four, so a full lane
cannot use up another's room. `send` never waits: each lane has a capped queue and answers `Full`. Nothing is
sized from what the other side claims. No 0-RTT. An unpaired caller is one of at most 8, and is closed after
10 seconds unless its first message is about pairing.

## Finding each other after travel

`whereabouts()`, `on_move(f)`, `learn(id, ..)` and `known(id)`: own devices tell each other their relay and addresses
(contract 1.8). `connect` tries the kept addresses, home discovery and every relay of the configured set at once.
`cargo test -p portal-net --features lab --test whereabouts` shows it with two relays on this computer and no direct way.

## How resume works

- The sender writes each job to `state_dir/send` before anything is sent. It keeps it until `FileDone`,
  a refusal or a cancel, and offers it again, same `req`, on every new connection.
- The receiver writes the offer to `state_dir/receive`, with a journal line for each item. Unfinished files are
  `receive_dir/.portal-part/<transfer>/<item>.part`.
- On a new connection, `FileStart` is answered with `FileKept` if the item is there, or `FileFrom` with the
  length of the `.part`. Both sides hash that first part from disk (the one case where bytes are read twice),
  then hash as the rest streams.
- SHA-256 right: the file takes a free name ("name (2).ext" if needed), by rename. "Kept" is said after the
  bytes and the journal line are on the disk. Wrong: the part is deleted and the item sent again, 3 times.
- Size or modification time changed: that item starts from 0.
- A cancel holds while the other device is away, and is delivered when it returns. Unfinished transfers are
  dropped after 14 days (looked at when the courier starts).

Links and junctions are never followed, neither when reading nor when writing. They are listed in `skipped`.
Names the contract cannot carry are tidied and listed in `renamed`.

## Measured

One Windows 11 PC, two real nodes, loopback, relay off, debug build with optimised dependencies.

| | |
|---|---|
| 1 GiB file, one go | 9.6 to 13 s (76 to 106 MB/s) |
| 1 GiB, receiver dropped at 300 MB and sender at 600 MB | resumed at 303 and 610 MB; only the missing bytes crossed |
| Input round trip, idle | median 0.3 to 0.9 ms, worst about 1.2 ms |
| Input round trip during 1 GiB | median 1.2 to 3.7 ms, 99th 7 to 20 ms |
| Worst input round trip during 1 GiB | usually 10 to 15 ms; 170 ms in the last full run |

**With `Options::full` and `IrohNetwork::add_gate`** (the engine uses both) `heard` does not wait: while the disk
thread is behind, `recv` hands out nothing of the files lane, the sender is held back by QUIC flow control, and the other
lanes go on. Without them `heard` waits when the courier's bounded queue fills, and input waits with it: the source of
the 170 ms above. Numbers with the gate are in `../engine/README.md`.

## Weak links

**Congestion control is our own** (`steady.rs`, the shape of BBR 1): Cubic (QUIC's usual) and BBR 3 read lost packets
as "too fast", and weak Wi-Fi and mobile links lose some at any speed. It paces nothing itself: a try with its own pacing
spiralled down to a tenth of loopback's speed on Windows timers. Loopback is slower than with Cubic (62 against
98 MB/s), far above any radio link.

**Bad network** (`lab.rs`, feature `lab`, tests only): a link with delay, jitter, loss in bursts, a speed limit,
a queue, reordering, cuts and a new address, in place of iroh's sockets. Runs:
`cargo test -p joyportal-engine --test bad_network -- --ignored --nocapture --test-threads=1`.
Profiles (one way): good Wi-Fi 3 ms 40 Mbit/s; poor Wi-Fi 30 ms, about 3 % lost in bursts, 12 Mbit/s; 4G 60 ms,
1 %, 2.5 Mbit/s up; awful 150 ms, 8 %, 0.5 Mbit/s. Not simulated: a relay, and the change from relay to direct.

| File speed, of what the link allows | Cubic (before) | now |
|---|---|---|
| good Wi-Fi | 76 % | 90 to 93 % |
| poor Wi-Fi | about 9 % | 89 % |
| 4G | 29 % | 80 to 90 % |
| awful | 22 % | 65 to 73 % |

A key press is read from a lost packet after about one more round trip; that, not queueing, is the slow tail of
pointer movement (95th: 120 ms on poor Wi-Fi, 200 ms on 4G, the same before and after). Only datagrams for movement
would change it, which the contract does not have.

After a cut of 2 to 8 s keys flow again about 1.3 s after the link returns and the file goes on by itself; after 20 s
the connection is remade, and the file resumes. A new address is taken in about 0.1 s.

## What the contract's file messages do not carry

- `FileFrom` has no fingerprint of the part held. A part that no longer matches is only found at `FileEnd`,
  and the whole file is sent again.
- `FileOffer` has one name, so several chosen files are several jobs.

## Tests

`cargo test -p portal-net -- --test-threads=1 --nocapture`. Secrets stay in memory; `WindowsVault` is not used.
"Nothing reaches the iroh project's servers" (relay off or own) is shown from the endpoint's configuration
(no look-up service, only the chosen relay), not by watching the network.

## Android

The library compiles and links for `aarch64-linux-android` (NDK 27.2.12479018, API 24) with
`-C link-arg=-Wl,-z,max-page-size=16384`; the load segments are aligned to 16 KB.

## Not tried

A phone; two machines; a real network; mDNS; any relay, free or own, with or without a key; a full disk;
sleep and wake; Android storage and multicast permissions.

## Licences

Portal has its own license (`portal/LICENSE`); all of these may be used in it.

| Crate | Licence |
|---|---|
| iroh 1.7.0 (pinned), iroh-tickets 1.0.0, iroh-mdns-address-lookup 0.6.1 | MIT OR Apache-2.0 |
| tokio | MIT |
| sha2, serde, serde_json, fs4, thiserror | MIT OR Apache-2.0 |
| tempfile, zeroize (tests only) | MIT OR Apache-2.0 |
