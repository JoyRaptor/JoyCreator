# Joy Portal, Part 0: the rulebook

*25 December 2026. For the owner.*

**What this is.** Before several helpers can build Portal at the same time, they need one rulebook: what devices say to
each other, and what they refuse. A second helper has checked it three times and found gaps each time, the last time
four small ones. Those are now closed.
**There is nothing for you to try today.** Nothing connects to a real device yet.

**What works, in tests on this computer only:**

- Two pretend devices pair: both show the same six figures, and you say yes on both. A "no" ends it (one rare
  exception is below), and a yes to an old number does not count for a new one.
- A stranger gets nothing. All 56 kinds of message were tried. At most it hears "you are not paired with me".
- Take a right away from a device, or remove it, and whatever it held down is let go at once.
- If a phone goes silent, keys and pen are let go after 3 seconds, and the connection ends after 15.
- If two devices happen to connect twice at once, a stroke or a held key goes on undisturbed.
- A copied thing you take back is also taken back on a device that was asleep, when it next meets the one you used.
- A file cut off in the middle carries on where it was. If it changed meanwhile, old and new are never mixed.
- The omniclip has room for several copied files and folders, not only one.
- A key press goes ahead of a big file.

156 tests pass, none are skipped. To see that they mean something, I broke the rules on purpose in 144 places, one at a
time, and the tests noticed every one. Among them are all the breaks that the second helper found unnoticed, 27 the first
time and 11 the second.

**Good to know**

- **Phones already joined as cameras will be able to stay cameras** with nothing to do again (planned, not built). For
  typing, files and the rest, each pair of devices needs one new pairing.
- If a connection breaks in the very last moment of pairing, one device may have saved the other and not the reverse.
  Nothing is open then that should not be. The device tells you, and offers to pair again.
- If you say yes and then no, and the other device says yes in that same moment, it may have saved this one already. It
  then shows you the no, and offers to remove the device again. It never does that by itself.
- A pen stroke that is interrupted for more than three seconds is cut short. That is the price for a pen that never
  hangs.
- Still open in Joy Creator: when you add a phone as a camera, only *that* phone asks "is the number the same?" It is
  worth fixing there. I changed nothing.

**Questions only you can answer**

1. A newly paired device may only send you files, until you press "this one is mine too". Is that right?
2. You say yes once on **each** of the two devices, not on just one. It is what keeps a stranger out. All right?
3. Which folders on each computer may be browsed? None are until you pick them.
4. **Away from home**, devices need a helper on the internet to find each other. The free one cannot read anything, but
   it sees which devices talk, and when. Its makers call it fit for trying out and hobby use, and advise against it for
   confidential things. Start with it, pay for one (from $19 a month when we looked), run our own, or leave it off?
   Until you say, it is off, and Portal works at home only.
5. When a device that is not paired calls, Portal answers "not paired". That helps you when a pairing got lost, but it
   also shows the caller that Portal runs here. It is on, and can be switched off. All right?

**Next:** saving pairings and sending files can start. The real connection waits for Microsoft's build tools.
