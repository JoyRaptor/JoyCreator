# Could everything the app sends be encrypted? (12-23, an answer, nothing built)

**Decided 12-23:** "No" to Google at launch (the owner); B with A behind it after launch, [P123](../POSTSHIP_IDEAS.json).

**Short answer.** Yes, and it would not slow the picture down. The hard part is not speed: it is that a browser only trusts a
padlock that comes from outside the house. **Recommendation: launch as we are and tell Google "No"; after launch, get a real
certificate through a domain of ours, with a self-made one for places without internet.**

## What goes out unencrypted today

| What | How far it travels |
|---|---|
| Remote's browser page: live picture, sound, buttons, pairing code | The same Wi-Fi |
| The computer link (an AI program on a computer talking to the app), and Joybot talking to an AI on the person's own computer | The same Wi-Fi |
| Phones filming together: only the phone's name, its number and which request it makes. Pictures, films and answers are already encrypted | The same Wi-Fi |

Everything sent to a company is already encrypted; the app refuses anything else.

## Does it cost speed? Measured on the Note 9

The same live page, plain and encrypted (a self-made certificate) in turn, three takes each, 1080 × 1920, over a USB cable to Edge on this PC.

| | Plain | Encrypted |
|---|---|---|
| Picture runs, after the tap on Record | 5.1 / 3.9 / 4.1 s | 4.0 / 3.8 / 3.8 s |
| Pictures a second in the browser | 28.7 / 29.4 / 19.0 | 29.6 / 29.7 / 29.8 |
| The app's processor use, seconds per second | 0.41 / 0.38 / 0.39 | 0.38 / 0.35 / 0.35 |
| Opening the page the first time | 0.02 s | 0.14 s |

So no cost that shows: the plain side's 5.1 (its first take) and 19.0 (one hiccup) are chance, not a gain from encrypting. The phone
encrypts 20 MB in 0.09 s and the live picture needs about 0.6 MB a second. Making the key takes 0.2 s, once. Not measured: over Wi-Fi, on a cheaper phone.

## The three ways

| | A. Self-made certificate | B. Real certificate, our domain | C. Inside the page, pairing code as key |
|---|---|---|---|
| **What a person sees** | A full-page warning, once per browser or more often (below) | A padlock, no warning, on all four | Nothing new; the browser still says "Not secure" |
| **Protects against** | Someone listening on the Wi-Fi. Someone who puts themselves in between could show their own certificate, and the warning looks the same | Both | Someone listening, if done with a key exchange. Not someone in between: the page itself arrives in the clear, so they can change it |
| **Without internet** | Works | **Does not open** (the browser must look the name up), nor behind some routers that block such names | Works |
| **Must keep running** | Nothing | A domain (about $11 a year) and a small server that gets each phone its certificate and renews it for ever | Nothing |
| **Start and frame rate** | As measured: no change | The same encryption, so the same; the name look-up is extra and not measured | Phone: about the same. Browser: my trial unlocked 8 MB/s on this PC, 2 MB/s slowed down six times. Not tried with the live picture |
| **Work** | 5 points | 13 points, plus upkeep | 8 points |
| **"Yes" to Google?** | Yes, once the plain page is closed and the two rows below are done | Yes, on the same terms | **No.** The page itself is still plain |

To say "Yes" at all, two more pieces are needed whichever is chosen: the computer link (3 points; 1 if B exists) and the names and
request addresses between phones (2 points).

**A: what each browser shows.** *Windows, Edge (tried):* a red page, "Your connection isn't private. Attackers might be trying to
steal your information", then Advanced, then "Continue to 192.168.1.20 (unsafe)". *Mac and iPhone, Safari (read, not tried):*
"This Connection Is Not Private", Show Details, "visit this website", Visit Website, and "Not Secure" stays in the address bar [1].
*Android, Chrome (not tried):* expected to be like Edge, which shares its engine. How long each remembers the answer I could not find out.
We would be teaching people to click past the very warning that protects them elsewhere.

**B: how it works.** Each phone gets its own name under our domain, and makes its own secret key, which never leaves it. (One key
inside the app for everybody is not allowed: it would be cancelled as soon as someone reported it [2].) Plex does this for all its users [3].
Limits to know: Let's Encrypt gives 50 new certificates per domain a week, and more only on request, which takes weeks [4]; that would
hold back a launch. Certificates last 90 days or less, and no more than 47 days from March 2029 [5]: if our server stops, Remote
stops for everybody within weeks. That is why A must stay behind it, for no internet and for that day.

**C: why it is the weakest.** Six digits are far too few for a key: this PC tried all of them in 15 seconds. It would need the
same key exchange our phones use. And on a plain address browsers take away their own encryption, screen-stays-on, the clipboard and
background pages [6] (checked in Edge), so we would ship our own encryption code: slower, and one more thing to get wrong.

## What to tell Google

The form asks whether **all** the data the app collects is encrypted on its way, and counts data as collected when it leaves the
person's device [7]. It does not say how it sees two devices in one home. "No" is always honest and does not block the listing;
"Yes" would be untrue today.

## Recommendation

1. **Launch:** leave it as it is. The Remote card already says that others on the same Wi-Fi could see it. Answer "No".
2. **After launch:** B with A behind it, then the computer link and the phones' names: **about 16 points** and a small server to look after. Then "Yes" is true.
3. **Not C,** and not A alone: a warning about attackers is worse for a normal person than a plain page with an honest note.

If "Yes" is wanted before launch, A alone gets there for about 10 points, at the price of that warning.

*Prices and limits are from the pages below, read 12-23; the domain price from second-hand sources. The trial build (`a9d682e5c`, on this PC only)
never lands. Numbers: Note 9 queue 1301.*

[1] [Safari's warning](https://osxdaily.com/2021/03/17/fix-safari-connection-not-private-warning-iphone-ipad-mac) ·
[2] [Let's Encrypt on local devices](https://letsencrypt.org/docs/certificates-for-localhost) ·
[3] [How Plex does it](https://words.filippo.io/how-plex-is-doing-https-for-all-its-users) ·
[4] [Rate limits](https://letsencrypt.org/docs/rate-limits) ·
[5] [Certificate lifetimes](https://letsencrypt.org/docs/profiles) ·
[6] [What plain pages may not use](https://developer.mozilla.org/en-US/docs/Web/Security/Secure_Contexts/features_restricted_to_secure_contexts) ·
[7] [Google's Data safety form](https://support.google.com/googleplay/android-developer/answer/10787469)
