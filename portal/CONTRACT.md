# Joy Portal: the contract, version 1.25

Every piece of Portal is built on this. The code in `crates/contract` says the same; if the two ever differ, that is a
bug to report, not a choice. A test compares every message, field, record and choice below with the code.

**Changing it:** ask first. A published message never changes, and neither does a list of choices. New needs get a new
message with a new number, and the minor version goes up by one. (Nothing is published yet.)

Contents: 1 Words · 2 Lanes · 3 What a connection must guarantee · 4 Bytes · 5 Versions · 6 A connection from start to
end · 7 Messages · 8 How each piece uses them · 9 What the engine offers and tells · 10 Safety · 11 Joy Creator's
pairing

## 1. Words

- **Device**: a computer or phone running Portal. Its identity is its public key (32 bytes, Ed25519), and nothing else.
- **Paired**: the owner has said yes on both devices. Each device keeps its own list.
- **Right**: one kind of thing a paired device may do *on this device*. Each device decides for itself.
- **The door**: the one place in the code that every message from another device passes (`Door::check`).
- **Request**: a message that expects answers. It carries `req`, 16 random bytes; answers carry the same `req`.

## 2. The four lanes

| Number | Lane | Carries |
|---|---|---|
| 0 | Input | Pen, pointer, keys, hopping, and the tiny messages that keep a connection healthy |
| 1 | Talk | Clipboard, focus, questions about folders and their lists |
| 2 | Files | File bytes, pictures, big clips |
| 3 | Screen | Pictures of a live screen |

Each message kind belongs to one lane. On the wrong lane it ends the connection.

**"Never waits behind" means, exactly:**

1. Each lane is its own stream. A lost packet on one lane does not hold up another.
2. When several lanes have something to send, the lane with the lower number goes first. Since 1.2 the Files and
   Screen lanes are equals and take turns, so that neither starves the other.
3. No message is longer than 65,584 bytes of content, so at most one such piece, already handed to the network, can be
   ahead of a key press *in Portal*. The network's own queues are outside this promise; Part 1 has to measure them.
4. Sending never waits. A full lane says "full" and the sender keeps the message; the other lanes are not affected.

**Order is kept within a lane and not between lanes.** So a Ctrl+V can overtake the clip it should paste. Whoever sends
a paste after offering a clip must wait for the other side (see 8, omniclip).

The live screen holds itself back besides: see 8, live screen.

## 3. What a connection must guarantee

`Link` and `Network` in `crates/link` are what a transport implements. The real one **must** guarantee all of this.
The pretend one does not encrypt; it only exists inside one test program.

1. Everything is encrypted and protected against change before the first byte of ours is sent, at home too, through a
   relay too. Fresh keys for each connection, so a stolen device key does not open old recordings.
2. `peer()` is a key the other side has *proved* to hold in this connection. Never a claim.
3. Connecting to key X reaches the holder of X or fails with `WrongKey`. No "accept anyway".
4. On each lane, bytes arrive whole, once and in order, or the connection closes.
5. Nothing recorded from an earlier connection is accepted. In particular: **no early data** ("0-RTT"), because that
   can be repeated.
6. Lanes do not wait for each other, and send in the order of chapter 2.
7. `send` never waits; `recv` hands over at most 64 KiB at a time.
8. Before a device is known to be paired, a connection may cost us almost nothing: at most 8 unpaired connections at
   once, each closed after 10 seconds without a pairing message.
9. It says honestly whether the route is direct or relayed.

**On the wire (QUIC, by iroh).** The protocol name (ALPN) is `joyportal/1`. It stays the same when Portal's version goes
up, so that two versions can always meet and say so. The device that connects opens four two-way streams, one per lane,
and sends the lane's number as the first byte of each at once. The frames of chapter 4 follow, both ways, on that same
stream. A number above 3, or the same number twice, closes the connection. Nobody opens any other stream.

**Two connections between the same two devices,** for example because both dialled at once: the device with the *smaller*
key (compared byte by byte) decides. It keeps the newest one on which both greetings are done, and closes the others, but
**never one that is in use**: while a key, button or pen (also a hovering one) is held over it, by either side, or a
pointer visits over it. Such a one is closed as soon as that is over. Nor does it close any while its pairing desk would
hear that device: an introduction ("Introducing own devices") may bring a second connection while the owner pairs the two by hand, and
the question, the number or a yes may be on its way over either. The other device never closes one for this reason.
Until then (`link::pick` and `link::spares` do all of this):

- **What is held belongs to the connection it came over.** When a connection ends, only what was held over *that* one is
  let go; `LetGo`, `HaveLetGo` and `HopEnd` speak only of their own connection. A key held over two is up when both have
  let go of it.
- **A pen stream never moves to another connection:** there its points could overtake each other. All input goes over
  the connection where something is held already; when nothing is, over the newest that is greeted.
- An answer goes over the connection the question came over. A transfer stays on its connection. It moves only by a new
  `FileOffer` when that connection has ended, and then what still comes over the old one does not count.
- **What one may do there is told over each connection by itself** (`HelloBack`, `YouMay`), so an older word can come
  after a newer one over another. The newest connection that said it decides, and when it ends the next one
  (`link::may_there`). The door over there decides in any case.
- When a connection ends while the sender held something over it, the sender presses again over the other one what is
  still held, and begins a new stream. If the old one died without a word, that is noticed after 15 seconds at most.

## 4. Bytes

**Frame:** kind (2 bytes) · length of the body (4) · number on its lane (8) · body. All numbers are big-endian.
The first message on each lane has number 1, the next 2, and so on, counted separately for each direction.

**Values.** The words are the ones the tables of chapter 7 use:

| In the tables | Bytes |
|---|---|
| 1, 2, 4, 8 | a number of that many bytes, never below 0 |
| ±2, ±4 | a number that may be below 0 (two's complement) |
| yes/no | 1 byte: 1 or 0, and nothing else |
| the name of a choice, such as Edge | 1 byte, see "Choices" |
| text ≤ N, private text ≤ N | length (2), then UTF-8, at most N bytes |
| file name | length (2), then UTF-8, at most 255 bytes, see below |
| path | how many names (1), then that many file names. Together at most 32 names and 1,024 bytes of names |
| bytes ≤ N | length (4), then the bytes |
| up to N of something | how many (2), then those |
| maybe something | 0, or 1 and then the thing |
| id, key, rights | 16 bytes, 32 bytes, 4 bytes |
| 4 bytes, 32 bytes | exactly that many bytes, with no length before them |

Fields come in the order of the table, with nothing between them and nothing after them.

**Why our own layout and not a ready-made format:** there is one way to write each message, every limit is visible,
there is no library to trust with hostile bytes, and Kotlin reads it with the `ByteBuffer` that Android has built in
(big-endian is its default). `vectors/v1.txt` holds the exact bytes of one example of every message and some worked
examples; `vectors/v1-refused.txt` holds messages that must be refused. So an Android version can check itself without
Rust.

**Checked before memory is reserved:** at the head: is the sender paired, is the length within this kind's limit, is
it the right lane and number. A stranger never makes us keep even one body. Inside: every length and count against its
own limit and against the bytes really there.

**Text shown to people** (`text`) and file names hold none of these: control characters (U+0000 to U+001F, U+007F to
U+009F), and characters that break lines or turn the writing direction: U+061C, U+200E, U+200F, U+2028 to U+202E, U+2066
to U+2069. So a name cannot pose as Portal's own words. **Private text** (typed or copied) may hold anything except the
zero character. A copied text is cut at its first zero character, as Windows does.

**File names** are refused if they are unsafe on *any* system:

- empty, or over 255 bytes;
- holding `/ \ : * ? " < > |` or a character from the list above;
- ending in a dot or a space (so `.` and `..` too);
- a Windows device. Take what stands before the first dot, without blanks at its end, in capitals. (Blanks are U+0020,
  U+00A0, U+1680, U+2000 to U+200A, U+202F, U+205F and U+3000. Windows itself drops only the first; refusing a few names
  more is the safe side.) It may not be CON, PRN, AUX, NUL, CONIN$, CONOUT$, CLOCK$, or COM or LPT followed by exactly
  one of `0 1 2 3 4 5 6 7 8 9 ¹ ² ³`.

That covers `..\..\x`, `C:\x` and hidden streams like `a.txt:hidden`. A path always lies below a folder the *receiver*
chose. Spelling is all the contract can check: whoever opens a file must also make sure no link on the disk leads out.

**A real file whose name cannot travel,** such as `10:30.jpg` on a phone, is still sent. The sender renames it for the
journey (`Name::tidy`), and its screen says so: every character that is not allowed becomes `_`; so does a dot or space
at the end; a Windows device gets `_` in front; a name that is too long loses letters before its last dot. If that makes
two alike in one folder, the later one gets " (2)" before its last dot. When browsing, such files are only counted
(`left_out`), because their changed name could not be used to ask for them.

## 5. Versions

A version is major.minor. Now 1.25. 1.1 added `FieldNow`; 1.2 the live screen (0x0400 to 0x0407) and the right `Screen`; 1.3 `MediaWatch`, `MediaNow` and `ClipPaste`; 1.4 `DropAsk`, `DropAt` and `DropInto`; 1.5 `WallWatch` and `WallNow`; 1.6 the four text-message kinds; 1.7 `PowerWatch` and `PowerNow`; 1.8 `Whereabouts`; 1.9 `Rest`; later ones say it where they are described. 1.21 is the lock screen's. An older device is
never sent what it does not know, and all else is as before.

- **Other major:** they cannot talk. The connection ends, and the screen is told which device needs the update. The major
  version is judged before anything else in the message.
- **Other minor:** they talk in the lower one. A device never sends a kind that the agreed minor does not have.
- **An unknown kind** (at most 70,000 bytes) is skipped and answered with `NotUnderstood`. The connection goes on.
- `Hello`, `HelloBack`, `NotPaired`, `PairAsk`, `PairWord`, `PairNo` and the frame never change, in any version, so any
  two versions can always find this out.
- **Two lists may grow:** rights and device kinds. A right we do not know is ignored; a device kind we do not know is
  read as "other". **Every other list of choices is closed.** A number that is not in it makes the message broken, so a
  new choice needs a new message.

## 6. A connection, from start to end

1. The transport connects and proves both keys.
2. **Not paired:** we hear only pairing messages, and only while the owner has pairing open. Anything else closes the
   connection without a word, with one exception: a `Hello` is answered with `NotPaired`, once per connection, and then
   it closes. Three limits hold together: one key hears it at most once a minute; all keys we never knew hear it at most
   10 times a minute, together; a key we know from before does not count among those 10, so strangers cannot use up its
   answer. Known from before are the last 64 devices removed here (`trust` saves them) and the last 8 that were at the
   pairing desk since the start. All others are closed out without a word. The answer holds nothing: no name, no kind of
   device, no version. **But whoever calls does learn by it that Portal is running here.** The owner can switch the
   answer off (`Ask::AnswerUnknown`, on at first); then a device whose pairing we lost only sees its calls end, and
   cannot say why. While pairing is open for that device, its `Hello` is skipped instead.
3. **Paired:** both send `Hello`; each answers with `HelloBack`, which says what the other may do. A device sends
   nothing else until it has received `HelloBack`.
4. Messages flow. Each side sends `Ping` when it has sent nothing for 5 seconds, or for half a second while it holds a key,
   button or pen down over there.
5. **Two silent seconds.** While a device holds a key, button or pen down here and nothing has come from it for 2
   seconds, we let go of all of it, end its pen stream, and send `HaveLetGo`, which names that stream. Later points of
   it are not drawn. **`HaveLetGo` always means: everything you held over this connection is let go.** It is also sent
   when a pen stream ends because a point is missing or time runs backwards, and when the Pen right goes. The keys are
   let go with it then, so that it has one meaning; it is sent once for each stream. **Whoever hears `HaveLetGo` first
   lets go over that same connection of all it had pressed there:** a press may have crossed it, and be down again. That
   is a `LetGo`, or, when a newer pen stream is running there, a "key up" for each key and button (`Talk` does it). Only
   then the sender presses again what is still held (a "down" for something that is down already does nothing), and begins a new stream *if the named one is
   still its present one*. A `HaveLetGo` that comes late, for a stream already replaced, does nothing to the new one.
6. **Fifteen silent seconds:** the device is asleep or gone, and the connection ends. `Going` says it sooner.
**Movement that may be lost (since 1.10).** `PointerTrack` says where movement has got to: with `screen` 255 the
sum of all relative movement on this connection so far (both ends start at 0), else a place on that screen. It goes as a
QUIC datagram (one frame, number 0), which is never sent again; the receiver applies only a higher `seq` than the last,
so a lost one costs nothing. Nothing else is accepted from a datagram, nor anything before the hellos. Clicks, keys and
the wheel stay on the stream, and when movement came since the last word of it there, they are preceded by a
`PointerTrack` with `stays` and a `mark` one higher, so they happen where the pointer was then (never a place said
again: it would put the pointer back there); a datagram whose mark is ahead of the stream's waits to be said
again. 40 ms after movement stops, where it got to is said once on the stream. Toward an older version, `PointerMove`
and `PointerTo` as before.

**Resting (since 1.9).** A phone with "Stay connected" sends `Rest` (yes) when its screen is left, and `Rest` (no) when
it opens. While either of the two has said yes and nothing is held down over the connection, neither sends `Ping` and
rule 6 does not run: the transport keeps the path (by iroh, a ping every 5 seconds, which it allows no rarer) and says
when it is gone (15 seconds, 30 through a relay). A held key, button or pen brings all of the above back. After `Rest`
(no) silence counts from then. Toward a device too old to know `Rest`, pings stay as they were. A resting device calls
again at once when its network changes, and otherwise ever more rarely, up to every 15 minutes.
7. **When a connection ends, for any reason, the receiver at once lets go of every key, button and pen that was held
   over it, and ends its hops and watches.** Input is never kept for later: a key press from before the cut is not made
   after it.
8. **Losing the right, or being removed, lets go at once** too, without waiting for the other device to say anything.
   When a right goes: what needed it is let go (with Pen, all that is held: see 5), hops and other open requests that
   needed it are answered `Failed` (not allowed), and `YouMay` tells the new rights. When a device is removed: `Going`
   (removed), and the connection closes.

The timing is in `crates/link`, once, for everyone. Call `Talk::listen` at least every second, and `Talk::tick` straight
after changing rights or removing a device.

| The other device is | What happens |
|---|---|
| **Asleep** | Files wait on the sender's disk and go when it is back. Clips are offered again. Input and questions fail at once |
| **Unknown** | See 2 |
| **Removed** | Told with `Going` if it is connected. From then on it is unknown |
| **Not having us** (it answers `NotPaired`) | Its screen or ours forgot the other, or a pairing was cut at its very last message. We say "that device does not know this one any more" and offer to pair again. Nothing in our list changes by it: only the owner removes a device. It counts only from the device whose key the connection has proven. We do not keep dialling |
| **On another version** | See chapter 5 |

**Mistakes.** These cost one message and the sender is told with `Refused`: not allowed, not asked, repeated, broken
inside, too many open requests (256 each way), an id in use, a cancelled request. These end the connection: not paired,
pairing shut, no greeting, wrong version, too large, wrong lane, missing messages, and 256 more mistakes than good
messages. An unknown kind counts as a mistake. `Refused` and `NotUnderstood` are never answered with another. Other
devices never notice.

**Requests.**

- `Refused` or `NotUnderstood` for a request ends that request on the asking side. For a `FileStart`, `FileData` or
  `FileEnd` it ends the whole transfer, and the sender sends `Cancel` so that the receiver ends it too.
- A request whose id is already open is refused (in use). Only `FileOffer` may come again with the same id.
- `Cancel` ends only a request of the one who sends it. Who wants to stop answering sends `Failed` (stopped).
- `Cancel` can overtake the request it cancels, if that travels on a slower lane. The receiver remembers it and refuses
  the request when it comes (cancelled).
- What was still on its way for a request that has ended is dropped quietly.

## 7. Messages

"Needs" is the right the sender must have on the receiving device. *Answer* means: only as the answer to an open
request of ours. *Paired* means any paired device. Max is the longest body in bytes.

### Choices

| Choice | Numbers |
|---|---|
| Lane | 0 Input, 1 Talk, 2 Files, 3 Screen |
| Right | 0 Control, 1 Pen, 2 Media, 3 SendFiles, 4 ClipGive, 5 ClipTake, 6 Browse, 7 Focus, 8 Screen, 9 Think |
| DeviceKind | 1 Windows, 2 Android, 3 Mac, 4 Other |
| Bye | 1 Sleeping, 2 Closing, 3 Removed |
| PairEnd | 1 No, 2 Late, 3 Broken, 4 Version, 5 Gone |
| Fail | 1 NotFound, 2 NotAllowed, 3 Busy, 4 NoSpace, 5 Changed, 6 Stopped, 7 Unable |
| Refusal | 1 NotPaired, 2 PairingShut, 3 GreetFirst, 4 Version, 5 TooLarge, 6 WrongLane, 7 Hole, 8 TooMany, 9 NotAllowed, 10 NotAsked, 11 Repeated, 12 Malformed, 13 Busy, 14 InUse, 15 Cancelled |
| Button | 1 Left, 2 Right, 3 Middle, 4 Back, 5 Forward |
| TextField | 0 None, 1 Text, 2 Password |
| MediaKey | 1 PlayPause, 2 Next, 3 Previous, 4 Stop, 5 Louder, 6 Quieter, 7 Mute |
| Hold | 0 None, 1 Move, 2 Left, 3 Right, 4 Top, 5 Bottom, 6 TopLeft, 7 TopRight, 8 BottomLeft, 9 BottomRight |
| PointerLook | 0 Own, 1 Arrow, 2 Text, 3 Link, 4 Busy, 5 Move, 6 EastWest, 7 NorthSouth, 8 Falling, 9 Rising, 10 Cross, 11 No |
| BarAct | 1 Mask, 2 Chars, 3 Switch, 4 Pin, 5 Launch, 6 Lock, 7 Obs |
| BrushAct | 1 All, 2 Pictures, 3 Pick, 4 Now |
| FilmAct | 1 Watch, 2 Seek, 3 Play, 4 Find, 5 Pictures |
| Edge | 1 Left, 2 Right, 3 Top, 4 Bottom |
| ClipKind | 1 Text, 2 Picture, 3 Files |
| Shelf | 1 Screenshots, 2 Downloads |
| VideoCodec | 1 H264 |

**Rights** are one number of 4 bytes. Each right that is on adds 2 to the power of its number: Control 1, Pen 2, Media 4,
SendFiles 8, ClipGive 16, ClipTake 32, Browse 64, Focus 128, Screen 256, Think 512. A new device gets 8; "this one is mine too" is 511. (Before 1.2 it was 255; a saved
255 is read as 511.) Think (since 1.19) stands apart: "mine" does not turn it on, and a device is still your own with
it or without it.

### Records inside messages

| Record | Fields and limits |
|---|---|
| ScreenShape | screen 1 · x ±4 · y ±4 · width 4 · height 4. In that computer's own pixels; width and height at least 1 |
| Root | root 4 · name text ≤ 255 |
| Entry | name file name · folder yes/no · size 8 · changed_ms 8. A folder has size 0 |
| Fresh | root 4 · path path · size 8 · changed_ms 8 |
| Said | me yes/no · text private text ≤ 8000. One line of the talk with the AI: his, or else Joybot's |
| Stays | who key · through up to 8 key. Since 1.23 |
| FolderHere | id id · name text ≤ 128 · how 1 · now 1 · files 8 · bytes 8 · behind 8. Since 1.24. See "What is where" |
| Seen | size 8 · changed_ms 8. A file as the asker last saw it |
| Point | at_us 4 · x 4 · y 4 · pressure 2 · tilt_x ±2 · tilt_y ±2 · twist 2 · flags 1. See "Pen" |

`changed_ms` is always the last change of a file, in milliseconds since 1970 by the clock of the device that holds it.

### The connection itself

| Number | Name | Lane | Needs | Max | Fields and limits |
|---|---|---|---|---|---|
| 0x0001 | Hello | Input | paired | 128 | mark 4 bytes · major 2 · minor 2 · device DeviceKind · name text ≤ 64. The mark is "JOYP" |
| 0x0002 | HelloBack | Input | paired | 8 | major 2 · minor 2 · you_may rights. The agreed version, and what the receiver of this may do |
| 0x0003 | Ping | Input | paired | 8 | token 8 |
| 0x0004 | Pong | Input | paired | 8 | token 8. The same token |
| 0x0005 | Going | Input | paired | 1 | why Bye |
| 0x0006 | NotUnderstood | Input | paired | 10 | kind 2 · number 8. Of the message that was not known |
| 0x0007 | Refused | Input | paired | 11 | kind 2 · number 8 · why Refusal. Of the message that was refused |
| 0x0008 | YouMay | Input | paired | 4 | rights rights. All that the receiver of this may do now |
| 0x0009 | Failed | Talk | answer | 17 | req id · why Fail. Ends the request |
| 0x000A | Cancel | Talk | paired | 16 | req id. Ends the sender's own request or transfer |
| 0x000B | NotPaired | Input | paired | 0 | nothing. The one message that a device which is *not* paired with the receiver may send; see chapter 6 |
| 0x000C | Rest | Input | paired | 1 | on yes/no. Since 1.9. The sender rests, or no longer does; see chapter 6 |

### Pairing

| Number | Name | Lane | Needs | Max | Fields and limits |
|---|---|---|---|---|---|
| 0x0010 | PairAsk | Input | pairing open | 128 | major 2 · minor 2 · device DeviceKind · name text ≤ 64 · commit 32 bytes |
| 0x0011 | PairWord | Input | pairing open | 128 | major 2 · minor 2 · device DeviceKind · name text ≤ 64 · word 32 bytes |
| 0x0012 | PairShow | Input | pairing open | 32 | word 32 bytes |
| 0x0013 | PairYes | Input | pairing open | 32 | attempt 32 bytes. See chapter 10 |
| 0x0014 | PairNo | Input | pairing open | 1 | why PairEnd |

0x0018 to 0x001F are kept for chapter 11.

### Pointer, keys, playing

| Number | Name | Lane | Needs | Max | Fields and limits |
|---|---|---|---|---|---|
| 0x0100 | PointerMove | Input | Control | 8 | dx ±4 · dy ±4. In 1/256 pixel, to the right and down, each at most 1,048,576 either way |
| 0x0101 | PointerTo | Input | Control | 9 | screen 1 · x 4 · y 4. See "Position" |
| 0x0102 | PointerButton | Input | Control | 2 | button Button · down yes/no |
| 0x0103 | Scroll | Input | Control | 8 | dx ±4 · dy ±4. 120 is one notch, each at most 1,048,576 either way. Above 0: dy is the wheel turned away from the person and shows what is further *up*, dx shows what is further to the *right* |
| 0x0104 | Key | Input | Control | 3 | usage 2 · down yes/no. USB keyboard number, 0x04 to 0xE7: the place of the key, not its letter |
| 0x0105 | Type | Input | Control | 4100 | text private text ≤ 4096. For letters a keyboard may not have |
| 0x0106 | LetGo | Input | Control | 0 | nothing. Lets go of every key, button and pen that this device holds over this connection, and ends its pen stream |
| 0x0107 | Media | Input | Media | 1 | key MediaKey |
| 0x0108 | Volume | Input | Media | 2 | level 2. 0 is silent, 1,000 is full, more is refused |
| 0x0109 | HaveLetGo | Input | paired | 5 | stream maybe 4. "I let go of everything you held over this connection." The pen stream that ended, if there was one. See chapter 6, 5 |

A click is down and up. A drag is down, moves, up. A held key is one "down"; the computer makes the repeats.

**Position.** The pixel is the whole part of x × width ÷ 4,294,967,296, counted from the screen's left edge; the same
downwards with the height. Where the system takes finer positions, keep the fraction. Examples: x 2,147,483,648 on 1,920
pixels is pixel 960; x 4,294,967,295 on 1,920 is pixel 1,919; x 1,000,000,000 on 2,736 is pixel 637. To name the middle
of pixel p, send the whole part of (2p + 1) × 2,147,483,648 ÷ width.

**What the receiver does not have.** A receiver ignores a button it does not have. It never turns it into another, unless
the owner's layout says so. The point is still drawn. The same holds for the eraser, the lean and the turn.

### Pen

| Number | Name | Lane | Needs | Max | Fields and limits |
|---|---|---|---|---|---|
| 0x010A | PointerTrack | Input | Control | 18 | seq 4 · mark 4 · stays yes/no · screen 1 · x 4 · y 4. Since 1.10. See "Movement that may be lost" |
| 0x010B | IfLost | Input | Control | 1 | on yes/no. Since 1.15 |
| 0x010C | Bar | Input | Control | 4100 | act BarAct · what private text ≤ 4096. Since 1.18. See "The key bar". `what` is empty for Mask and Lock and never for the others |
| 0x0140 | Pen | Input | Pen | 1400 | stream 4 · first 8 · screen 1 · points up to 64 Point. At least 1. `first` is the number of the first point here; `first` plus the number of points must fit in 8 bytes, or it is refused |
| 0x0141 | PenGone | Input | Pen | 12 | stream 4 · points 8. How many points it had. For any stream but the present one it does nothing |

**A point** is 21 bytes. `at_us`: microseconds since the stream began, never backwards, also not from one message to the
next. `x`, `y`: see "Position". `pressure`: 0 to 65,535, and 0 while hovering. `tilt_x`: lean to the right above 0, to
the left below. `tilt_y`: lean *towards* the person above 0, away below. Both in hundredths of a degree, at most 9,000
either way. `twist`: turn about its own length, clockwise as the person sees it from above, 0 to 35,999 hundredths of a
degree. `flags`, added together: 1 touching, 2 side button, 4 second side button, 8 eraser, 16 lean is known, 32 turn is
known. Any other flag makes the message broken, and it is refused. When a pen cannot say its lean, as some cannot while
hovering, flag 16 is off and the lean is 0, so "upright" and "unknown" are never confused; the turn likewise. A point
that breaks one of these rules is refused.

A **stream** runs from the pen coming into range until it leaves; its number goes up each time. Its points are numbered
from 0. Every point is sent, none is ever dropped to catch up. The receiver draws each point once; if one is missing or
time runs backwards it lifts the pen, draws nothing more of that stream, and waits for the next (`pen::Track`). After a
cut the sender begins a new stream; it does not join two strokes. **Begin a new stream before 71 minutes**, when the
time field is full, at a moment when the pen does not touch.

So a stroke can come late, never crooked, **up to two seconds**. After two silent seconds (chapter 6) the stroke
ends where it was, and what the pen draws next begins a new one.

0x0142 to 0x017F are kept for the pen (Part 2: telling the phone which points are already on the picture).

### Edge hopping

| Number | Name | Lane | Needs | Max | Fields and limits |
|---|---|---|---|---|---|
| 0x0180 | HopIn | Input | Control | 18 | req id · edge Edge · screen 1. The edge it comes in by |
| 0x0181 | HopOut | Input | answer | 21 | req id · edge Edge · along 4. The edge it left by, and where along it (0 is left or top, 4,294,967,295 the other end). Ends the visit |
| 0x0182 | HopEnd | Input | Control | 16 | req id. Ends the visit, and lets go of everything held over this connection |

### Screens and focus

| Number | Name | Lane | Needs | Max | Fields and limits |
|---|---|---|---|---|---|
| 0x0200 | ScreensAsk | Talk | Control or Pen | 16 | req id |
| 0x0201 | Screens | Talk | answer | 512 | req id · screens up to 16 ScreenShape. At least 1 |
| 0x0202 | FocusWatch | Talk | Focus | 16 | req id. Runs until `Cancel` |
| 0x0203 | FocusNow | Talk | answer | 600 | req id · program text ≤ 128 · title text ≤ 256 · full_screen yes/no. The title is private: never logged. Does not end the request |
| 0x0204 | FieldNow | Talk | answer | 32 | req id · field TextField · seq 8. Since 1.1. Answers `FocusWatch`: sent at its start and at each change. `seq` rises at every move of the focus and every click or key made at that computer, so the watcher knows whether text it sent may still be replaced. Never the field's contents. Does not end the request |
| 0x0207 | WallWatch | Talk | Screen | 16 | req id. Since 1.5. Runs until `Cancel` |
| 0x0208 | WallNow | Talk | answer | 65556 | req id · jpeg bytes ≤ 65536. Since 1.5. Answers `WallWatch`: at its start and at each change. A small preview of the wallpaper or home screen; empty when there is none to show. Does not end the request |
| 0x0209 | TextsWatch | Talk | Screen | 16 | req id. Since 1.6. Runs until `Cancel` |
| 0x020A | TextNotice | Talk | answer | 4900 | req id · notice 4 · app text ≤ 128 · who private text ≤ 256 · text private text ≤ 4096 · can_reply yes/no. Since 1.6. Answers `TextsWatch`, once a message. Never logged or stored. Does not end the request |
| 0x020B | TextReply | Talk | Screen | 4120 | req id · notice 4 · text private text ≤ 4096. Since 1.6. Answer that message with these words |
| 0x020C | TextReplied | Talk | answer | 17 | req id · ok yes/no. Since 1.6. Whether the words were handed to the app |
| 0x020D | PowerWatch | Talk | Screen | 16 | req id. Since 1.7. Asked only between own devices. Runs until `Cancel` |
| 0x020E | PowerNow | Talk | answer | 18 | req id · plugged yes/no · charge 1. Since 1.7. `charge` is 0 to 100, or 255 without a battery or when unknown. Answers `PowerWatch`: at its start, at once when the plug changes, and when the charge changes, then no more often than every 30 seconds. Does not end the request |
| 0x020F | Whereabouts | Talk | Screen | 1100 | relay text ≤ 256 · addrs up to 12 text ≤ 64. Since 1.8. Where the sender can be reached now. See "Finding each other after travel" |

### Omniclip

| Number | Name | Lane | Needs | Max | Fields and limits |
|---|---|---|---|---|---|
| 0x0205 | MediaWatch | Talk | Media | 16 | req id. Since 1.3. Runs until `Cancel` |
| 0x0206 | MediaNow | Talk | answer | 540 | req id · title text ≤ 256 · artist text ≤ 128 · playing yes/no · volume 1 · position_ms 4 · length_ms 4. Since 1.3. Answers `MediaWatch`: at its start and at each change. `volume` 0 to 100, 255 unknown. Does not end the request |
| 0x0210 | PadIs | Talk | Screen | 16400 | pad id · record private text ≤ 16_384. Since 1.11. Own devices only; see "Pads" |
| 0x0211 | AppsAsk | Talk | Screen | 16 | req id. Since 1.12. Own devices only |
| 0x0212 | Apps | Talk | answer | 64100 | req id · list private text ≤ 64_000. Since 1.12. See "Programs" |
| 0x0213 | KeyListen | Talk | Control | 256 | req id · label text ≤ 64. Since 1.13. Own devices only |
| 0x0214 | KeyListenStop | Talk | Control | 16 | req id |
| 0x0215 | KeyHeard | Talk | answer | 256 | req id · keys text ≤ 64 |
| 0x0216 | Introduce | Talk | Control | 1500 | who key · name text ≤ 64 · device DeviceKind · relay text ≤ 256 · addrs up to 12 text ≤ 64 |
| 0x0217 | ForgetKey | Talk | Control | 40 | who key · age_ms 8 |
| 0x0218 | BarWatch | Talk | Control | 16 | req id. Since 1.18. Own devices only. Runs until `Cancel` |
| 0x0219 | BarNow | Talk | answer | 64100 | req id · now private text ≤ 64_000. Since 1.18. Answers `BarWatch`: at its start and at each change. Does not end the request |
| 0x021A | BarIcon | Talk | answer | 33000 | req id · app text ≤ 128 · png bytes ≤ 32768. Since 1.18. Once for each program and watch. Does not end the request |
| 0x021B | BarSaid | Talk | answer | 300 | req id · act BarAct · error text ≤ 256. Since 1.18. It could not be done, in plain words. Does not end the request |
| 0x021C | MachineMark | Talk | own device | 32 | mark 32 bytes. Since 1.22. Not all zeros. See "Installed again" |
| 0x021D | Standing | Talk | own device | 41 | who key · own yes/no · age_ms 8. Since 1.22. See "A guest from now on" |
| 0x021E | Vouch | Talk | own device | 1800 | by key · who key · at_ms 8 · name text ≤ 64 · device DeviceKind · through up to 8 key · signature 64 bytes · relay text ≤ 256 · addrs up to 12 text ≤ 64. Since 1.22. `by` is not `who`. See "Introducing own devices" |
| 0x021F | Gone | Talk | own device | 49 | who key · age_ms 8 · seen_ms 8 · again yes/no. Since 1.22. See "Introducing own devices" |
| 0x0220 | Parted | Talk | own device | 9500 | by key · who key · at_ms 8 · guest yes/no · again yes/no · stays up to 32 Stays · signature 64 bytes · seen_ms 8 · age_ms 8 · told_ms 8. Since 1.23. `by` is not `who`; with an all-zero signature `stays` is empty. See "What stays when one goes" |
| 0x0221 | PadWhole | Talk | Screen | 64100 | pad id · record private text ≤ 64_000. Since 1.25. A pad too large for `PadIs`; own devices only; see "Pads" |
| 0x0222 | BrushAsk | Talk | Control | 8300 | req id · act BrushAct · which private text ≤ 8192. Since 1.25. Own devices only. `act` is not Now; see "Brushes" |
| 0x0223 | BrushSaid | Talk | answer | 64100 | req id · act BrushAct · said private text ≤ 64_000. Since 1.25. All does not end the request, the others do |
| 0x0224 | BrushPicture | Talk | answer | 33300 | req id · which private text ≤ 256 · png bytes ≤ 32768. Since 1.25. Does not end the request |
| 0x0225 | WebFind | Talk | Control | 600 | req id · site text ≤ 32 · words private text ≤ 400. Since 1.25. See "Searching a site" |
| 0x0226 | WebFound | Talk | answer | 300 | req id · here yes/no · error text ≤ 256. Since 1.25 |
| 0x0227 | FilmAsk | Talk | Control | 4200 | req id · act FilmAct · at_ms 4 · what private text ≤ 4096. Since 1.25. `at_ms` is 0 unless `act` is Seek. Watch runs until `Cancel`; see "Films" |
| 0x0228 | FilmSaid | Talk | answer | 64100 | req id · act FilmAct · said private text ≤ 64_000. Since 1.25. `act` is not Pictures. Watch does not end the request, the others do |
| 0x0229 | FilmPicture | Files | answer | 60100 | req id · name text ≤ 32 · left 1 · end yes/no · bytes bytes ≤ 60_000. Since 1.25. Ends the request with `end` and `left` 0 |
| 0x0240 | ClipOffer | Talk | ClipGive | 37000 | clip id · origin key · age_ms 8 · what ClipKind · size 8 · hash 32 bytes · held_by up to 32 key · text maybe private text ≤ 16384 · files up to 128 Entry · more yes/no. See below |
| 0x0241 | ClipHeld | Talk | ClipGive | 1100 | clip id · held_by up to 32 key |
| 0x0242 | ClipForget | Talk | ClipGive | 16 | clip id |
| 0x0243 | ClipWant | Talk | ClipTake | 1200 | req id · clip id · path path · from 8 · seen maybe Seen. Answered with `Piece`. For text and pictures the path is empty and there is no `seen`; for a file as in `ReadFile` |
| 0x0244 | ClipFolder | Talk | ClipTake | 1200 | req id · clip id · path path · skip 4. Answered with `Folder`. An empty path lists the copied things themselves |

**What a ClipOffer must hold,** or it is refused as broken: at least one device in `held_by`. *Text:* maybe the text
itself; then `size` is its length in bytes and `hash` its SHA-256. *Picture:* a PNG; no text. *Files:* the first 1 to 128
copied files and folders in `files`, not what is inside the folders; `more` says whether there were more; no text;
`size` is the sum of the sizes listed; `hash` is SHA-256("joy portal clip files 1", origin, then `files` and `more` as
bytes exactly as in the message). `files` is empty and `more` is no for text and pictures.

### Browsing (read only: there is no message that deletes, moves, renames or writes)

| Number | Name | Lane | Needs | Max | Fields and limits |
|---|---|---|---|---|---|
| 0x0245 | ClipPaste | Talk | ClipGive | 48 | clip id · hash 32 bytes. Since 1.3. Put this clip, or the one with this content, on your clipboard now |
| 0x0280 | RootsAsk | Talk | Browse | 16 | req id |
| 0x0281 | Roots | Talk | answer | 20000 | req id · roots up to 64 Root |
| 0x0282 | FolderAsk | Talk | Browse | 1200 | req id · root 4 · path path · skip 4. An empty path is the allowed folder itself |
| 0x0283 | Folder | Talk | answer | 40000 | req id · entries up to 128 Entry · more yes/no · left_out 4. How many were left out because of their names |
| 0x0284 | FreshAsk | Talk | Browse | 17 | req id · shelf Shelf |
| 0x0285 | FreshList | Talk | answer | 40000 | req id · items up to 32 Fresh. Newest first |
| 0x0286 | SmallPicture | Talk | Browse | 1200 | req id · root 4 · path path · side 2. The longest side, 16 to 1,024 pixels. The path is not empty. Answered with `Piece`, a JPEG |
| 0x0287 | ReadFile | Talk | Browse | 1200 | req id · root 4 · path path · from 8 · seen maybe Seen. The path is not empty. When `from` is above 0, `seen` must be there and `from` at most its size. Answered with `Piece` |

**Pages.** A folder's list is sorted by name, compared byte by byte as UTF-8, so `skip` means the same to both. It is
read afresh for each page; if the folder changed in between, a name can come twice or be missing. The asker puts pages
together by name.

### Files

| Number | Name | Lane | Needs | Max | Fields and limits |
|---|---|---|---|---|---|
| 0x0300 | FileOffer | Files | SendFiles | 400 | req id · name file name · items 4 · bytes 8. 1 to 1,000,000 items, folders counted too |
| 0x0301 | FileStart | Files | SendFiles | 1200 | req id · item 4 · path path · folder yes/no · size 8 · changed_ms 8. Items count from 0. The path begins with the offered name and is never empty. A folder has size 0 |
| 0x0302 | FileFrom | Files | answer | 28 | req id · item 4 · have 8. Bytes already safe here |
| 0x0303 | FileData | Files | SendFiles | 65568 | req id · item 4 · at 8 · bytes bytes ≤ 65536. At least 1 byte. `at` plus their number must fit in 8 bytes, or it is refused |
| 0x0304 | FileEnd | Files | SendFiles | 52 | req id · item 4 · hash 32 bytes. SHA-256 of the whole file |
| 0x0305 | FileKept | Files | answer | 21 | req id · item 4 · ok yes/no. Kept, or send it again from the start |
| 0x0306 | FileDone | Files | answer | 16 | req id. Ends the transfer |
| 0x0307 | Piece | Files | answer | 65584 | req id · size 8 · changed_ms 8 · at 8 · bytes bytes ≤ 65536 · last yes/no. `size` is the whole size. `changed_ms` is that of the file, or of the file a small picture was made from; 0 for text and pictures of a clip. No piece reaches beyond `size`, and the last one reaches exactly to it. The last ends the request |
| 0x0308 | DropAsk | Talk | SendFiles | 25 | req id · screen 1 · x 4 · y 4. Since 1.4. Which folder is at this place of your screen? |
| 0x0309 | DropAt | Talk | answer | 280 | req id · sure yes/no · name text ≤ 256. Since 1.4. Not sure: nothing is to be sent there |
| 0x030A | DropInto | Talk | SendFiles | 32 | drop id · job id. Since 1.4. When that transfer has arrived it goes to the folder of that drop, never over another file |

`FileStart`, `FileData` and `FileEnd` are refused without a `FileOffer` on the same connection.

### Live screen (since 1.2)

| Number | Name | Lane | Needs | Max | Fields and limits |
|---|---|---|---|---|---|
| 0x0400 | WatchAsk | Talk | Screen | 22 | req id · screen 1 · max_width 4 · max_fps 1. Width at least 64, rate 1 to 120. Answered until `Cancel` or `Failed` |
| 0x0401 | Watching | Screen | answer | 1100 | req id · screen 1 · codec VideoCodec · width 4 · height 4 · config bytes ≤ 1024. Before the first picture, and again when the size changes |
| 0x0402 | Picture | Screen | answer | 32809 | req id · seq 4 · time_us 8 · key yes/no · size 4 · at 4 · bytes bytes ≤ 32768. A slice. At least 1 byte, `size` at most 8 MiB, the slice within it. Slices of one picture come in order, one after another |
| 0x0403 | PictureGot | Input | Screen | 20 | req id · seq 4. The picture is here, whole |
| 0x0404 | KeyAsk | Input | Screen | 16 | req id. Send a picture a decoder may start from |
| 0x0405 | WatchWishes | Talk | Screen | 18 | req id · hide yes/no · lock_after yes/no |
| 0x0406 | PointerAt | Input | answer | 25 | req id · x 4 · y 4 · visible yes/no. As in "Position". The pointer is not in the pictures |
| 0x0407 | PointerShape | Talk | answer | 65564 | req id · width 2 · height 2 · hot_x 2 · hot_y 2 · rgba bytes ≤ 65536. Width x height x 4 bytes, red, green, blue, solidness |
| 0x0408 | Feel | Talk | Control | 33 | req id · screen 1 · x 4 · y 4 · rx 4 · ry 4. Since 1.20. What would a press here take hold of, for a finger that reaches rx and ry to each side? Moves and presses nothing |
| 0x0409 | Felt | Talk | answer | 26 | req id · what Hold · x 4 · y 4 · full yes/no. Since 1.20. x, y: where a press really does it. Never says which window. A question that a newer one overtook gets `Failed` Busy |
| 0x040E | PointerIs | Talk | answer | 17 | req id · look PointerLook. Since 1.20. Belongs to the `PointerShape` that follows it |
| 0x040A | SoundAsk | Talk | Screen | 20 | req id · quiet yes/no. Since 1.14. Own devices only |
| 0x040B | SoundStop | Talk | Screen | 16 | req id |
| 0x040C | SoundState | Talk | Screen | 20 | req id · why 1 |
| 0x040D | SoundPiece | Screen | Screen | 1000 | req id · seq 4 · pcm bytes ≤ 960. A datagram |

`PictureGot`, `KeyAsk` and `WatchWishes` are taken only for a watch that runs. None of these ends the request.

#### Searching a site (since 1.25)

`WebFind` names a site the computer knows (`youtube`) and what to look for, never an address: the computer makes the
address itself and escapes the words. It brings the window that shows the site forward, leaves its full screen and goes to
the results in the same tab (`here` yes), or opens them in its usual browser (`here` no). `error` says in plain words why
it did neither. A locked computer does nothing.

## Joybot's AI (since 1.19)

| Number | Name | Lane | Needs | Max | Fields and limits |
|---|---|---|---|---|---|
| 0x0700 | Ask | Talk | Think | 64100 | req id · past up to 6 Said · words private text ≤ 16_000. At least 1 character, at most 4000. Own devices only |
| 0x0701 | AnswerPiece | Talk | answer | 4114 | req id · text private text ≤ 4096. At least 1 byte. Does not end the request |
| 0x0702 | AnswerEnd | Talk | answer | 17 | req id · why 1. Ends it |
| 0x0703 | AskStop | Talk | Think | 16 | req id. No more of it: ends the request on both sides |
| 0x0704 | ThinkWatch | Talk | Think | 16 | req id. Runs until `Cancel` |
| 0x0705 | ThinkNow | Talk | answer | 147 | req id · ready yes/no · model text ≤ 128. Answers `ThinkWatch`: at its start and at each change. Does not end the request |

See "Joybot's AI" below.

### Folders kept the same (since 1.17)

| Number | Name | Lane | Needs | Max | Fields and limits |
|---|---|---|---|---|---|
| 0x0800 | SyncTalk | Talk | own device | 60012 | line 8 · bytes bytes ≤ 60000. A frame of the folder service. No bytes: that line is over |
| 0x0801 | SyncData | Files | own device | 60012 | line 8 · bytes bytes ≤ 60000. At least 1 byte. The same, for contents of files |
| 0x0802 | FoldersHere | Talk | own device | 22100 | all up to 128 FolderHere. Since 1.24. The folders this device keeps, in place of what it said before |
| 0x0803 | FolderWish | Talk | own device | 89 | id id · who key · want 1 · n 8 · by key. Since 1.24. `want`: 0 not there, 1 there, 2 there, but only receiving. `n` is at least 1 |

*Own device* means every right there is, on both sides: they are neither taken from nor sent to anyone else. What is in
a frame is the folder service's own affair (`crates/sync`). Frames keep their order on each lane, and one that cannot be
sent ends the service's line to that device; none is left out.

**One line for each pair of devices, on one connection.** The device with the smaller key begins it on its newest
connection, with a number at random; the other follows the first `SyncTalk` whose number it has not seen, and answers on
that very connection with that number. All other frames are ignored. When the connection ends, the line ends with it.
When one side ends only the line, it says so with an empty `SyncTalk`, and the first device begins a new one after 2 s,
then after twice as long each time, at most 5 minutes.

**What is where (since 1.24).** Every own device knows which of them keeps which folder, and a folder can be put on any
of them, or taken off, from any other.

*What a device has* it says itself, with `FoldersHere`: at each connection, after a change, at most every 3 s and every
10 s when only numbers changed, and not while it rests. `how`: 1 the same, 2 only receives, 3 gives, 4 a safe copy; 0 with `now` 4: it does not
keep it yet and asks its person first (only what an own device offered it), and any other 0 is passed over.
`now`: 1 all the same, 2 working, 3 waits, 4 asks its person, 5 no room, 6 paused, 7 not found, 8 something is stuck,
9 still counting, so that nobody knows yet how much it is. `behind`: files still to come. There is no place in it and no
name of a file. A device speaks only for itself; of one that is away the last word counts, with its age.
Numbers that come with 9 are no count: until it is done the last finished one is shown, with its age, and if there was
none, that it is not known yet.

*What he wishes* is a `FolderWish`: this folder, on that device, yes, no, or only receiving. It is a state and not an
order. For each folder and device every own device keeps the newest one, on its disk, and tells it to each other own
device that has said another one or none; so it also reaches a device that was away for a month, through any other.
Newest is the highest `n`; at the same `n` "not there" counts before "only receiving", and that before "there". The `n` of
a new one is the time it was made, in milliseconds since 1970, but at least the highest known `n` plus one. An `n` further
than 2^30 (12 days) above the highest known and the present time counts as that much above them, so whoever says a huge
number does not have the last word. On a new connection all wishes go before the first `FoldersHere`: whoever hears of a
folder knows by then whether he wants it.

*Who does what:* a device that keeps the folder offers it to `who` or stops, if `who` is an own device of its own. `who`
itself takes it or lets it go; its files stay. All others only remember it and pass it on.

*What cannot be done from afar.* No message can name a place: a device takes a folder only into its own folder for that,
and asks its person if files are there. A folder that it kept before goes on where it lies, but wished from afar only if
all that lies there is as it was when it was let go: what was put there since is nobody's. What only receives, or was kept as a safe copy, takes part again only by a tap
on that very device, also after it was off in between or the app was installed anew: how a folder was kept is written
down inside it. A folder can only be switched if it is shared already. A device that was removed or made a guest is off
the map on every device that hears of it, and what was wished for it before means nothing any more, also when it is his
again; each finds that out for itself, and no "not there" is sent for it. What a removed device or a guest chose since
then does not count either, whoever passes it on, nor what is said to be `by` this device and was not: whoever hears
that says the wish it had once more, with a higher `n`.

### The lock screen from afar (0x0900 to 0x0901)

| Number | Name | Lane | Needs | Max | Fields and limits |
|---|---|---|---|---|---|
| 0x0900 | LockTalk | Talk | own device | 1205 | what 1 · bytes bytes ≤ 1200. Since 1.21. One step of the lock screen from afar |
| 0x0901 | LockPiece | Screen | own device | 65556 | bytes bytes ≤ 65552. Since 1.21. A sealed piece of the lock screen's picture; no bytes: the ask for the next one |

Between an own device and a computer whose lock screen service is put in (`LOCKSCREEN.md`). What is in a step is that
service's own affair (`crates/lockscreen`): the two keys swapped, a fresh 32 bytes between the two machines (never shown to anybody; not the pairing number), a handshake, sealed presses, what
shows. Portal only carries: whatever is typed is sealed between the device and the service, and neither Portal nor
anyone on the way can read it. A computer with no such service answers every step with "none" and nothing else happens.

### The file explorer on another own device (since 1.25; 0x0A00 to 0x0A02, kept to 0x0A0F)

| Number | Name | Lane | Needs | Max | Fields and limits |
|---|---|---|---|---|---|
| 0x0A00 | FilesAsk | Talk | own device | 60020 | req id · bytes bytes ≤ 60000. At least 1 byte. What is asked, in JSON |
| 0x0A01 | FilesSaid | Talk | own device | 60021 | req id · end 1 · bytes bytes ≤ 60000. A piece of the answer in words. end: 0 more comes, 1 that was all, 2 no, and why |
| 0x0A02 | FilesBytes | Files | own device | 60021 | req id · end 1 · bytes bytes ≤ 60000. A piece of the answer in bytes. end: 0 more comes, 1 that was all |

These, and only these, can name a place on another device, and only between two devices that are each other's own. "No
message can name a place" stays for folders kept the same. Who is asked works every path out itself, inside the folders
and drives its own explorer shows, with the refusals it has at home: no way up, no link, no system folder, nothing of
Portal's own. What can be asked (`do`), and nothing else:

- `look`: `files_home`, `files_list`, `files_folders`, `files_kinds` as its own page gets them, and `files_seen {path}`:
  only the `print` a list of that folder (no path: of the newest files) has now, for asking whether what stands on the
  page is still so. Who sends no `print` with its lists is not asked. `picture`,
  `picture_bytes`: a small picture of a file, as its own page gets it.
- `put {offer, sizes, to}` (the size of each thing, null for a folder): come for these things and copy them into that folder. Answers `{job}` at once. **Nothing is
  pushed**: the device asked comes for them with `things {offer, i, rel, each}` and `bytes {offer, i, rel, from}` (at
  most 4 MiB each), or `many {offer, files: [[i, rel]]}` for up to 64 files of at most 256 KiB (answered with a length in
  4 bytes, a JSON list of what each looked like before and after it was read, null where it is to be asked for by itself,
  and the bytes in a row), which the offering device answers for that offer, that device, and those things only. It writes
  beside the place, reads the copy back, and gives it its name when it is whole. A taken name gets a number.
- `done {offer}`, then `report {offer}` the other way: what was done, with the size and SHA-256 of every file as read
  back. In a move the offering device reads each original again, compares, and only then puts it into its own bin.
  What changed meanwhile, or did not go whole, stays.
- `put` with `again` (the cut job over there) and `gone` (places in the list not to ask for): goes on where that job was
  cut. The device asked knows by its own diary what it has, reads those copies once more, and asks only for the rest. Only
  for the device whose job it was, and not when it was taken back. The report names the sums of both, so that a move's
  originals are compared as ever. `give` with `again` does the same for what was asked for.
- `give {key, from, how, to}`: the device asking wants these things into that folder of its own. The device asked then does
  a `put` to it, exactly as above and with the same refusals, so a move's originals go into the bin where they lie, and only
  after the copy was compared. `given {key}`: how far that is, as `files_job` says it. `stop {offer}` ends it. Only for the
  device that asked.
- `going {job}`: whether that job still runs. `undo {job}`: what that job put there goes into the bin there, each thing
  only if it is as it was put. Only for the device whose job it was. For what was asked for
  with `give`, the originals come out of the bin first; if one cannot, what was got stays.

Nothing in this list renames or opens anything on the device asked, or moves it about there; the one thing that can leave
it is the original of a `give` that is a move, into that device's own bin. After a cut the fetching goes on
where it was, for up to ten minutes; then it ends, its half file is removed, and every original is where it was. When
either of the two stops being the other's own device it ends at the next piece. A device asks at most 16 at a time; one
more is answered "busy".

### Kept free

0x0500 to 0x05FF phone's clipboard and power · 0x0600 to 0x06FF links into art programs
(Krita) · 0x0706 to 0x07FF agents. Nothing is designed for these yet.

## 8. How each piece uses them

**Sending files, and carrying on after a cut.** `FileOffer`, then for each item `FileStart`. The receiver answers
`FileFrom` with how much it already has (0 at first); the sender sends `FileData` from there, then `FileEnd`; the
receiver checks the fingerprint and answers `FileKept`. **A folder is answered with `FileKept` at once**; nothing else
follows for it. After the last item the receiver answers `FileDone`. The sender may have up to 16 items started and not
yet kept, so many small files do not each cost a wait. One more is answered with `Failed` (busy).

- After a cut the sender sends the same `FileOffer` again, with the same `req`, on the new connection. The receiver
  remembers the transfer *by sender and `req`* and says with `FileFrom` where to go on. Items already kept are answered
  with `FileKept` at once; a transfer already finished with `FileDone`.
- If size or change time differ from before, the file changed: the receiver begins that item again from 0. The
  fingerprint at the end catches what that misses, and the item is sent again.
- **"Send it again" means a new `FileStart` for the same item, at most 3 times. Then the receiver answers `Failed`
  (changed)** and the owner is told that the file never stayed still.
- Unfinished files lie in a hidden place inside the receive folder's disk and get their real name only when the
  fingerprint is right. An existing file is never overwritten: the new one becomes "name (2)".
- "Already safe" means written to disk, not just received. Both sides keep unfinished transfers over a restart, and the
  receiver drops one after 14 days without a sign of the sender.
- The receiver stops a transfer with `Failed` (stopped), the sender with `Cancel`. A sender who stopped one while the
  other was away sends `Cancel` when it is back.
- The receiver checks free space at `FileOffer` and answers `Failed` (no space) before any byte is sent.

**Reading a file from another device.** The first `ReadFile` may carry the size and time from the list as `seen`; to go
on after a cut it must carry those of the `Piece`s already here. If the file is different now, the answer is `Failed`
(changed) and the asker begins again from 0. If it changes while it is being read, the holder stops with `Failed`
(changed) too. An asker never joins pieces whose size or time differ.

**Omniclip.** The newest copy anywhere is what pastes. An offer says *how long ago* the thing was copied, worked out at
the moment of sending; the receiver counts back from its own clock, so no two clocks have to agree. Equal content (same
`hash`) is shown once, with all devices that hold it, at the newest time; ties go to the higher clip id. Text up to
16 KiB comes with the offer; the rest shows at once and is fetched with `ClipWant`: at once when it is the newest copy
(so that it pastes), else when asked for. A picture is a PNG, at most 32 MiB and 40 million pixels, fetched the same way;
a text at most 16 MiB. Nothing is used unless its `hash` is the offered one. Offers go only to
devices that have the ClipTake right here. Something marked as a password is **never** offered, not even as "a hidden
item": in the code an offer cannot be made without `NotSecret::check`. It cannot recognise a password nobody marked.

- **A device offers only what was copied on itself** (`origin` is the sender) and ignores an offer with another origin.
  Otherwise B could pass on to C what A never allowed C to see. The price: C hears of A's clip only when it meets A. The
  door checks it, going out and coming in: `Refused` (not allowed). An offer with the id of another origin's clip is
  ignored.
- `held_by` begins with the origin. When a device has fetched all of a clip, the origin adds it and sends `ClipHeld` to
  the others. Only the origin's `ClipHeld` counts: the door refuses one for a clip that its sender has not offered over
  this same connection (it remembers the last 256). **So on every new connection a device offers its clips again, with
  the present `held_by`, before any `ClipHeld`;** also when the older connection is still there.
- `ClipForget` counts from any device with ClipGive and for any clip, so that the owner can take a slip back from
  whichever device is at hand. It goes to all connected devices; the origin then no longer offers the clip.
- **Forgetting is said again.** Where the owner forgot a clip, that device keeps its id (the last 128) and sends
  `ClipForget` again each time it meets a device that lets it, before its own offers. So a device that was asleep hears
  it too. Whoever was told keeps the id as well (the last 128) and ignores a late offer of it, but does not pass it on:
  only the device where the owner did it says so.
- **What outlives the app.** Only a clip its owner pinned on this device may be written to disk, sealed with a key kept
  where the device key is, and removed at once when unpinned, deleted or forgotten. A secret is never written. Nothing of
  this is on the wire: limits and lapsing are each device's own.
- The fingerprint of a text or picture fetched with `ClipWant` **must** be checked before it is pasted.
- **Copied files** are read like an allowed folder that holds just the copied things: `ClipFolder` lists, at most 128
  entries in one answer, with `more` when there are others; `ClipWant` reads one file. Both need the same right as the
  clip itself (ClipTake), follow the same rules for paths as files do, and are answered **only while this clip is in
  the list of the device it was copied on**: when it was deleted there or has dropped out, the answer is `Failed` (not
  found). They are fetched only when somebody uses them, never by themselves.
  Nothing outside the copied files and folders can be reached, also not through a shortcut, link or junction inside
  them: whoever opens a file follows none that leads out. More than 128 copied things are listed with `ClipFolder` and
  an empty path.

**Live screen.** The watcher asks `ScreensAsk` for the arrangement, then `WatchAsk`. The computer answers `Watching`,
then pictures. A decoder that lost its place sends `KeyAsk`. To act where it sees, the watcher sends `PointerTo` with
the same fractions; `PointerAt` comes back. **Old pictures are never queued:** the computer makes the next picture only
when the earlier ones have nearly gone (it judges by `PictureGot`), so a slow link gets fewer and softer pictures and
never late ones, and lane 0 is never behind them. It binds to the connection that asked: there is no second path.
`WatchWishes` hide covers the far screen; a key combination on that computer's own keyboard takes the cover away and
ends the watch with `Failed` (stopped). `lock_after` locks it when the watch ends, however it ends, except by that
local way out. Only the right `Screen` lets a device watch.

**Controls and layouts.** A layout runs on the phone and sends only ordinary messages: `Key`, `PointerMove`,
`PointerButton`, `Scroll`, `Type`, `Media`. There is no message that starts a program or runs a command, so a layout
from a stranger can do no more than hands on a keyboard can. (That is still a lot: show what it does before first use.)
Which layout shows comes from `FocusNow`. Pop-ups and save boxes are left out by the computer that reports.

**Hopping.** The computer with the real mouse asks `ScreensAsk`, and sends `HopIn` when the pointer crosses over, then
ordinary pointer and key messages. The visited computer sends `HopOut` when the pointer leaves again, or the first
sends `HopEnd`. The first computer lets go of everything over there before it hops away, and waits until no button is
down. If the connection is lost during a visit, or `Failed` comes, the pointer comes home at once.

## 9. What the engine offers and tells

The engine never draws. The shapes are in `crates/contract/src/engine.rs`; each piece makes its own ones work.

**A screen can ask:** open or shut pairing · pair with a device · answer the number, with what that device may do ·
remove a device · change its rights · whether unknown callers are told that they are not paired · which servers to use
away from home · send files · stop a transfer · choose the receive folder · choose folders that may be browsed · send
any message to a device · hopping on or off.

**It is told:** an unpaired device is nearby (without a name) · show this number · paired, or not and why, or taken back
just after · a device is here (direct or relayed), being looked for, asleep, on a wrong version, or does not have us in
its list · what we may do there · a transfer waits, moves on, is done or failed · something arrived · the clips changed
· another device's answer or news.

**Away from home** (`Ask::Far`) two servers can help, and each is a setting of its own: the **relay**, which passes on
encrypted bytes when there is no straight way, and the **look-up server**, which says where a device can be reached now.
Each is *off*, *the free one* of the iroh project, or *one of our own*: an `https://` address and, if it wants one, an
access key. The key is kept like a password and never logged. When both are off, or our own, **nothing may reach the
iroh project's servers**; `net` must prove that with a test. No published message depends on a server, so they can change
at any time. Which setting a fresh Portal begins with is the owner's to say; until then it is *off*. What the free servers are fit for:
`LICENCES.md`.

### The file pages' own calls

Calls of this device's pages (`files_…`), not messages. An answer is `{ok, data}` or `{ok: false, error}`, the error in
words for him. Another own device is named with `device`; where it is not said, a call is for this device only. What can
be done is in `can` of `files_home`, and a page offers only that.

| Call | What it does |
|---|---|
| `files_home {device?}` | `folders`, `recent`, `can`, and, of this device only, `unfinished` and `emptied` (below) |
| `files_put {from, to, how}` | `how`: copy, move, link. Answers `{job, how}` at once. `from`: paths, or `{device, path}` all of one device; `to`: a path or `{device, path}`. One of the two is always this device |
| `files_cancel {job}` | Ends it. What is whole stays and can be taken back |
| `files_undo {undo}` | One step back for the whole job, on both devices, both tries of one that was carried on. Answers `{back, stayed}`. "cannot be reached right now" in the error: it may be tried later |
| `files_unfinished {seen?: [id]}` | What closing the app cut: `[{id, what, first, count, to, from?, undo?, again}]`. Those in `seen` are not told any more. `from: {device}` when it was to come from there |
| `files_again {id}` | Carries such a job on: the same kind, every refusal and comparing of the first time, nothing that has arrived is sent twice. Answers as `files_put`, with a new job; the old one can then be neither carried on nor taken back by itself |
| `app_share_files {files}` | The system's share sheet with these files, paths or `{device, path}`, up to 500, all of one other device at most. Files only, and one that may not be shown stops all. Files here: `{shared: true}` once the sheet is open. Files of another device: `{job}` at once; they are fetched, and the sheet opens by itself at the end if he is still in the app. Nothing leaves before he taps in the sheet |
| `app_share_files {job}` | The sheet for what that job fetched, when he was somewhere else at its end, or once more: for a day, or until Joy Portal is started anew |
| `files_deleted {sort?: "size"}` | Recently deleted: `{items, count, bytes, as_of}`, the last first, or the largest. Each with `until`: when it goes by itself (ms) |
| `files_restore {items: [id]}` | Back to where each lay |
| `files_empty {items: [id]}` or `{all: true, as_of}` | **Gone for good, no way back: a page asks once before.** `all` is what was there at `as_of`. Answers `{gone, bytes, failed}` |
| `files_emptied_seen {}` | He was told what `emptied` says |

`can` of this device: `move`, `copy`, `rename`, `new_folder`, `undo`, `bin`, `deleted` (a bin of our own, which the calls
above are for; Windows has its own), `open`, `link`, `drag`, `fetch` (things of another device can come into a folder
here), `share`. `can` of another device: `copy` (things can be put there), `copy_out`, `move_out` (things can come from there; a
move only where it has a bin), `share`. Where `share` is missing, as on Windows, a page leaves the button out.

`unfinished[].again` is false while the other device is away or no longer his, and when none of the things is there any
more. Things on another device are not looked at for this: `files_again` then says it.

| Event | When |
|---|---|
| `files_job {job, what, from?, to, name, done, total, state}` | While it goes, and once at its end. `state` is `moving` until then: `done`, `stopped` or `failed`, with `count`, `kept_both`, `failed: [{path, why}]`, `undo?`, and `again?`: the id for `files_again` when the other device was lost |
| `files_job {job, what: "share", from, name, done, total, state}` | The same for files fetched to be shared; `files_cancel` stops it. No `undo`, no `again`: nothing of his was changed. `done` comes with `shared`: `true`, the sheet is open; `false`, he was not in the app, so the page offers the button for `{job}`. One file that does not arrive, and nothing is shared (`failed`). What was fetched is let go after a day |
| `files_changed {device, path}` | What is in that folder is not what it was; an empty path: anywhere on that device |
| `files_emptied {old?, room?}` | Something went out of Recently deleted by itself, each `{count, bytes}`: after 30 days, or the oldest because room was short (never what was deleted within the last day). The same is in `files_home.emptied` until `files_emptied_seen` |
| `files_preview_ready {device, path, side, …}` | The small picture that `files_preview` said to wait for |

## 10. Safety

### Pairing

Both devices connect with their own keys first, encrypted. Call them A (asks) and B (its owner has opened pairing).
SHA-256(x, y, …) means: over all of them, one straight after the other.

1. A → B `PairAsk`: a fingerprint: SHA-256("joy portal pair commit 1", key A, key B, word A). Not word A itself.
2. B → A `PairWord`: word B, 32 random bytes.
3. A → B `PairShow`: word A. B checks it against the fingerprint.
4. Both show six figures: the first 8 bytes of SHA-256("joy portal pair number 1", key A, key B, word A, word B), as a
   number, modulo 1,000,000, with zeros in front.
5. The owner compares and says yes **on both devices**, and on each chooses what the other may do. `PairYes` goes over.
   It carries SHA-256("joy portal pair attempt 1", key A, key B, word A, word B), which says *which* numbers were
   compared. A `PairYes` for other numbers means nothing, also when no numbers are on the screen yet.
   A device saves the other only when it has *both* its own owner's yes and the other side's, for the same numbers.

**The number is only for comparing.** The keys are the devices' own and exist before it. Someone who knows or guesses
the number has nothing. Someone who sits in between holds other keys, so the two numbers differ except with a chance
of one in a million, and must have committed before seeing the other side's word, so cannot try numbers out.

Why yes on *both*: if only B asked its owner, A would believe a thief in between who simply answers "yes".

**How it ends.** Opening pairing, or asking, starts two minutes that nothing makes longer. It serves **one** attempt,
good or bad. So a stranger gets one guess per opening and cannot nag. (They can spoil an attempt; the owner opens it
again.) A No always ends it, also after a yes, and is sent over the connection the attempt runs on. So do time running out and leaving the screen. A closed
connection ends it on both sides. **Beginning a new pairing while one is running first ends that one,** as leaving the
screen does, and its `PairNo` goes to the device it was with. The two minutes also run when that device is not
connected. The screen hands back which number it showed (`attempt`) with the owner's answer, so a tap meant for one
number cannot count for the next.

**When No and Yes cross.** A says yes, then no, and just then B says yes: B has both yeses and saves A before A's No
arrives. **No message can prevent that.** So B's screen must show the No that comes just after, and offer to remove A
again (`Step::TakenBack`, `News::PairTakenBack`). B never removes A by itself. It shows this for two minutes after
saving, and only if the No belongs to the same numbers: `PairNo` does not name them, so it counts for the last `PairYes`
that came over the same connection. A No that belongs to an earlier attempt does nothing: it comes
over a connection on which another attempt ran last. (`PairAsk` begins an attempt on its connection. The end of a
connection ends a pairing only if it runs there.) Until the owner decides, A may
do on B what B's owner has just allowed; B may do nothing on A.

**When one side saved the other and the other did not.** No way of sending messages can make the very last one certain:
if the line is cut just then, or time runs out while it is under way, one device may have saved the pairing and the other
not. Nothing is open that should not be: the one that saved had both yeses, and the one that did not lets nobody in. It
heals like this: the first says `Hello` when they next meet, the other answers `NotPaired`, and the first **shows** that
and offers to pair again. Nothing is removed or added without the owner. Pairing again works while one side still has
the other in its list. (Where the owner has switched that answer off, the first can only show "it does not let this
device in" after three calls that ended at once.)

### What a paired device may do

| Right | Lets it | New device | "This one is mine too" |
|---|---|---|---|
| Control | pointer, keys, typing, hopping, see the arrangement of screens | off | on |
| Pen | draw, see the arrangement of screens | off | on |
| Media | volume and playing | off | on |
| SendFiles | put files in the receive folder, nowhere else | **on** | on |
| ClipGive | add to this device's omniclip, and take away from it | off | on |
| ClipTake | see and fetch this device's clips, copied files too | off | on |
| Browse | see the folders the owner allowed | off | on, but no folder is allowed until the owner picks one |
| Focus | know which program is in front | off | on |
| Screen | see a screen live, cover it and lock it afterwards | off | on |
| Think | ask this phone's AI through Joybot | off | **off** |

Rights are kept per device, count from the very next message, and work in both directions: we also do not *tell* a
device what it may no longer see, even if it asked before.

**One place.** Only `Door::check` can make an `Allowed`, and code that acts must take an `Allowed`. Do not write an
action that takes a bare `Message`.

### Removing a device

Its key goes from the list at once. If it is connected, what it holds down is let go, it is told once (`Going`, removed),
and the connection closes. Unfinished transfers, watches and its folder of half-received files go. From then on it is a
stranger; if it says `Hello` it hears `NotPaired` (at most once a minute). It must pair again from the start. Removing
is per device: a stolen phone must be removed on every computer. What it already received stays with it.

### Repeats

The encrypted connection stops repeats from outside. On top of it every message has its number: an old number is not
acted on, a missing one ends the connection. Pairing words are new each time.

### Relays and finding each other

A relay passes on encrypted bytes. It **cannot** read or change anything: names, keys pressed, files, clips.
It **can** see both devices' public keys and internet addresses, when they talk, for how long, and how much. From
the rhythm of small packets it could guess that someone is typing or drawing. It can refuse to work.

At home a device says only "key so-and-so is at this address", never a name. The key stays the same, so someone on the
same Wi-Fi can tell that a known device is present. If a look-up service on the internet is used, it learns key and
addresses too; see `LICENCES.md`.

**Finding each other after travel (since 1.8).** No look-up server is used and nothing is published. Own devices tell
each other where they are, with `Whereabouts` (0x020F, Talk, needs Screen, at most 1,100 bytes: relay text ≤ 256, up to
12 addresses of text ≤ 64), at each connection and at each change, over the encrypted connection only. It is sent only
to a device we call our own, and taken only from one. The receiver keeps one entry per paired device on disk, the newest
replacing the old, and takes a relay only if it is one of the relays it is itself set to use, so a message can never
send it to a server of somebody else's. A caller tries the last known addresses, home discovery, and **every relay of
its configured set** at once: the other device is at one of them. Removing a device removes its entry. Two devices that
are set to different relays of their own cannot meet this way.

### The log

The engine writes: time, a device's short number (first 4 bytes of its key), connected / ended and why, direct or
relayed, the *kind* and size of refused messages, transfer sizes and speeds. It **never** writes: typed text, keys
pressed, clips, file contents, file and folder names, window titles, pairing numbers and words, whole keys, access keys
of servers, addresses of folders. `{:?}` on a message prints its kind only, so a careless log line gives nothing away.

### Attackers considered

| Who | What stops them |
|---|---|
| A stranger on the same Wi-Fi who listens | Encryption from the first byte |
| … who connects | Closed out before a single body is read. If it says `Hello` it is told that it is not paired, and so learns that Portal runs here, no more |
| … who sits in between while pairing | The two numbers differ |
| … who answers at a paired device's address | Wrong key: the connection is never made |
| … who records and repeats | New keys per connection; message numbers |
| A relay, or who runs it | See above |
| A paired device that has gone bad | Its rights; limits on size, number and paths; no delete, no run |
| A paired device with broken software | The same, and only its own connection suffers |
| A shared layout made by a stranger | It can only send ordinary input |

### Not protected against

- **Someone holding an unlocked paired device.** They are the owner, until it is removed.
- **A device with "mine" rights that is taken over.** Control means typing, and typing can do anything on that computer.
- **Bad programs already running on a computer.** They can read the clipboard and files without Portal.
- **A file that is itself harmful.** Portal delivers it and never opens it. On Windows it should carry the usual
  "came from another computer" mark.
- **Someone who jams the Wi-Fi**, spoils pairing attempts, or fills the disk from a paired device up to its free space.
- **Who talks to whom, when and how much.** A relay or network can see that.
- **An owner who says yes without comparing.**
- **Keys on a stolen computer's disk**, beyond what Windows or Android protect. Part 1 must use their key stores.

## 11. "Nobody pairs twice": Joy Creator's present phone pairing

Read in Joy Creator at `0a361f6c4` (25 December 2026).

**How it works now.** Both phones make a throw-away key pair (P-256) and swap public halves, the asker's after a
SHA-256 fingerprint. Both show **four** figures. The secret is HMAC-SHA256 over the key agreement, 32 bytes. Each phone
stores, in the app's private settings `joy_fleet`: its own random id (`me`, 32 hex signs), the phones that may use it as
a camera (`bases`: id, name, secret) and its own cameras (`cams`: id, name, secret, address). A request is signed:
HMAC-SHA256(secret, server run + "\n" + method and address + "\n" + count). Answers are locked with AES-GCM. The door is
open only while "Join as a camera" is on the screen. Joining phones only: **no computer has ever been paired with it.**

**Its connection cannot carry Portal.** The phone's name, id and every request go over the Wi-Fi unencrypted; it works
only while one screen is open, on the same Wi-Fi, for camera requests.

**Its saved pairings can be recognised, but must not open Portal's doors.** Three reasons:

1. The owner said yes to "use this phone as a camera". That is not a yes to typing, files or clips.
2. Only the camera phone asks its owner. The asking phone shows the number but has nothing to confirm: it joins when
   the other side says yes. Someone in between could answer that yes themselves. So a secret in `cams` is not proof
   enough for more than a camera. (Worth fixing in Joy Creator whatever Portal does.)
3. Four figures, one chance in 10,000 per try, against Portal's one in a million.

**So this is the plan, and it is honest about its limit:**

- **Camera use carries over with no new pairing.** On Portal's encrypted connection both phones prove that they hold the
  old secret, tied to their Portal keys. With K = HMAC-SHA256(secret, "joy portal carry key 1") each sends
  HMAC-SHA256(K, its role · key A · key B · word A · word B), words random and new. The secret itself is never sent, and
  someone in between fails because the keys differ. The other phone is then known *as a camera only*, with every right
  in chapter 10 off. "Camera" becomes a ninth right when that piece is built.
- **Anything more needs Portal's own pairing, once** per pair of devices. Computers need it anyway.

**Replacing it in one step,** when Portal's pairing has proved itself: one Joy Creator version (a) opens carry-over for
its saved phones, (b) sends camera requests over Portal, (c) after both sides have confirmed, deletes the old secret,
and (d) no longer starts the old server. Phones that were never updated show "update Joy Creator on that phone". There
is no time in which both ways are open for the same phone.

Not built yet: numbers 0x0018 to 0x001F are kept for it, because the Android room comes last.

## What was played (Omniplay)

Each device keeps its own list, at most 50, of what played on it and what its own devices told it by `MediaWatch`
(asked of each own device that is online, never while resting). Nothing else is sent, and nothing leaves the device.
**Nothing is timed for it.** A shell that hears its players' own notices calls `playing_changed {}` at each change (play,
pause, track, seek, player switched); from the first call on, the engine reads the player only then, when a device starts
listening, and on `plays`. A shell that never calls it is read once a second only while a device listens and this one is
not resting. The volume has no notice: listeners learn it with the next change.
Where the engine cannot read the player (Android), the shell says it instead, at each notice:
`playing_is {title, artist, playing, position, length, volume?}` (ms; an empty title when nothing plays). The engine then
never reads it, lets the position run on by itself while it plays, and offers no `here` there. Android says it from
`PortalPlaying`, only while the owner gives notification access, and again after each start of the engine. An own device is asked once a connection; one that cannot say is let be.
`plays {}` gives `[{id, device ('' is this one), title, artist, at, position, length, here}]`, times in ms, newest
first; the event `plays` carries the same list when something starts or stops. `here`: this device has that very title
and artist paused right now, so `play_on {id}` can go on with it; nothing is ever opened or searched for. `plays_clear {}`
empties the list here; removing a device drops its rows. A browser that hides a private window's title ("... is playing
media") is not listed; the system does not otherwise say that a window is private.

## The crossing notice (Windows app)

The program calls the notice page's `__cross({side, text, mode, color})`: `mode` is `there` (our mouse is on the other
computer), `home` (it is back) or `visit` (another's mouse is here); `color` is that other computer's own color
(`#rrggbb`, the middle of its gradient), left out when it has none.

## A device that goes silent

While another device is **in use** (something was done there in the last 10 s, its screen is watched, something is held
there, or the page said `using {to, on: true}` for a control page in front) it is sent `Ping` every 500 ms and its
`Pong` is due. When nothing at all has come from it for `1200 + 3 x round trip` ms (1.5 to 4 s) since a question, its
entry in `devices` gets `state: "offline"` and `quiet_ms` (how long the answer has been missing), though the connection
stands for up to 15 s; the first bytes from it make it `online` again. A page that waits before it shows the loss
waits `quiet_ms` less. A resting device asks nothing, and nothing is asked of one.

Movements, presses, scrolls, text and media keys are dropped once an answer is late (`500 + 2 x round trip`, 0.7 to
2 s), so what arrives late after a gap is at most what was sent in that first moment; releases are always sent, and a
`LetGo` follows when the device is called silent. The silent device itself releases held keys after 2 s.

## Introducing own devices (since 1.16; on unless switched off)

Pair a new device with **any one** of your own, say "mine" on both, and all of them know each other. The command
`introduce {on?}` gives `{on, demote: true}` (`demote` says that this engine has that command). It is on until the owner
switches it off (since 1.22; before, it was off until switched on). A device with it off takes nobody and passes nobody
on; removals and "a guest from now on" it hears all the same. Only a choice is saved, as `introduce` in
`introduce.json`; the `on` that older versions wrote there without anybody choosing is not read.

**Who is believed:** a device we hold as `mine` and that has said over this connection that we are `mine` to it, whether
it was paired by hand here or introduced (since 1.22). A guest is never believed and never passed on.

**The word (since 1.22).** Two devices that are each other's own and were paired by hand each say so of the other, once:
`Vouch {by, who, at_ms, name, device, through, signature, relay, addrs}`. `signature` is Ed25519 by the key `by` over
"Joy Portal, said by a device: ", "introduction 1 ", by, who, at_ms (8, little end first), the length of the name (8, the
same) and the name, and each key of `through`. So anybody of his own may pass it on, and nobody can change it or say it
for another. `device`, `relay` and `addrs` are hints. Each device keeps the newest word for each pair `by`, `who`.

**Who is his own** is what can be reached from here: from the devices paired by hand, over the words of devices that are
themselves his own. B takes a word when the sender is believed, the signature is good, `by` and all of `through` are his
own here, `who` is neither B nor a guest nor removed (below), and `at_ms` is less than a day ahead. If `who` is new, it
is listed with the rights of an own device and `introduced {id, name, mark, by}` is emitted, `by` being who signed;
`mark` is 8 letters made from the key, also in `devices` with `added_by`. They connect and prove their keys as paired
devices do. **At most 20 new ones an hour** from one sender, and 20 on the word of one signer, whoever passes them on.

**No storm and no loop.** Each conversation is told of each device once, by one word, the nearest; not what it said
itself. A word already known changes nothing and says nothing. Only a newer one goes on, and one device makes a newer
one of another only when they are paired by hand again. When all switch on at once, as after an update, devices that
know each other already see nothing.

**Older versions** (1.16 to 1.21) are told as before with `Introduce {who, name, device, relay, addrs}`, only of devices
paired by hand here. What they say is taken as theirs, unsigned, and so not passed on; they do not believe a device they
know by introduction. Until all are updated it can matter again with which one a new device is paired.

`forget {id, everywhere?}` (`everywhere` false by default, and not tied to the setting) removes here and keeps the key as
removed; with `everywhere` the shell first asks for the owner's fingerprint, face or PIN (Android's lock, Windows Hello; the
page's question alone where none is set up), then `Parted` (below; `Gone {who, age_ms, seen_ms, again}` to 1.22,
`ForgetKey {who, age_ms}` to an older version) tells each own device at its next meeting, however long it was away. A device that takes it (sender
believed, `who` neither itself nor the sender, not paired by hand there since) removes the key, keeps it as removed,
tells its own others, and emits `removed_by {id, name, by}`.

**A removal beats every introduction made before it.** `seen_ms` is the latest `at_ms` that whoever removed it knew of. A
removed key is taken again only on a signed word that is later than the removal and than `seen_ms`, and by a device that
does not itself hang on that key. So a device that was away and still says the old word brings nobody back, not even
when a clock was wrong: it is told of the removal and drops the key too. Pairing by hand again, on any one of his
devices, makes a later word, and then all have it again. A key removed only here never comes back but by hand here.
A device whose clock is slow by more than the time since the removal cannot bring one back for the others until its
clock is right: the safe side.

**What a removed device brought goes with it**, on every device where it is removed (by hand, with the setting on
or off, or by `ForgetKey`): its connections close and its keys come up. A device paired by hand is never taken this
way. `forget` answers `{also: [{id, name, mark}]}` and `removed_by` carries the same list. A removal that a restart
interrupted is finished at the next start. It follows the chain: whoever can no longer be reached from here goes. One
for whom another own device stands too stays. **So removing the one device through which two others know each other also
parts those two**, on each of them, until they are paired by hand, unless he says who stays (next). Those taken this way
are not kept as removed.

### What stays when one goes (since 1.23)

An old computer through which all the others were paired is sold: they are to keep each other. A thief's device that came
the same way is to go. Only the owner can tell them apart, so the page asks him by name, in the one question it asks anyway.

`brought {id}` answers `{devices: [{id, name, kind, online}]}`: his own that would go with that one. `forget` and `demote`
take `keep: [ids]`, those of them that stay. **No `keep`: as above. An empty one: none stays.** An id that is not in the list
changes nothing.

- **A kept one** stands here by itself from then on, as if paired by hand, and this device signs a `Vouch` for it with an
  empty `through`. So removing something else later does not take it.
- **One not kept** is removed by name on all devices, just as `forget {everywhere: true}` on it would: also where a kept one
  has it by hand.
- `forget {everywhere: false, keep}` does the same on this device alone. One not kept that a kept one still speaks of is kept
  as removed here; one that nobody speaks of goes as ever.

**The others hear both at once:** `Parted {by, who, at_ms, guest, again, stays, signature, seen_ms, age_ms, told_ms}`, for the
removed one and for each not kept, with all that stay with `by` and the way to each (`through`, the last of them being the
one that stands for it). `signature` is Ed25519 by the key `by` over "Joy Portal, said by a device: ", "parting 1 ", by, who,
at_ms (8, little end first), guest (1) and, for each that stays, its key, the number of `through` (1) and those. One that
finds itself among those who stay, and holds `by` as own, holds `by` by itself if only the one that goes had brought it, and
takes the list for `by`'s word until the signed ones come. So nobody is dropped for a moment, whether the removal or the
words come first, and it may be any own device that passes it on, to one that was away. The words are sent before it and
once more after it. To a device of 1.23 this replaces `Gone`, and `Standing` with `own` no; without a list it is not signed.

**What the removed one says later does not count, whoever passes it on.** `by` is who said it first, `told_ms` how long ago
the first device heard it from `by` itself. A device refuses what one that is gone, or a guest, said after it went. A device
that had not heard yet and believed it takes that back when it hears: what it took away because of it comes again.

**What this gives a thief.** His device, once in, can itself remove the one that brought it and name the others as staying:
then it stands by itself there, and has to be removed by its own name. The owner sees `removed_by` with its name.
A device of 1.22 or older does not know `Parted`: one that had the others only through the removed one loses them, as before.

**What it does not stop.** A stolen, unlocked device that is still `mine` can add a thief's device, remove your devices
or make them guests, until it is removed. Before 1.22 only one paired by hand could; now any own device can, and so can
the thief's own once it is in. "Added by" and the mark are how the owner sees it. Removing the stolen one everywhere takes
all it brought, and all that those brought, on every device: they hang on its word alone, a thief cannot sign for
another, and what his device says of the stolen one does not count, for it hangs on it. What was removed has to be
paired again with one device; what was made a guest is yours again with one `set_mine`. Two stolen devices have to be
removed both.

### Installed again (since 1.22)

An app that was removed and installed again has a new key, and its old entry would stay on every device. The shell gives
the engine what outlives the app (`Host::machine`): Android `ANDROID_ID` and the package name, Windows `MachineGuid` and
the data folder. **Neither leaves the device.** Each own device is told `MachineMark {mark}`, once a conversation: SHA-256
of a fixed text, the *receiver's* key, SHA-256 of the machine's number and SHA-256 of the copy of the app. Every
receiver gets another one, so none can say to a third what it was told. A number that many machines share (all one
letter, shorter than 8, `9774d56d682e549c`) gives no mark, and a mark of 32 equal bytes is not taken.

**The new one takes the old one's place** when all of this holds: it is own both ways and connected; the other is an own
entry with the same mark, came here before it, is not connected, and has not been heard of since the new one came. How
the new one came, by hand or by introduction, does not matter: the mark is made for this one receiver, so only that app
on that machine can say it. **Each device sees this for itself**, and emits `replaced {id, name, old}`. So also when the
one that all others were paired with is installed again and paired with any one of them. A guest, one without a mark and
one of an older version replace nobody.

The new one then stands where the old one stood: by hand where that was, and what hung on the old one hangs on it. For
that a device says `Vouch` in its own name with the new one in `through`: it counts only as long as all those are his own,
so a stolen device cannot wash clean what it brought by being installed again. `Gone` with `again` tells the others that
the old key is over. One that knows the old one's mark waits up to a minute to see the new one itself; none lets the old
one go while others still hang on it there, or while it speaks.

**Two that live.** A copied Windows has the number of the first. If the older key says anything after the newer one was
paired, or comes back by hand after it was removed, that mark is remembered as shared and never replaces anybody again.
If the older one is switched off while the newer is paired, it is taken for gone once, and has to be paired again.

**Carried over**, on the device that saw it: copies made on the old one that are whole here, pins too; what was played
on it; its colour until its wallpaper comes; and what it had introduced. **Not
carried:** shared folders (the new app holds none of the files, and an empty folder must never count as one where all
was deleted; no file is touched), Think (only the phone's owner turns it on), files that waited for the old one.

### A guest from now on (since 1.22)

`demote {id}`: not mine any more. Here and on every own device it keeps what a freshly paired device may (SendFiles)
where it was paired by hand, and is removed where only an introduction stands behind it. All it had open ends at once
and the conversation begins anew. What it had introduced goes, as with a removal. The answer is `{removed, also}`.

`demote {id, keep}` parts nobody he keeps ("What stays when one goes").

`Standing {who, own, age_ms}`, or `Parted` with `guest` between two of 1.23, tells it, at the next meeting however long a device was away. It is believed from the same
devices as a removal, and like one it is not undone by a device that had not heard of it. The newest word counts; one that is not newer than what was said, paired or called mine by hand
here is dropped. A device that takes a new word tells its own others, emits `demoted {id, name, by, removed, also}`, and
refuses introductions of that key while the word stands.

`set_mine {id, mine: true}` by hand takes it back: `own` yes goes to all, and each device gives back only what it had
taken itself, with the event `mine_again {id, name, by}`. Never more: a device that was not the owner's own there is not
raised. Where it was removed, it may be introduced again. `set_mine {mine: false}` still means here only. An older
version is not told, and goes on as before until its update.

### Format 2

A part may also have: `onHold`, `onDouble`, `up`, `down`, `left`, `right` (lists of at most 4 steps), `shifted`
`{steps, label}`, `items` (a ring: at most 6 of `{steps, label}` or null), `repeat` 2 to 20, `stays`, `mouse`, `guess`
(true), `look` `tall`/`wide`/`dial`, `button` `left`/`middle`/`right`, and `keys` (held while turning: only Ctrl, Shift,
Alt, Space). Kinds `ring`, `shift`, `turn` and media `louder`, `quieter` are new. Of `onHold`, `repeat` and `stays` at
most one; `repeat` and `stays` exclude `onDouble`. A pad using none of this is written as format 1. An app that knows
only format 1 does not take a format 2 pad, and keeps the version it has.

`ask` is true when any action of the part would ask; one `pad_allow` covers the part and is undone by any change to its
actions. `pad_run {to, id, part, act?, down?}`: `act` is `steps` (default), one of the list names, `shifted` or `item0`
to `item5`. For a part that stays down, `down` true presses its keys and false lets them go.

Also since format 2: `tabs` on the pad (at most 8 names) and `tab` on a part (the place in that list); `look`
`{color, shape, style}` on the pad or a part; `id` on a part; `shifted` as a list of at most 4 `{by, steps, label}`,
`by` the `id` of a `shift` part; `turns` (at most 6 `{steps, label}`) and `turnsBack`; `when` (at most 4
`{is, value, steps, label}`, `is` one of `switch`, `tab`, `program`, `mode`); `times` 1 to 50 and `every` 10 to
5000 ms, together at most a minute; the kind `handle`. `pad_run`'s `act` also takes `shifted0`, `turn0`, `when0` and
so on. The engine decides no condition and runs no loop: the page chooses the list and calls `pad_run` for each time,
so that it all stops when the page does. Every list counts for `ask`; with `times` above 3, one letter counts as text.

Turning a model is the page's own: it holds `button` and `keys` with `input` while the finger moves, and the computer
lets them go like all else it holds.

## Teaching a button (since 1.13)

`key_listen {to, label}` asks an own device to take one press; `key_listen_stop {to}` ends it; the answer is the event
`key_heard {to, keys}`, `keys` null when nothing was heard. The device asked emits `key_listen {on, label, from}`: its
window comes forward, its page takes the chord while it has the focus and answers with `key_listened {keys}` (empty:
given up, also on losing focus or Escape held a second). No keyboard hook; nothing is logged. It ends at the first
answer, on stop, on a lost link or after 15 s; it is refused while a device that is not one's own is connected. While it
runs, the program in front is told as it was before.

## Controllers on the computer

Not on the wire. The computer reads XInput controllers itself. Commands of its page: `controllers` gives
`{controllers: [{key, name}], maps}`; `controller_map {key, map}` sets `{button: {pad, part}}` (empty takes it away),
buttons `up down left right start back ls rs lb rb a b x y lt rt`. The event `controller` says `{key, name?, on}`,
`{key, button, down}`, `{key, axes}` or `{key, refused}` (the control still waits for `pad_allow`). A control that is
one chord holds it while the button is held; a longer one runs at once, without its pauses. All comes up when the
controller goes, a map or pad changes, another program comes to the front, or the app closes. `key` is the kind and
place: XInput tells no serial number, so two like controllers swap maps if they swap places.

Nothing runs while Portal's own window is in front; the events still come.

A button's entry may also have `hold` and `double`, each `{pad, part}` (the plain `pad` and `part` may then be left out).
A button with neither acts the moment it goes down. With either, the plain target is a tap on release: at once without
`double`, else after 260 ms without a second press. `hold` starts at 380 ms and lets go on release; `double` starts at
the second press and lets go on release.

`map.sticks` is `{left?, right?}`, each one of: `{as: "keys", pad, part}`, the part's `up down left right` lists, a way
down past half tilt and up under 0.4, two at once on a diagonal (the stick goes back to the middle after anything let
all go); `{as: "mouse", speed?}`, pixels each 8 ms at full tilt, 1 to 50, usual 12; `{as: "wheel", speed?}`, 120ths of
a notch each 8 ms, 1 to 120, usual 8. Dead zone 0.2; mouse and wheel go with the tilt squared.

## Giving a scrub up (since 1.15)

The event `{"t":"iflost","on":true}` of `input` arms the computer: if it then loses this device (link closed or silent
for 15 s, `letgo`, `background`, a right taken back, Portal closing there) it presses Escape once. `on` false disarms;
a page sends it when the scrub is kept or given up. Escape is all it can be. Another program coming to the front disarms
too, so that Escape never goes into a program that was not being worked.

## The key bar (since 1.18)

What pieces of it say to each other in the engine's commands and events: `KEYBAR.md`. On the wire:

`Bar` is one thing that a key, a click or text cannot say, on the Input lane, so it happens in its place among them.
Mask, Chars and Lock need the right to control, as keys do; Switch, Pin, Launch and Obs are done for an own device only.
`what` is the characters (Chars), a window's id (Switch), a program's id (Pin, Launch) or the request's name (Obs).

`BarWatch` makes the computer look at its windows about four times a second and answer with `BarNow` when something is
different. `now` is `{"front": {window, app, name, profile, terminal_claude} or null, "windows": [{window, app, name,
title, profile}]}`. A window's id means nothing outside that computer's Portal, and only a window of the list last told
to that device can be switched to. `title` is empty unless a program has more than one window. Nothing is looked at
when nobody watches; `Cancel`, a lost right and the end of the connection end it. What cannot be done is answered with
`BarSaid`, over the watch; without one nobody is told.

A program is started only from the list on that computer, which `Pin` adds to, or when a pad is for it: no message names a
path.

**The programs of pads (since 1.25).** `now` also has `"programs": [{app, name}]` once the computer has looked: the
programs the ready pads and its own pads are for, and no others. `app` is the file's name in lower case without `.exe`; a
number at the end of the real one is its version and does not matter (`media center` is `Media Center 32`). `name` is
empty when it is not installed. They are looked up in App Paths, the Start menu's shortcuts and the packages of the
Store. Their pictures are `BarIcon`s too, each sent once for a connection: the device keeps them.

### Brushes (since 1.25)

A pad can show the brushes of the ZBrush that runs on the computer. Only an own device with the right to control may ask.
`All` is answered by `BrushSaid` All, `{"all": [{id, name}], "error"?}`, and then by `BrushSaid` Now, `{"now": id or null,
"error"?}`, because the program takes a moment to say which one is in use. `Pictures` names at most 40 and is answered by
a `BrushPicture` for each (an empty one where there is none), then `BrushSaid` Pictures. `Pick` names one and is answered
by Now. An id is the brush file's place inside the program's own folder; the computer takes only files with that ending
in its two folders of brushes. Nothing is watched: it is asked only when a pad asks.

### Films (since 1.25)

A pad can show what Kodi plays on the computer and look through its library. The right to control is needed. The computer
speaks to Kodi on itself only, over the loopback address and Kodi's own port (JSON-RPC, TCP 9090, on without a setting):
no address, path or command of Kodi's is ever in a message. It keeps that connection only while a device watches; any
other question opens one and closes it. Kodi is never started and no setting of it is changed.

- `Watch` is answered by `FilmSaid` Watch at once and whenever something changed, until `Cancel`: `{"title", "sub", "at",
  "length", "playing", "wide", "logo"}`, times in ms. `at` is told again after a jump, not as it runs. `{}`: no film runs,
  Kodi is not open, or the computer is locked.
- `Seek` and `Play` are answered by `{}` or `{"error"}`. Play takes up a film where it was left; a show plays its first
  episode not seen.
- `Find` is answered by `{"items": [{"id", "name", "sub", "art"}]}` or `{"items": [], "error"}`: at most 60 films and shows
  with the words in their name (at most 400 bytes), without words those added last.
- `wide`, `logo` and `art` are names the computer made for pictures it told of, 32 characters 0-9 a-f, or empty.
  `Pictures` asks for at most 60 by name. Each comes as one or more `FilmPicture`; `left` counts the pictures after it, and
  one without a byte is not there. A picture is made smaller, at most 1 MiB each. It comes out of Kodi's own
  cache, or from the picture file on a drive of the computer that Kodi names while it has no copy; never from elsewhere. A name not
  told of, or told of long ago, has none. `Cancel` ends the sending.

On a locked computer nothing is told, found, played or moved. Words, titles and pictures are never logged.

## Joybot's AI (since 1.19)

Joybot on a computer answers by plain rules. What they know nothing about it may ask a phone's AI. **The AI key stays on
the phone**: it is in no message, and the computer never talks to the AI service.

**Who may.** The right Think, which only the phone's owner turns on, on the phone, for a computer that is their own. It
is off after pairing, after "this one is mine too" and for every device saved before 1.19. Turned off, the device no
longer their own, or forgotten: a running answer ends at once and the next question is refused. At most 60 questions an
hour from one device, counted by the phone, and one at a time.

**What goes.** The words typed to Joybot and at most the last 6 lines exchanged with the AI. Never copies, file or folder
names, device names or ids, window titles, what the plain rules answered, or anything from the screen.

**How it runs.** `ThinkWatch` tells the computer whether the phone has an AI set up, and the model's name. `Ask` is
answered by any number of `AnswerPiece` and then one `AnswerEnd`. `AskStop` ends it, and the phone gives up its request
to the service. A connection that ends ends the question.

`why` of `AnswerEnd`: 0 whole, 1 no AI set up, 2 the service refused, 3 the service's limit is used up, 4 no internet on
the phone, 5 too many questions this hour, 6 already answering, 7 anything else. A number we do not know is read as 7.
No text of the service's errors is ever sent.

**An answer is words to show.** It starts nothing, makes no button and opens nothing, and a link in it is plain text.
Questions and answers are never logged or written to disk, on either side. The phone keeps only the times of the
questions of the last hour.

**Between engine and shell** (the phone). The shell says `think_ai {ready, model}` when it starts and whenever that may
have changed. The engine tells it `think_ask {ask, words, past: [{me, text}]}` and `think_stop {ask}`; the
shell answers `think_piece {ask, text}` and `think_end {ask, why}`. `think_ask` holds the owner's words: the shell never
passes it to the page or a log. The page says `set_think {id, on}`, and each device in `devices` has `think`.

## Sound (since 1.14)

`listen {to, on?, quiet_there?}` and `listen_stop` hear an own device's speakers. It answers with the event
`sound {to, on, why}`; the device listened to emits `listened {on, id, name, own}` and must show it. `why` on the wire and as a
word (`listened_stop {}` on that device ends it, whoever listens): 0 `on`, 1 `asked`, 2 `not_allowed`, 3 `no_sound`, 4 `not_direct` (never through a relay), 5 `busy` (one listener
at a time); the phone also says `link`. The sound is plain: 48 kHz, two channels, 16 bit, 960 bytes (5 ms) in a
datagram, about 1.7 Mbit/s with the headers; no coding library. A lost or late piece is left out. On Android the engine
calls `void sound(int seq, byte[] pcm)` on the object given to `PortalNative.video`, in rising `seq`; nothing comes
while nothing plays there. `quiet_there` mutes the speakers, unless they are muted, and gives them back when it ends;
a killed app gives them back at its next start, unless he
changed the volume or mute meanwhile.

## Programs (since 1.12)

An own device may ask which programs have a window open (`Apps`, JSON): for each `id` (the program file's name without
`.exe`, never a path), `name` and `version` as the file gives them, `icon` (a PNG in base64, empty when there is none or
no room), `front`, and `site`. No window title is sent. `site` is set only for a browser showing one of the sites the
computer itself knows, and is that site's name alone. A pad's `for.programs` holds ids, `for.sites` site names.

### Format 3 (since 1.25)

A pad says `"format": 3` only when it uses something below; otherwise it stays format 1 or 2, which older devices take.

| Field | Limit |
|---|---|
| `parts` | at most 160 |
| `parts[].wide` | `{x, y, w, h}`, 0 to 1: the part's second place, for a region that lies wide. `x y w h` are the upright place |
| `parts[].only` | `wide` or `tall`: the part is in that layout alone |
| `parts[].form` | at most 24 bytes: what the page draws for that `kind` (`loop`, `half`, `vol`, `word`, `scr`, `mod`, `ribbon`, `tips`, `pile`, `cross`) |
| `parts[].job` | at most 24 bytes: the name of what a scrub key or ring does. Only a name: what runs are the part's own steps |
| `parts[].items` | at most 32, each `{steps (≤ 8), label, icon, own (≤ 4)}` |
| `parts[].look.corner`, `look.corner` | the shape of a key beside a round thing: `hug`, `quarter`, `wedge`, `chop`, `drop`, `bracket` |
| `parts[].own`, `own` | what only the page reads: at most 20 on a part and 80 on the pad, names ≤ 32 bytes, each a word (≤ 48 bytes), a number or yes or no |

A device keeps and passes on every name in `own`, also one it does not know, and so does the page: a newer version can add one there
without a new contract. Nothing in `own`, `form` or `job` is ever run, and no step may stand there: `ask` looks at steps only, and those are all in the
fields that hold steps.

A record may have 60,000 bytes. Up to 16,000 it travels as `PadIs`, above that as `PadWhole`. A device before 1.25 does not get a
`PadWhole` and keeps the version it has; of a format 3 pad that is small enough it says no, and keeps its own as well.

## Pads (format 1, since 1.11)

A pad is a JSON object. Only these fields are read; all others are dropped when it arrives.

| Field | Limit |
|---|---|
| `format` | 1 |
| `name` | 1 to 40 bytes, no control characters |
| `for.programs`, `for.sites` | which program ids or site names it follows, at most 8 each, 64 and 40 bytes |
| `for.title` | at most 8 words of 40 bytes |
| `parts` | at most 48 |
| `parts[].kind` | `key`, `hold`, `stick`, `slider`, `label` |
| `parts[].label`, `icon` | at most 24 and 32 bytes |
| `parts[].x`, `y`, `w`, `h` | 0 to 1, fractions of the pad |
| `parts[].steps` | at most 16, each one of `{"keys":"ctrl+j"}`, `{"hold":"shift"}` (key names of `input`, at most 4 together; held to the end of the steps), `{"text":"…"}` (≤ 200 bytes), `{"wheel":n}` (−20 to 20, not 0), `{"media":"play"/"next"/"prev"/"mute"}`, `{"pause":ms}` (≤ 5000) |

**What the engine adds when the shell asks, never taken from a file:** `say` (each step in words), `ask`, `tried`,
`allowed`, and on the pad `id`, `version`, `by`, `earlier` (there is one to go back to). `ask` is true when a step types
text, or presses the Windows key, Delete, Backspace, Enter, Alt+F4, Alt+Space, Shift+Insert, Ctrl+Shift+Escape, or Ctrl with
W, Q, O, T, N, F4, X, V or P; also when more than three of its key steps are a letter or digit (with or without Shift). `pad_run` does
nothing for such a control until `pad_allow`, on the device that runs it; changed steps must be allowed again.
`tried` turns true at the first run. Nothing runs because a pad arrived.

**Sharing** is between own devices only (`PadIs`, on every new connection all of them, then each change). The record is
`{version, by, deleted, lineage, pad}`, at most 16,000 bytes (60,000 since 1.25); `lineage` are fingerprints (first 8 bytes of SHA-256 of
`deleted` and the pad) of the versions it came from, newest first, at most 32. A device takes a record that came from its
own, answers with its own when that came from the other, and otherwise both were made apart: **both are kept.** The one
with the higher (version, fingerprint) keeps the id; the other gets the name `<name> (from <device>)` and an id made of
the pad's id and its fingerprint, so both devices arrive at the same two. A deletion never beats a change made apart.
At most 200 pads, deleted ones included.

**Saving** carries the `version` it was made from and is refused when a newer one is known: "This pad was changed on
<device>.", with the newer one in the answer. One earlier copy is kept on each device (`pad_restore`).
