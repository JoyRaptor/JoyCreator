# Every outside website the app's code names

`tools/check_hosts.py` reads this list on every push: a website in the app's code that is not here fails. The second column is the
name of a row on [what-the-app-sends.md](what-the-app-sends.md), where it says what goes out and when, or "not asked:" and why.
A new website: first its row on that page, then a line here.

Not seen by the check: websites put together while the app runs or named by an answer, a project or a download; addresses the
person types; and websites inside the libraries the app brings along (read by hand in [DATA_SENT_CHECK_20261225.md](../../store/DATA_SENT_CHECK_20261225.md), section 3).

| Website | Where it stands on the page |
|---|---|
| `openrouter.ai` | Joybot on your own AI key; Joybot making a picture; Lists of AI models; Links opened on a tap |
| `api.openai.com` | Joybot on your own AI key |
| `api.anthropic.com` | Joybot on your own AI key |
| `generativelanguage.googleapis.com` | Joybot on your own AI key |
| `api.groq.com` | Joybot on your own AI key |
| `api.x.ai` | Joybot on your own AI key |
| `alphacephei.com` | Speech model downloads |
| `huggingface.co` | Speech model downloads |
| `api.open-meteo.com` | Weather, place names |
| `nominatim.openstreetmap.org` | Weather, place names |
| `*.wikipedia.org` | Wikipedia card |
| `commons.wikimedia.org` | Wikipedia card |
| `thumb.wikimedia.org` | Wikipedia card |
| `upload.wikimedia.org` | Wikipedia card |
| `github.com` | Update check and What's New; Links opened on a tap |
| `raw.githubusercontent.com` | Update check and What's New |
| `chatgpt.com` | Links opened on a tap |
| `gemini.google.com` | Links opened on a tap |
| `claude.ai` | Links opened on a tap |
| `openart.ai` | Links opened on a tap |
| `copilot.microsoft.com` | Links opened on a tap |
| `console.anthropic.com` | Links opened on a tap |
| `platform.openai.com` | Links opened on a tap |
| `play.google.com` | Links opened on a tap |
| `creativecommons.org` | not asked: the Wikipedia card compares a licence's address with it and writes it on the card |
| `ai.openart.app` | not asked: the name of the OpenArt app on the phone, not a website |
| `schemas.android.com` | not asked: the name of Android's own layout words |
| `www.w3.org` | not asked: the name of the drawing language SVG |
| `gsap.com` | not asked: the maker's name and licence at the top of the animation script |
