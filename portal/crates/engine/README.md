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
| `pair_close` | | The owner left the pairing screen. `pair_answer {yes:false}` does it too |
| `copied` | `{text, private}` | The shell's clipboard watcher. `private` items are dropped |
| `front` | `{app, title, full}` | The program in front, for devices that watch it |
| `sleeping` | | Before the device sleeps, so that others show "asleep" |

- **Events besides the spec's:** `browse {to, path, items}` and `just_now {to, items}`. The command answers at once
  with what is already known (`browse` adds `pending`); the fresh list follows as the event. Items carry `path` too.
- `on` in clips is a list of device ids, `at` is milliseconds since 1970.
- `input`: `move` in pixels (fractions count), `scroll` 120 a notch, `b` `"left"`…, `k` a key name or USB usage.

## Not built

Pen, edge hopping, screen arrangement, picture and file clips, folders inside clips, `fetch` of folders and resume of a
cut fetch, thumbnails in lists (they are served, not asked for). A `media` reply has no title or artist for another
device: the contract has no message for it. A device reached only by the ticket (relay off, no home discovery) is found
again only while the side that showed the code keeps its address; the other side calls it.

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
