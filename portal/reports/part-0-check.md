# Part 0, checked by a second helper

*25 December 2026. Checked: `f9fbb4a`. Line numbers are from that commit.*

## Verdict: fix first, then build on it

The base is sound: one door, encryption demanded in plain words, strict sizes and names, and a pairing number nobody can
steer. But pairing breaks the "yes on both devices" rule in several orders, keys can stay down, and four messages need a
change that is free only now. I would not redesign anything.

**Proven** means a test on branch `part-0-check` shows it. 24 tests describe what should hold and fail today. They are
marked `ignore = "GAP ..."`, so the normal run stays green; see them with `cargo test --test check -- --ignored`. When a
gap is closed, take its `ignore` away. 10 more new tests hold today.

## A. Fix before anyone builds on it

### 1. Pairing: "yes on both devices" has holes (proven)

What holds, in either order: nothing is stored until *both* yeses are there; the other side answering first is not
enough; a double yes from either side is not enough; their No after their yes ends it; a new introduction (another name)
after the number ends it; until both yeses nothing except pairing messages is accepted. An address may change between
number and yes; the key may not, and the key is the identity.

What does not hold:

| | What goes wrong | Where | Smallest fix |
|---|---|---|---|
| a | **An old yes counts for a new number.** `PairYes` is empty. One left on an older connection from the same device is taken as the yes to the present attempt, so we store it although its owner never confirmed this number | `messages.rs:522`, `pairing.rs:263` | Put 32 bytes in `PairYes`: a fingerprint over both keys and both words. **Changes a message** |
| b | **Our own yes is not tied to the number.** `pair_answer` takes only the device. If a second attempt replaces the first just before the owner taps, the tap counts for a number nobody read | `pairing.rs:276`; `engine.rs`, `Ask::PairAnswer` | Hand the shown number, or an attempt id, back with the answer |
| c | **No after our own yes is ignored.** Yes, then No: the pairing still completes when the other says yes | `pairing.rs:283` | A No always ends the attempt and sends `PairNo` |
| d | **Time out, leaving, or a lost connection leaves one side paired.** Neither `tick` nor `shut` gives a message to send, and the desk never hears that a connection ended. One owner says yes and leaves; the other says yes later and stores a device that has not stored them. Not only a cut at the very last moment, as the contract says | `pairing.rs:121`, `152`, `277`; `link/src/lib.rs`, `listen` | Both return a `PairNo`; a closed connection ends the attempt |
| e | **"Two minutes" is not two minutes.** Every step starts the clock again; it was still open after nearly four | `pairing.rs:270`; `CONTRACT.md:318` | Keep the first end time |

None of these lets a stranger in by itself: the owner of the storing device still said yes. They break the settled rule.

### 2. A later version cannot greet version 1.0 (proven)

The contract says any two versions can always find out about each other (`CONTRACT.md:96`), and plans a ninth right,
"Camera". But an unknown right makes `HelloBack` unreadable (`door.rs:73`), and an unknown device kind makes `Hello`
unreadable. The old device then never becomes ready, and nobody is told that an update is needed.
**Fix:** ignore unknown rights; read an unknown device kind as "other"; judge the major version before the rest. Say in
the contract that every other choice list is closed: a new value needs a new message.

### 3. Keys and pen can stay down (proven)

- **When the owner takes "Control" away while a key is down**, the phone's own "key up" is refused too, so the key stays
  down for as long as the phone is connected. `door.rs:199`; the contract speaks only of lost connections (`:106`).
- **A removed device that says nothing** keeps its keys down and its connection until it speaks. `door.rs:204`.
- **A phone that walks out of Wi-Fi** says no goodbye. The 3 and 15 second rules are only words: a key was still down after
  a pretend minute, and no test tries it. `pretend/src/device.rs`, `step`.

**Fix:** write "losing the right, or being removed, lets go at once and closes a removed device's connection". Let
`allow` and `remove` say what must be let go. Put the timing into `link`, once, for everyone.

### 4. A right that was taken away can be borrowed (proven)

A device reads a file, so request X is open under "Browse". The owner takes Browse away; the file stops, which is right.
The device then opens a *clip* request with the same id X, and the rest of the file flows again, because the new request
replaces the old one and both are answered with `Piece`. `conn.rs:304`.
**Fix:** refuse a request whose id is already open, except the same `FileOffer` again.

### 5. Refused questions use up all places (proven)

When the other side refuses a question, our side keeps it open for ever. After 256 on one connection nothing can be asked
any more. Also `Refused` gives a message number, while `Talk::send` never tells its caller that number, so no piece can
know *which* question failed. `conn.rs:161` and `284`; `link/src/lib.rs:140`.
**Fix:** `Refused` and `NotUnderstood` end the request they belong to and hand its id to the caller.

### 6. A cancelled file can leave a ghost (proven)

Cancel travels faster than the offer. The contract says the receiver then hears `Refused` and drops it
(`CONTRACT.md:265`). In the code its answer is swallowed in silence (`conn.rs:277`), so it waits, up to 14 days, and one of
the 256 places stays taken.
**Fix:** the receiver remembers a Cancel for an id it does not know yet, and refuses the offer when it comes.

### 7. Reading on in a changed file gives half old, half new (proven)

`ReadFile` has "from byte" but not which version of the file. If it changed during a cut, the two halves are glued
together and no message can tell. `messages.rs:801`. Sending files does not have this problem: the fingerprint at the end
caught a mixture with the same size and time.
**Fix, changes messages:** add "last changed" to `Piece`, and the expected size and time to `ReadFile`; answer `Failed`
(changed) when they differ.

### 8. Folders: contract unclear, pretend device wrong (proven)

- Nothing says what answers a *folder* item. The pretend device never finishes a transfer with a folder in it.
- The contract lets a sender be 16 items ahead (`CONTRACT.md:254`). The pretend device forgets all but the last
  (`device.rs:33`, `553`), so a correct `files` piece would look broken against it.
- Not said: after `FileKept` "send again", is a new `FileStart` needed, and how often may it repeat? A file that keeps
  changing would be sent for ever.

**Fix:** "a folder is answered with `FileKept`"; "again means a new `FileStart`, at most 3 times, then `Failed`
(changed)"; let the pretend device hold 16 items.

### 9. The pairing number is almost untested (proven)

I changed the number's recipe five ways: without the asked key, without either random word, with only 1,000 different
values, and the fingerprint without the asked key. **All 54 tests stayed green each time.** The real recipe is right: a
second program, written from the contract's words alone, gave the same fingerprint and number. But nothing protects it,
and `vectors/v1.txt` has no example of it for Kotlin.
**Fix:** keep my test, and add the example to the vectors (keys of 0x0A and 0x0B, words of 0x01 and 0x02: `352665`).

### 10. The published examples hold damaged letters (proven)

"grüße" and "Skizze ä.png" were saved in the wrong letter code (`samples.rs:20`, `110`), so `v1.txt` holds "grÃ¼ÃŸe". A
Kotlin writer who encodes the right words gets other bytes and hunts a fault that is not theirs.
**Fix:** correct both and write the vectors again, now, before they count as published.

## B. The pen helper's three gaps: all three are real. Words only, no message changes

1. **Position to pixel** (`CONTRACT.md:159`, `177`). Two sensible ways of rounding differed by one pixel in about a quarter
   of 1,000 places, at 1,920 and at 2,736 wide. **Fix:** "pixel = whole part of x × width ÷ 4,294,967,296, counted from the
   screen's left edge; the same downwards. Where the system takes finer positions, keep the fraction." Add two examples.
2. **After three silent seconds** (`CONTRACT.md:105` and `183`). It must start anew. **Fix:** "Then the receiver lifts the
   pen and ends the stream. Later points of that stream are not drawn; the sender begins a new one, and presses held keys
   again." `Track::end` already behaves so (tested), but nothing calls it. The price: a stroke through a longer hiccup is
   cut short, so "late, never crooked" holds up to three seconds. Say that too.
3. **A button the system lacks** (`CONTRACT.md:179`). **Fix:** "A receiver ignores a button it does not have. It never turns
   it into another, unless the owner's layout says so. The point is still drawn." Passing the second off as the first is
   worse: two buttons the artist set differently would do the same thing. Use one rule for eraser, lean and turn too.

More on the pen, proven:

- A device with only the Pen right may not ask for the screens (`messages.rs:648`), so it cannot learn the shape it draws
  on. Let Pen ask too.
- `PenGone` for an old stream lifts the new one in the pretend device (`device.rs:369`).
- Time may run backwards between two pen messages; only inside one is it checked (`pen.rs:705`).

By reading only: the time field runs over after 71 minutes. Say "begin a new stream before that".

Pressure, lean, turn, hover, side button, eraser and lifting on loss all have a place.

## C. The settings that may change later

| Default | Can it change without touching a published message? |
|---|---|
| Yes on both devices | Text and code demand it, with the holes in A1. Loosening it later needs no new message |
| New device may only send files | **Yes.** Decided on each device (`door.rs`, `CAREFUL`) |
| Allowed folders; whole drives later | **Yes.** A drive is just one more allowed folder; a root named `C:\` passes (tested). Limits: 32 folders deep, 1,024 bytes of path; files with names unsafe on Windows are only counted |
| Relay address is a setting | **Not written anywhere.** No message depends on a relay, so nothing published stands in the way. But neither the contract, `PLAN.md` nor `Ask` names it. **Fix:** a setting for the relay address *and* the look-up server, with an optional access key; an "off" choice; a test in `net` that nothing reaches n0 when they are changed. How a device learns another's new relay address needs one new message later, which is allowed |

### What the relay terms say (I read the pages themselves, not a summary)

> "Public relays are suitable for development and hobby use only."
> [Public Relays, iroh documentation](https://docs.iroh.computer/iroh-services/relays/public)

In my own words: they are free and need no account. Speed is limited, nothing is promised about them working, only the
newest iroh is supported, and abusers can be blocked. For real products the company points to its paid relays, or to
running your own. Its [legal page](https://www.iroh.computer/legal) covers its paid service in general: lawful use, no
guarantee, no liability, and terms that may change. I found no separate terms for the free relays there.

**The author missed one line:** the same page advises against using the free relays for sensitive or confidential data,
although it says relays cannot read anything. For clips, typing and private files that matters. `LICENCES.md:50` calls
them "fine for the owner's own devices"; that should carry this warning. Cheapest paid plan seen today: $19 a month
([prices](https://www.iroh.computer/pricing)).

## D. Could someone write the Kotlin side from the words and examples alone? Not yet

They would have to guess:

1. **The bits of the rights.** The table has no numbers. This one is dangerous: a wrong guess gives the wrong permission.
2. **The numbers of the `Refused` reasons**: "see `door.rs`".
3. **How lanes map to real streams**: which is which, who opens them, the protocol name, the kind of key. Two correct
   programs could not connect.
4. **Directions:** scroll up or down, lean left or right and towards or away, which way the pen turns.
5. **Two connections to the same device at once**, when both dial together: which one stays? What is held on the other?
6. **Which characters are refused.** Three direction marks (U+200E, U+200F, U+061C) pass although "direction characters"
   are said to be refused (proven, `wire.rs:165`). The full list of Windows device names is missing too.
7. **Extra rules only in the code:** no zero character in text; clip text as long as its stated size; only the last
   `Piece` reaches the end; no empty path in `ReadFile`, `SmallPicture` and `FileStart`; a folder has size 0.
8. **Whose request `Cancel` ends.** Words: only the sender's own. Code: also the other side's (proven, `conn.rs:306`).
9. **The order of a folder list.** Pages are counted by "skip", so both sides need the same order.
10. **Clips:** does a device pass on another's clips; whose clips may `ClipForget` remove; must the fingerprint be checked?
11. **Removal:** "closed out without a word" (`:115`) against "told first" (`:343`).
12. **Names that cannot travel:** a phone file called `10:30.jpg` cannot be sent at all. Rename it, or tell the owner?

The test that compares words and code checks number, name, lane, right and size, but **not the fields column**. There
is one good example per message and none that must be refused.

## E. Can Part 1 be built on it?

| Piece | |
|---|---|
| Pairing | After A1 |
| Files | After A6 and A8. Big files, waiting for a sleeping device: yes |
| Omniclip | Yes for text, a picture, one file. **Several copied files or a folder have no form**, and a new clip kind cannot be added to `ClipOffer` later. Decide now |
| Computer controls | Yes. The *present* volume cannot be asked, so a slider starts blind. A new message later is fine |
| Browsing | After A7 |
| Focus, layouts | Yes |
| Edge hopping | Yes. The arrangement of computers cannot be sent from the phone to a computer; a new message later is fine |
| Live screen | Room is kept. The contract itself says sharing the line with files is open |

**Free now, costly later:** `PairYes` (A1a), unknown rights and kinds (A2), `ReadFile` and `Piece` (A7), several files in
`ClipOffer`. Everything else is wording, code, or a new message.

## F. Safety: what I tried that holds

- **Before pairing, and after removal once it speaks:** nothing is done, for any message.
- **Someone in between:** each side's number covers both proven keys and both random words. The asker is bound by a
  fingerprint before it sees the other's word, so neither can pick keys or words to fit. One try per opening, one chance
  in a million. (Reasoned from the code; the recipe itself is tested.)
- **Raising your own rights** with `YouMay`, `HelloBack` or `PairYes`: no effect.
- **Repeated, reordered, skipped messages; lying sizes and counts:** refused, on all four lanes. The longest honest message
  of the nine kinds I tried fits its own limit.
- **Paths:** `..`, drive letters, UNC, hidden streams, CON and friends, dots at the end, text turned around: refused, apart
  from the three marks in D6.
- **Encryption:** the contract says plainly what the real connection must guarantee. Nothing in the code can check it: any
  `Link` would be accepted. The pretend one refuses a release build (tried).

**Suspected, not proven:**

- A paired device that may only send files can drop a `desktop.ini` or a shortcut, which can make Windows Explorer
  contact another computer when the folder is opened. The name rules allow both. Add a rule for `files`.
- Unfinished transfers have a limit per connection but none per device, so reconnecting can pile them up.
- One loop reads all lanes, and a link cannot be told to hold back files. A slow disk could then delay keys. `net` should
  measure it.

## G. Do the tests test anything?

Partly. I broke the code in **28 places that are not on the author's own list. One was noticed, 27 were not.** Two breaks from
the author's list were noticed by the same method, so the method works. The author's 32 are aimed at the main rules, and I
do not dispute them.

Unnoticed: the five pairing recipes (A9); sending before `HelloBack`; our own key accepted as a paired device; refusals
answered with refusals; the wrong rights told in the greeting; no limit on our own open questions; unknown kinds not
counted as mistakes; the memory of ended requests growing for ever; the pen not lifted at a hole; `LetGo` doing nothing;
keys left down after a hop; a file outside its offered folder name; an item number too high; a receiver claiming more than
exists; a folder with a size; clip text of another length; a small picture of any size; an empty path; over a million
items; a zero character in text; COM² and COM³; CLOCK$; the whole key in the log.

**Fix first:** tests for the pen at a hole, `LetGo`, the hop, the greeting's rights, and refusals that answer each other.

## H. The author's checks, repeated

- **54 tests pass**, as reported. 53 kinds of message, as reported. clippy with warnings as errors: clean. fmt: clean.
- They need the `gnu` toolchain; the default one here stops at the missing `link.exe`.
- **Licences:** all nine libraries, and `libc` for Android, are MIT or Apache-2.0. Checked in the downloaded packages, which
  carry the licence files; for the nine, versions and dates also match crates.io. iroh, iroh-relay and iroh-blobs: the same.

## Not checked

Anything on a real network, phone or pen. iroh's 366 further libraries. The part about Joy Creator's pairing (chapter 11).
Whether iroh itself keeps the nine promises of chapter 3.
