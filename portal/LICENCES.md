# Libraries and their licences

Checked on 25 December 2026 at crates.io, the projects' repositories and their documentation. Add a line here *before*
adding a library. Portal itself is under [its own license](LICENSE), so only
licences that a closed program may use: no GPL and no AGPL.

## Used now

`contract`, `link` and `pretend` use one library, for fingerprints (SHA-256). It brings eight small ones. All are pure Rust
and build without a C compiler. Exact versions are in `Cargo.lock`.

| Library | Version | Licence | Last release | Who |
|---|---|---|---|---|
| [sha2](https://github.com/RustCrypto/hashes) | 0.11.3 | MIT or Apache-2.0 | 2026-11-30 | RustCrypto |
| [digest](https://github.com/RustCrypto/traits) | 0.11.3 | MIT or Apache-2.0 | 2026-05-03 | RustCrypto |
| [crypto-common](https://github.com/RustCrypto/traits) | 0.2.2 | MIT or Apache-2.0 | 2026-05-19 | RustCrypto |
| [block-buffer](https://github.com/RustCrypto/utils) | 0.12.3 | MIT or Apache-2.0 | 2026-12-18 | RustCrypto |
| [hybrid-array](https://github.com/RustCrypto/hybrid-array) | 0.4.16 | MIT or Apache-2.0 | 2026-12-09 | RustCrypto |
| [const-oid](https://github.com/RustCrypto/formats) | 0.10.3 | Apache-2.0 or MIT | 2026-11-10 | RustCrypto |
| [cpufeatures](https://github.com/RustCrypto/utils) | 0.3.2 | MIT or Apache-2.0 | 2026-12-09 | RustCrypto |
| [typenum](https://github.com/paholg/typenum) | 1.20.1 | MIT or Apache-2.0 | 2026-05-29 | paholg |
| [cfg-if](https://github.com/rust-lang/cfg-if) | 1.0.5 | MIT or Apache-2.0 | 2026-09-16 | Rust project |

On Android (64-bit ARM) `cpufeatures` also uses `libc` (MIT or Apache-2.0).

### Only in the pen test (`crates/pen-test`), Windows only

| Library | Version | Licence | Released | Who |
|---|---|---|---|---|
| [windows-sys](https://github.com/microsoft/windows-rs) | 0.60.2 | MIT or Apache-2.0 | 2025-06-12 | Microsoft |
| [windows-targets](https://github.com/microsoft/windows-rs) | 0.53.5 | MIT or Apache-2.0 | 2025-10-06 | Microsoft |
| [windows_x86_64_gnu](https://github.com/microsoft/windows-rs) | 0.53.1 | MIT or Apache-2.0 | 2025-10-06 | Microsoft |

Not the newest (0.101.0) on purpose: that one makes its link files while building and needs an assembler, which is not on
this computer. These bring ready-made link files. `Cargo.lock` also names their parts for other processors and the
`windows-link` crate, from the same project; they are not built here.

`trust` adds five. None needs a C compiler; the build with the gnu toolchain was tried.

| Library | Version | Licence | Last release | Who | For |
|---|---|---|---|---|---|
| [keyring](https://github.com/hwchen/keyring-rs) | 3.6.3 | MIT or Apache-2.0 | 2025-07-27 | hwchen, brotskydotcom | Windows' Credential Manager |
| [ed25519-dalek](https://github.com/dalek-cryptography/curve25519-dalek) | 3.0.0 | BSD-3-Clause | 2026-07-06 | dalek-cryptography | The public half of the device's key |
| [getrandom](https://github.com/rust-random/getrandom) | 0.2.17 | MIT or Apache-2.0 | 2026-01-11 | rust-random | Random bytes from the system |
| [hmac](https://github.com/RustCrypto/MACs) | 0.13.0 | MIT or Apache-2.0 | 2026-03-29 | RustCrypto | The seal on the list |
| [zeroize](https://github.com/RustCrypto/utils) | 1.9.2 | Apache-2.0 or MIT | 2026-11-17 | RustCrypto | Wiping keys from memory |

They bring:

| Library | Version | Licence | Last release | Who |
|---|---|---|---|---|
| [curve25519-dalek](https://github.com/dalek-cryptography/curve25519-dalek) | 5.1.0 | BSD-3-Clause | 2026-11-29 | dalek-cryptography |
| curve25519-dalek-derive (same place) | 0.1.1 | MIT or Apache-2.0 | 2023-10-31 | dalek-cryptography |
| [subtle](https://github.com/dalek-cryptography/subtle) | 2.6.1 | BSD-3-Clause | 2024-06-24 | dalek-cryptography |
| [ed25519](https://github.com/RustCrypto/signatures) | 3.0.0 | Apache-2.0 or MIT | 2026-05-03 | RustCrypto |
| [signature](https://github.com/RustCrypto/traits) | 3.0.0 | Apache-2.0 or MIT | 2026-05-02 | RustCrypto |
| [ctutils, cmov](https://github.com/RustCrypto/utils) | 0.4.9, 0.5.4 | Apache-2.0 or MIT | 2026-12-06, 2026-05-28 | RustCrypto |
| [windows-sys, windows-targets, windows_x86_64_gnu](https://github.com/microsoft/windows-rs) | 0.60.2, 0.53.5, 0.53.1 | MIT or Apache-2.0 | 2025-06-12, 2025-10-06, 2025-10-06 | Microsoft |
| [byteorder](https://github.com/BurntSushi/byteorder) | 1.5.1 | Unlicense or MIT | 2026-12-01 | BurntSushi |
| [log](https://github.com/rust-lang/log) | 0.4.35 | MIT or Apache-2.0 | 2026-10-30 | Rust project |
| Only while building: [syn](https://github.com/dtolnay/syn), [quote](https://github.com/dtolnay/quote), [proc-macro2](https://github.com/dtolnay/proc-macro2), [semver](https://github.com/dtolnay/semver) | 2.0.119, 1.0.47, 1.0.107, 1.0.28 | MIT or Apache-2.0 | 2026-07-15, 2026-07-19, 2026-07-19, 2026-04-04 | dtolnay |
| Only while building: [unicode-ident](https://github.com/dtolnay/unicode-ident) | 1.0.27 | (MIT or Apache-2.0) and Unicode-3.0 | 2026-10-12 | dtolnay |
| Only while building: [rustc_version](https://github.com/djc/rustc-version-rs) | 0.4.1 | MIT or Apache-2.0 | 2024-08-28 | djc |

**Why not the newest `keyring` (4.2.0) and `getrandom` (0.4.4).** With the gnu toolchain they stop with "error calling
dlltool": that small program comes with Rust, but cannot work without an assembler, which is not here. The versions above
bring Microsoft's ready-made files instead. `keyring` 3 is the line before the present one; its last release is 17 months
old. **When Microsoft's build tools are installed, move to the newest of both**; only `vault.rs` and one line in `key.rs`
change, and what is stored stays readable. The new one can also keep an entry strictly on this computer (see the report).

### Only in the lock screen crate (`crates/lockscreen`)

Checked on 30 December 2026 at docs.rs and the project's repository. One library, for the sealed way between a device
and the lock-screen service (Noise KK, 25519, AES-GCM, SHA-256). Pinned to exactly this version, default features off.
What it uses for that (curve25519-dalek, aes-gcm, sha2, getrandom 0.4, subtle, zeroize and theirs) was in `Cargo.lock`
before, from the libraries above and below. Two of those the crate also names itself, in the versions already
locked: getrandom 0.4.4 (the fresh number before a handshake) and zeroize 1.9.2 (wiping keys from memory). windows-sys
0.60.2, already used by `pen`, `sync` and `wake`, reaches Windows; turning on more of its parts adds no package.

| Library | Version | Licence | Last release | Who | Audit |
|---|---|---|---|---|---|
| [snow](https://github.com/mcginty/snow) | =0.10.3 | Apache-2.0 or MIT | 2026-12-01 (docs.rs) | mcginty | Claims disagree (docs.rs readme: none; repository readme: one, by Trail of Bits); audit not read |

**In the lock file, never built.** Cargo writes a library's optional parts into `Cargo.lock` whether or not they are
turned on. These twelve belong to parts of snow that are off here (BLAKE2 and the P-256 curve). Cargo fetches
their files into its own cache when it lists the tree, but they are never compiled; `cargo tree -e normal,build --target all -p joyportal-lockscreen` shows none
of them. If one ever appears there, stop: blake2 0.11.0, hkdf 0.13.0, p256 0.14.0, ecdsa 0.17.1, elliptic-curve
0.14.3, crypto-bigint 0.7.12, ff 0.14.0, group 0.14.0, primefield 0.14.0, primeorder 0.14.0, sec1 0.8.1, wnaf 0.14.1.

**Where snow is built since the lock screen's two ends are in the engine (2026-12-30):** not only in the lock screen
service's own program, but in everything that holds the engine: Portal's Windows program and the phone's library. A
device must speak the same handshake as the service it sits at. The same twelve are written into `windows/Cargo.lock`
for the same reason and are as little built there; nothing else in either lock file moved.

## Recommended for Part 1

| Library | Version | Licence | Last release | For |
|---|---|---|---|---|
| [iroh](https://github.com/n0-computer/iroh) | 1.7.0 | MIT or Apache-2.0 | 2026-12-10 | Connections |
| [iroh-mdns-address-lookup](https://github.com/n0-computer/iroh-address-lookups) | 0.6.1 | MIT or Apache-2.0 | 2026-10-20 | Finding devices at home |
| [tokio](https://github.com/tokio-rs/tokio) | 1.55.0 | MIT | 2026-12-20 | iroh needs it |
| [getrandom](https://github.com/rust-random/getrandom) | 0.4.4 | MIT or Apache-2.0 | 2026-12-07 | Random words and ids from the system |
| [windows](https://github.com/microsoft/windows-rs) | 0.101.0 | MIT or Apache-2.0 | 2026-11-30 | Pointer, keys, clipboard, focus, key store (Microsoft's own) |
| [image](https://github.com/image-rs/image) | 0.25.10 | MIT or Apache-2.0 | 2026-03-10 | Small pictures |
| [serde](https://github.com/serde-rs/serde) and [toml](https://github.com/toml-rs/toml) | 1.0.230, 1.2.3 | MIT or Apache-2.0 | 2026-12-08, 2026-11-25 | Layout files and settings; never for messages |

**Do not use `iroh-mdns-peer-lookup`**, though iroh's documentation names it: crates.io lists its licence as
"non-standard" and it is one person's project.

## iroh: what was found

| Question | Answer | Source |
|---|---|---|
| Version | 1.7.0. Version 1.0 came out in June 2026 | [crates.io](https://crates.io/crates/iroh) |
| Licence | MIT or Apache-2.0, the relay program too. Both may be used here | crates.io, [relay](https://github.com/n0-computer/iroh/blob/main/iroh-relay/Cargo.toml) |
| Windows | Tested by the project itself on Windows Server 2025, with **msvc only**. Nothing found about the gnu toolchain | [tests.yaml](https://github.com/n0-computer/iroh/blob/main/.github/workflows/tests.yaml) |
| Android | Built by the project for 32- and 64-bit ARM, not run there; tests run on an Android emulator (x86_64). The ready-made Kotlin package does not include Android: it must be built from source. Android puts sockets to sleep in the background unless a foreground service runs | [ci.yml](https://github.com/n0-computer/iroh/blob/main/.github/workflows/ci.yml), [Kotlin page](https://docs.iroh.computer/languages/kotlin) |
| What relays see | Not the content: it is encrypted between the devices. They see both devices' keys and internet addresses, who is paired with whom, and how many bytes. The company says its relays do not record this | [FAQ](https://docs.iroh.computer/about/faq) |
| Who runs the default relays | n0.computer, the company behind iroh | [Relays](https://docs.iroh.computer/concepts/relays) |
| Free? Allowed for an app? | Free, no sign-up, speed-limited, no promise that they work. The company calls them "suitable for **development and hobby use only**" and supports only the newest iroh on them. The same page advises against using them for sensitive or confidential data. **See the warning below** | [Public relays](https://docs.iroh.computer/iroh-services/relays/public) |
| Our own relay | Possible: the program is open source, and needs a server with a public address and a name | [Custom relays](https://docs.iroh.computer/connecting/custom-relays) |
| Finding devices at home | A separate add-on, off by default. Each device calls out its key and address on the local network (mDNS). No name goes out | [Local lookup](https://docs.iroh.computer/connecting/local-address-lookup) |
| C compiler | **Yes.** Its default cryptography is `ring`, which "requires a C toolchain". The other choice, `aws-lc-rs`, needs one too, and on Windows CMake and NASM in the project's own tests. See the trial below | [ring](https://github.com/briansmith/ring/blob/main/BUILDING.md) |
| Resumable files (iroh-blobs) | 0.105.0, 13 November 2026, MIT or Apache-2.0. Its own page says it is "not yet considered production quality" and points to the much older 0.35. It can work out what is missing and fetch only that | [README](https://github.com/n0-computer/iroh-blobs), [docs](https://docs.rs/iroh-blobs/latest/iroh_blobs/api/remote/struct.Remote.html) |

> **Warning: the free relays are for development and hobby use, and not advised for sensitive data.** Those are the
> words of the company's own page, although it also says that relays cannot read anything. Portal carries typing, clips
> and private files. So the free relay is fit for trying Portal out, and is not what it should rest on. For daily use
> there are their [paid relays](https://www.iroh.computer/pricing) (from $19 a month on 25 December 2026), our own, or
> none. An app given to other people may not count on the free ones at all. Relay and look-up server are settings, off
> until the owner chooses (CONTRACT.md, chapter 9).

**Trial on this computer** (a throw-away project outside the repository, gnu toolchain, iroh with `tls-ring` and the
home look-up): it does not build. `ring` stops with "failed to find tool gcc.exe". So iroh waits for Microsoft's build
tools. It brings 366 other libraries, counted for all systems together. By their own labels none is GPL-only or AGPL: nearly
all are MIT or Apache-2.0, the rest BSD, ISC, Zlib, Unicode-3.0, Unlicense, and CDLA-Permissive-2.0 (two; a licence for
data). `net` must list them properly when it adds them.

### Is iroh still the right first choice? Yes.

It proves the other device's key on every connection, which is exactly what the contract needs; it goes direct first
with a relay behind it; it has many streams with priorities, for the lanes; the licence fits; it is past 1.0 and was
updated two weeks ago. Conditions:

1. **Do not use iroh-blobs.** Our contract resumes files by itself in a few messages, and the add-on is not finished.
2. **Turn these defaults off or decide on them:** the *port mapper* asks the home router to open a port (the rules
   forbid that without asking); it listens on all network cards, which can bring up Windows' firewall question (tests
   must bind 127.0.0.1); the N0 settings publish the device's key and where to reach it on n0's look-up server.
3. **Finding a device far away needs that look-up server, or one of ours.** It tells n0 the key and the relay in use,
   perhaps more: what exactly is published was not confirmed.
4. **It cannot be built on this computer until Microsoft's build tools are here.**
5. Hold to one version on all devices and update together: the free relays support only the newest.
6. Our trait keeps iroh in one crate, so it can be replaced.

**Not checked:** how iroh does on the owner's network, phones or battery; how well its lane priorities work under load;
whether the home look-up works on Samsung phones (Android may need a "multicast lock") and through Windows' firewall.
