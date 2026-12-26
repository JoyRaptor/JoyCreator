# Part 0, second look

Checked: `0ded768`. Everything ran on this computer, between pretend devices only.

## Verdict: fix first, but only a little

**No published message has to change a byte.** Work that only reads and writes messages can start now. Gaps 1 and 2
should be closed before anyone builds the real connection or the pairing screen on `crates/link` and `Desk`.

The 127 tests are really 127 and all pass; clippy and fmt are clean. Each gap below has a test that fails today
(`cargo test --test check2 -- --ignored`), unless it is marked as suspected.

## What is wrong, worst first

1. **A second connection breaks a stroke and drops held keys, and the drawing side gets no word about it.** When two
   devices have two connections for a moment, one is closed. The receiver then lets go of everything that *device*
   holds, also what came over the connection that stays. Of 30 points 3 arrived when the drawing device dialled, 2 when
   the other did; the held key was let go both times. The sender only sees the spare connection close.
   *Fix:* do not close a spare while something is held down, or send `HaveLetGo` over the one that stays. The words must
   also say that points of one stream never move to another connection: there they could overtake each other.
2. **Starting a new pairing forgets the running one without a word.** `Desk::open` and `Desk::ask` simply replace it. A
   says yes, A's owner starts again, B says yes: B has saved A, A has not saved B. This happens with a good line, so it
   is not the "very last message" case that the contract allows.
   *Fix:* both first end the old attempt as leaving does, and hand back its `PairNo`.
3. **"A No always ends it, also after a yes" is not true when it crosses the other yes.** A says yes, then no; B says yes
   while the No is under way. B saves A. No message can close this for certain, but the words promise it. *Fix:* say so,
   and let B's screen show a `PairNo` that comes straight after saving, instead of closing without a word.
4. **A pen stream that ended because a right was lost is never reported.** When the right comes back, the pen draws
   nothing until it has left and come back. By reading, the same is true after a hole. *Fix:* send `HaveLetGo` there
   too. Same message, wider meaning.
5. **A pairing with a device that is not connected never times out** while any other device is connected: ten minutes
   later the screen still waits. `Talk::tick` leaves it to a conversation that does not exist.
6. **One caller can use up all ten `NotPaired` answers**, and a device we just removed then hears nothing. See below.
7. **The pretend device does not follow two clip rules of the contract.** It takes an offer whose origin is another
   device, and a `ClipHeld` from a device that is not the origin. Better checked once in the door, for everyone.
8. **After `HaveLetGo` the sender goes on pinging every second** (60 a minute, not about 12), until it lets go of
   something. It costs a phone battery. `Watch::ours` has to be emptied.
9. **One difference between words and code:** see "From the words alone".

## Section A of the first look

| | |
|---|---|
| 1 pairing orders | 1a, 1b, 1e closed. 1c and 1d closed for the orders I named then; gaps 2, 3 and 5 are what is left |
| 3 keys and pen stay down | closed: nothing stays down in any order I tried. Gaps 1 and 4 are the opposite, too much is let go |
| 2, 4, 5, 6, 7, 8, 9, 10 | closed: their tests pass, and I read the changes |

**`a_cancel_that_overtakes_its_offer`:** the new meaning is right, and better than mine: nothing is opened that would have
to be closed. 600 such pairs in a row did not end the connection, and the next offer was taken.

## The three new messages

- **HaveLetGo:** right. Naming the stream is what makes a late one harmless. Use it in gaps 1 and 4 too.
- **ClipFolder:** right. It needs ClipTake, ends with the clip, and cannot leave the copied things (author's test, read).
- **NotPaired:** the message is right, the limit is not. A limit per key alone is no help, since new keys cost nothing.
  Cheap and better, all three together: (a) one answer a minute per key; (b) ten a minute in total for unknown keys;
  (c) **keys we know from before do not count in the total**: those removed here, and the last few that were at the
  pairing desk. Those are just the devices the answer is for. What stays: after a reinstall that lost the list, strangers
  can still use up the ten. Then a call ends without a word, as when the answer is switched off. That is harmless.

## The two decisions

- **"Any device with ClipGive may make a clip be forgotten everywhere": keep it.** If only the origin could, a password
  copied by mistake could not be taken back while the origin sleeps. A bad device could empty the list, but it reads
  nothing by that, and taking ClipGive away stops it. One hole in the words: a device that was asleep never hears of it
  and keeps the clip. Whoever forgot a clip should say it again when it next meets a device (suspected: read, not run).
- **"The smaller key decides which connection stays": keep it.** One decider means the two can never close each other's.
  Only the moment of closing is wrong: gap 1.

## From the words alone

`reports/from-words/words.py` was written from CONTRACT.md before I opened the new Rust code or vectors. I did know the
first version of both. It takes the fields from the tables of chapter 7; the rules were typed from the prose.

| | |
|---|---|
| All 56 kinds read, and written back to the same bytes | 56 of 56 |
| Greeting, pairing, keys, pen, clip made from their meaning | 15 of 15 the same bytes |
| Fingerprints, six figures, `attempt`, pixels, fingerprint of files | all the same |
| `v1-refused.txt` | 57 of 57 refused |
| 54 more cases of mine, judged by the Python and then by the Rust | 52 the same |

**So yes: the messages can be written from the words.** This does not prove the conversation (who speaks when, clocks,
closing): I read that, I did not build it. Where I had to guess:

- **Wrong:** "without spaces at its end" for Windows devices. The code removes every kind of blank, so it refuses
  `CON` + no-break space + `.txt`, and the words allow it. Say which.
- "32 bytes" and "4 bytes" as a type is not in the table of values. I took it as bytes without a length: right.
- Nothing says that a pen flag above 32 makes the point broken. Only the vectors do.
- Nothing says that `first` plus the number of points, or `at` plus the bytes, must fit in 8 bytes.

## Breaks of my own

16 breaks, each alone, in a copy of `0ded768` with only the author's tests: **5 noticed, 11 not.** With nothing broken, all
passed. (I left out what the author's scripts and my first look had already broken. I cannot see the author's whole
list of 99, so some may be on it.) The code is right in all 16 places; the tests are what is missing.

Not noticed, the first four first, because keys, buttons or pen would hang:

1. Buttons stay down when Control is taken away (only keys are tested).
2. Only the rights lost at that moment let go, so a press that slipped in between stays.
3. A late `PenGone` of an old stream makes us forget that the new pen is down: silence would then not lift it.
4. Whether the pen is down is judged by the first point of a message, not the last.
5. `Going` does not end the connection.
6. Any lost connection of the same or another device ends a running pairing.
7. A second tap on yes sends a second `PairYes`, which breaks the attempt on the other side.
8. A removed device is told "closing" and not "removed".
9. Only 1 ended request is remembered, not 256.
10. A closed connection still says it is ready.
11. `Name::tidy` keeps an "ending" of any length.

Noticed: one good message wipes out all mistakes; screens only for Pen; asking lasts 20 minutes; no room kept for a whole
message; the oldest connection is kept.

## Not checked

A real network, Windows, Android, or iroh; two threads at once; the conversation in Python; the author's count of 99
breaks (I did not run them again).
