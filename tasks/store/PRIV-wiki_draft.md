# Draft: the privacy pages name the Wikipedia card (row PRIV-wiki)

**A draft for the store and legal session. Nothing here is published, and the four pages are unchanged on this branch.**
The changes are in [PRIV-wiki_draft.patch](PRIV-wiki_draft.patch), a `git diff` against `joy-creator` at `0d72bf761f` (12-29).
To use it: `git apply --check tasks/store/PRIV-wiki_draft.patch`, then `git apply` the same file.

Read in the code at that commit: `WikiApi`, `WikiWeb`, `WikiFinder`, `WikiCardSheet`, `WikiCardDoor` (`cc/joycreator/wiki/`) and
`cc/joycreator/web/SafeFetch.java`. No network traffic was watched.

## 1. PRIVACY.md

**A new row** in "What can leave your phone, and when", after the weather row and before "Check for updates, or open What's New":

- **When you...** "**Make a card from Wikipedia** (Studio, Add, Wikipedia card)"
- **What is sent.** "The words you search for, then the title of each article you tap and the file name of its picture, if it has one. The
  language you pick is part of the web address. The app also gives its name, its version and the address of its project page. No cookies, no
  phone model and nothing from your project. Nothing is sent when you open the search page or while you type: only when you press Search, tap
  an article, press Try again, or pick a language with words already typed"
- **Where.** "Wikipedia in the language you pick (for example en.wikipedia.org), and Wikimedia's picture sites (thumb.wikimedia.org or
  upload.wikimedia.org). For what they do with the request, see the Wikimedia Foundation Privacy Policy. Once the card is made, its words and
  picture are in your project, and showing or exporting it asks Wikipedia for nothing."

**Under the table**, Wikipedia joins the examples: "Ordinary web requests, like any, show your IP address to the host that answers them
(GitHub, OpenRouter, Wikipedia and so on)."

**In "Your control"**, the last point: "To stop anything leaving your phone: don't add an AI key or service address, leave location, weather
and Remote off, and don't search for a Wikipedia card, open What's New or check for updates."

## 2. docs/privacy.html

The same three changes in the same places. The page was made from the changed PRIVACY.md with the code of `tools/make_site.py`, not by hand.
Before the change that code gives today's page exactly, so the patch holds nothing else.

## 3. tasks/launch/store/privacy-policy.md

**The same new row**, after "Open My online library" and before "Send a crash report". The third column has no full stop at its end, as in the
other rows there.

**At the end of "More about cards"**, a new paragraph, because the text above it is about cards that load from the web and ask Allow first:
"A **Wikipedia card** is not one of these. It is made once, from the article you picked, and loads nothing from the web after that."

**In "Your control"**, the last point: "To keep everything on your phone: don't add an AI key, leave location, weather, Remote, "Join as a
camera" and the computer link off, use no web addresses in your cards, don't search for a Wikipedia card, and press "Not now" on crash reports
and when a card asks to load something."

**In the internal note at the top** (not published): "**12-29, read at `0d72bf761f`:** added: the Wikipedia card. Read in the code, not
watched on a real network."

The internet address needs no new words: the page already says any web request shows it.

## 4. tasks/launch/store/data-safety.md

**One answer looks like it changes: "In-app search history".** Today the form's draft answers No for it, in the App activity row of section 2.
Google's help page (answer 10787469, read 12-29) describes that type as what a person has searched for in the app, and counts data as
collected when the app sends it off the phone, whoever receives it. The app's maker receives nothing, but by those words that does not make
the answer No. This page already declares Joybot, weather and place names on the same reasoning. So the patch proposes:

- **Section 2, App activity:** "App activity (interactions, installed apps, other actions; for search history see C7)". Still No for the rest.
- **Section 3, a new row C7:** "**App activity: In-app search history** (the words searched for on the Wikipedia card's page, and the title of
  the article tapped; new 12-29, **proposed, for the legal session to decide**)".
  Collected: "Yes (as Google writes "collect"; the developer receives nothing)". Shared: "Yes". Processed ephemerally: "No".
  "Optional (nothing is sent until the person searches)". Purpose: "App functionality".
  Goes to: "Wikipedia in the language picked, and Wikimedia's picture sites". Then the places in the code.
- **Note on "ephemerally":** "We cannot promise that for an AI, map or weather company, or for Wikipedia (C7), so the honest answer is No."
- **"Shared" column:** C7 joins C1 to C4, and joins C2 to C4 in the sentence on Google's exemption.

**No other answer changes.** Everything the card sends goes over https, so "encrypted in transit" stays No for the reasons already given there.

**If the legal session decides nothing changes:** leave out the data-safety part
(`git apply --exclude=tasks/launch/store/data-safety.md tasks/store/PRIV-wiki_draft.patch`) and add this row to section 4 instead:

> | Wikipedia card (12-29) | The words searched for and the article tapped go to Wikipedia because the person asked for them; the developer receives nothing | `cc/joycreator/wiki/WikiApi.java`, `WikiCardSheet.java`; `cc/joycreator/web/SafeFetch.java` |

## Questions for the legal session

1. **Search history: declare it (C7), or not?** The draft says declare, as this form does elsewhere.
2. **"Shared" for C7: Yes or No?** Google exempts a transfer the person starts and would reasonably expect. A Search button on a page called
   "Wikipedia card" seems a clear case. The draft says Yes only to match C1 to C4.
3. **Does the title of the tapped article belong under search history,** or under another App activity type?
4. **Is naming the "Wikimedia Foundation Privacy Policy" enough,** or should the pages link to it? No other service on the pages has a link.
5. **"Last updated" on PRIVACY.md and the web page** is left at 14 November 2026. It should change on the day the new words are published.

## Questions for the owner

1. **Which page goes out?** privacy-policy.md is meant to replace PRIVACY.md once approved. If that happens first, only parts 3 and 4 are
   needed, and docs/privacy.html is made again from the new page.
2. **The question about declaring optional features** (question 7 in [owner-questions.md](../launch/store/owner-questions.md)) names Joybot,
   location labels, Remote and crash reports. If C7 is agreed, the Wikipedia card should be named there too.

## Seen on the way, not changed

- **A language already chosen, picked again, also searches** when words are typed (`WikiCardSheet.java` `pickLanguage`). The draft therefore
  says "pick a language"; `what-the-app-sends.md` and `DATA_SENT_CHECK_20261225.md` say "another language".
- **privacy-policy.md, "To keep everything on your phone"** does not mention My online library, the town name in Library details, the phone's
  speech service or speech model downloads, though the page itself lists them all.
- **PRIVACY.md is older than the app in other places** (Remote's network health check, outside parts in Remote's page and What's New, no word of phones
  filming together, crash reports or cards from the web). [DATA_SENT_CHECK_20261225.md](DATA_SENT_CHECK_20261225.md) section 5 has the list. This patch adds
  only Wikipedia, so PRIVACY.md would still not be up to date with it.
