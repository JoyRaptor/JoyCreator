# CAP-handover: a new take beside a film that is still being closed (design only, not built)

Written 2027-01-01 out of CAP-stillafter. The Samsung put it off: it rebuilds how the recorder people film with starts and ends, for a
rare case, while CAP-oldsound changes the same recorder. Not before oldsound has landed and filmed on the Note 9.

**Today.** While a film is being closed, Record is refused with a word. Whoever leaves Capture and comes back gets a new recorder and can
film. The price: a film that is only slow loses its service too, and Android may end the app over it.

**Found by reading.**
- The camera can go right after its session is closed, before the film's closing begins; a pause already lets it go that way. Today it is
  closed last. That alone is a small piece of its own, with its own check: no picture missing at the film's end.
- The old recorder gives its video encoder up before it writes the end of the file; its waits end by themselves (10 + 3 + 10 s). Ours
  gives it up only after the file is closed, so there two would be open at once. Whether a phone can do that: DualEncoderCapabilityChecker.

**Shape.** When Capture is left, or 20 s after Stop, the service puts the old recorder with its film aside and makes a new one; picture,
photo and Record are the new one's. The 20 s can be the page's own rule: a Start that reaches the service came from elsewhere. The
service keeps its notification and does not end until the film put aside is closed. One such film at most. A Start before the camera is
free waits for it, and is given up with a word after 10 s.

**What a film closed late must not touch:** the new take's notification, service, wake lock and timer; its Bluetooth microphone
(the late end of a take switches it off); Remote's page (it would get the old film's last pieces); what becomes of the file by the
Remote choice of the moment instead of the one at its own Stop; the live strip ("not kept" would be said of the running take).

**Tries kept:** the recorder changed in the middle of a closing film, f24dce6fe1, with two walks at 154ae93088 (never run).
The earlier work on the old recorder's closing (words, notice, a minute's limit): ceaa0d0bb0, run with both recorders.

**Open:** the app ended with two films open (is the rescue for both?); storage nearly full with two open; a real phone.
