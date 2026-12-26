# Part 0, third look

Checked: only the difference `0ded768` to `310415c`. Between pretend devices, on this computer.

## Verdict: fix first, two small things (A and B)

`trust` can go on meanwhile: neither changes a byte of a message, a public call, or what is stored.
156 tests pass, clippy and fmt are clean. My tests for A to D fail today:
`cargo test -p joyportal-pretend --test check3 -- --ignored`.

### Must fix

**A. A key can stay down after the finger has gone up.** It needs all of this: two connections, a transfer running over
the older one, and a key press that crosses `HaveLetGo` (here: the owner takes the Pen right away at that moment).

1. The receiver lets go of everything, sends `HaveLetGo`, and then the press arrives: the key is down again.
2. The sender hears `HaveLetGo` and forgets that press too. It presses again, now over the *newer* connection, and later
   lets go there.
3. Over the older one the key is still down. The transfer keeps that connection from being silent, so the 3 seconds never
   begin, and the held key keeps it from being closed as a spare.

Six seconds after the finger went up the key was still down, and nothing I read would end it before the transfer does.
*Fix, no new message:* whoever hears `HaveLetGo` sends `LetGo` over that same connection before pressing again. `LetGo`
needs Control; without that right no key can be down there.

**B. A late Yes spoils a new opening of the pairing desk.** One good connection is enough: A says yes while B's owner
opens pairing again. The old `PairYes` meets the open desk, and the new opening ends as "broken". The same was fixed for a
late `PairNo`. By reading, a desk that is asking has the same problem. *Fix:* a `PairYes` before there are numbers on the
screen does nothing. Nobody is wrongly saved; the owner has to begin again and is told a wrong reason.

### Should be fixed, can wait

**C. A late No can end the wrong attempt.** This is the hole you asked about. A No to earlier numbers that hangs on an
older connection ends the attempt that runs now on a newer one, and the other device is not told. In my test both owners
said yes, and only A saved B. It is on the safe side, needs two connections, and heals with `NotPaired`. But CONTRACT.md
says "A No that belongs to an earlier attempt does nothing". *Fix:* count a No only over the connection on which the
present attempt runs; or correct the words.

**D. After a change of connection the origin cannot say who holds a clip.** The door takes `ClipHeld` only for a clip that
was offered over the same connection. When the spare is closed, `ClipHeld` goes over the new one and is refused.
*Fix:* say in the words "offer the clips again on every new connection, before `ClipHeld`", and let the pretend device
do so.

## 1. The nine gaps

| Gap | |
|---|---|
| 1 second connection | closed for strokes and held keys. A is a new way in |
| 2 starting again | closed, for opening and for asking. B is what is left beside it |
| 3 crossing No | closed as you decided |
| 4 stream ended by a lost right or a hole | closed |
| 5 pairing with somebody not connected | closed |
| 6 `NotPaired` | closed |
| 7 clip rules | closed, now in the door. D is the price |
| 8 pings | closed |
| 9 blanks | closed; the list in the words is what the code does |

## 2. Your two decisions

**Both connections stay while something is held:** the code is true to it. When the old connection dies without a word,
nothing stays held: the receiver let go after 3 seconds and closed it after 15, while the new one lived on. The sender
went on over the new one after 15 seconds with a new pen stream. The price is in the words, and is real: **while a key or
the pen is held, input goes into the dead connection for up to 15 seconds.** When everything is let go, new input moves over at once (read, not run).

**The late No is shown:** the code is true to it. It is shown also when B said yes first, and only once. It is not
counted for a wrong *saved* pairing: not from another connection, and not when a new attempt has begun. The wrong
*running* attempt is C.

## 3. The limits

| Limit | Can a stranger use it up? |
|---|---|
| 64 removed | No. Only the owner removes |
| 8 at the desk | One place each time the owner opens pairing. No harm |
| 10 a minute | Yes, with ten new keys. Then only devices we never knew go without an answer, as intended |
| 128 forgotten clips | No. A *paired* device with ClipGive can push out what others were told to forget; then a late offer can bring such a clip back (read, not run). Nice to have |
| 15 seconds | No. An unpaired connection never counts as the newer one |

## 4. Words against code

I compared every changed paragraph. They agree, except C. Missing: what to do after `HaveLetGo` (A), and offering again
(D).

## 5. My breaks

17 breaks, each alone, in a copy of `310415c` without my new tests: **8 noticed, 9 not.** With nothing broken, all passed.
At least one per gap. Not noticed; the first four matter most, because they guard your first decision:

1. A pointer visiting *us* does not keep a spare open.
2. *Our* pointer visiting them does not keep the input on that connection.
3. A hovering pen does not keep a spare open.
4. `pick` sends answers over the newest connection. (The pretend device answers without `pick`.)
5. A late No is shown even after the two minutes.
6. Only 1 offered clip is remembered for `ClipHeld`, not 256.
7. Only 1 forgotten clip is remembered, not 128.
8. Devices we know from before use up the ten answers for unknown ones.
9. A late No is shown although the owner has removed the device meanwhile.

Noticed: what we held is not reported at the end; asking forgets the running pairing; a new attempt keeps the old yes; the
stream is not named after a lost Pen right; only its own conversation ends a late pairing; devices from the desk are not
known; `HaveLetGo` clears a newer pen too; no blanks are trimmed.

## Not checked

A real network, two threads at once, Windows, Android. The rest of Part 0 was not looked at again.
