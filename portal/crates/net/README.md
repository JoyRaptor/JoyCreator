# portal-net

The encrypted connection and resumable file sending that the engine sits on.
It carries opaque bytes and files. It does not pair devices or read messages.

Built on [iroh](https://docs.rs/iroh/1.7.0) 1.7.0 (pinned): QUIC with TLS, each device known by its public key.

## API

```rust
let mut options = Options::new(state_dir, receive_dir);
options.accept = Arc::new(|offer: &Offer| true);        // trusted peers only reach this
let (node, mut inbox) = Node::start(secret_key, RelayChoice::Default, authorise, options).await?;
```

`authorise: Fn(PeerId) -> Access` answers `Refuse`, `PairingOnly` or `Trusted`. It is asked when a
peer connects, again for every message and during transfers, so it must be quick. The key is used
and never written or logged.

| Call | Does |
|---|---|
| `id()`, `ticket().await` | This device's identity, and a string another device can dial |
| `add_peer(ticket)` | Remember a peer and keep one connection to it (saved across restarts) |
| `forget(peer)` | Disconnect, stop dialling, cancel its queued jobs |
| `peer_state(peer)` | `Direct`, `Relay` or `Offline` |
| `send(peer, Lane::Input / Control, bytes)` | Queue a message. `NotConnected` if away |
| `send_files(peer, paths)` | Queue files and folders, returns the job id |
| `cancel(job)` | Either direction, connected or not |
| `set_receive_dir(dir)`, `stats()`, `shutdown().await` | |

`inbox` has three queues, `input`, `control` and `events` (`Event::Peer`, `Event::Job`).
**Read all three**: a full one holds back its own source.

`Options`: `bind` (listen on one address only) and `local_discovery` (mDNS, on by default).

### On the wire

ALPN `joycreator/portal/1`. A stranger is closed right after the handshake, before any stream is
accepted. Each lane is its own stream: `input` (highest priority, 16 KiB a message), `control`
(1 MiB, the only lane open to `PairingOnly`), `files` (lowest, one stream per job). Frames are a
4-byte length and the bytes. A frame over the limit closes the stream, and memory grows only with
bytes that have arrived.

## How resume works

1. The sender lists the files (path, size, modified, and BLAKE3 if it already knows it) and offers them.
2. The receiver answers for each file: done, or how many bytes it holds in its `.part` and their BLAKE3.
3. The sender hashes the same first bytes of its source. If they match it carries on from there,
   carrying the hash forward; if not, that file starts at zero. A changed size or time also starts it again.
4. The receiver hashes as it writes and compares with the sender's hash at the end. Only then is the
   part renamed into place.

A resumed file is therefore read once more up to the cut on each side; nothing already held is sent.

- Parts wait in `<receive folder>/.portal-part/<job>/`. Records are in `state_dir/receive`, the
  outgoing queue in `state_dir/send`. Records untouched for 30 days are dropped with their parts.
- A job waits while the peer is away and starts by itself. Jobs to one peer run one at a time, in order.
- Nothing is overwritten: a new folder or a file gets `name (2).ext`.
- Refused from the other side: absolute paths, `..`, drive letters, `\`, `: * ? " < > |`, control
  characters, reserved Windows names, trailing dots or spaces, paths over 4096 bytes or 64 deep.
- Links and junctions are never followed. The sender leaves them out, and names Windows cannot hold,
  and lists them in `JobUpdate::skipped`.
- At most 20,000 files and folders in a job. Free space is checked before any byte is taken.
- Progress events come at most 10 a second for a job.

## Measured

Two nodes on one Windows 11 PC, loopback, relay off. Our crate unoptimised, dependencies optimised.
These say nothing about Wi-Fi or a phone.

| | |
|---|---|
| 1 GiB file | 8.3 to 8.6 s, about 120 MB/s |
| 1 GiB with the receiver dropped at 310 MiB and the sender at about 610 MiB | 23 to 26 s, same hash, only missing bytes sent after the second restart |
| Input round trip, idle | median 0.6 ms, worst about 1 ms |
| Input round trip during the 1 GiB file | median 4.6 ms, 99th 26 to 32 ms, worst 45 to 47 ms |

## Testing and building

```
cargo test -- --test-threads=1        # needs about 2 GB free in the temp folder
cargo clippy --all-targets -- -D warnings
```

For Android (arm64, NDK 27.2.12479018) set the NDK clang as linker and C compiler for
`aarch64-linux-android`, API 24, and pass `-C link-arg=-Wl,-z,max-page-size=16384` to whatever
links the final `.so`.

**Not tried:** any real network or second machine, mDNS discovery (tests use tickets so nothing
listens beyond loopback), either relay choice, and running on Android (it only builds there).
On Android, mDNS also needs the app to hold a Wi-Fi multicast lock.

## Licences

The app is GPL-3.0. Direct dependencies, all compatible with it:

| Crate | Licence |
|---|---|
| iroh 1.7.0, iroh-tickets 1.0, iroh-mdns-address-lookup 0.6 | MIT OR Apache-2.0 |
| tokio, tokio-util | MIT |
| n0-future, serde, serde_json, fs4, getrandom, thiserror | MIT OR Apache-2.0 |
| blake3 | CC0-1.0 OR Apache-2.0 |
| tempfile (tests only) | MIT OR Apache-2.0 |

The rest of the tree is MIT, Apache-2.0, BSD, ISC, Zlib, Unlicense, Unicode-3.0 and
CDLA-Permissive-2.0 (root certificates).
