# Draft phone screenshots (SH2-g)

Drafts for the owner and the art lane. Nothing here has been uploaded. Every picture is 1080 x 1920, as [STORE_SHOTS.md](../STORE_SHOTS.md) asks.
Taken 2026-12-22 on a cloud emulator (run 51234652648, 9 of 9 shots, after the wording pass: every room and button shows its final name) with made-up content only: generated colour clips, the app's own demo song, its sample title and Topps, and one drawn line.

| Picture | Use |
|---|---|
| `store_01_lobby` | Good |
| `store_02_studio` | Works; a real-looking film would sell it better than colour bands |
| `store_04_musicscape` | Strong |
| `store_05_titlescreen` | Strong; STORE_SHOTS asks for the owner's OK on TitleScreen first |
| `store_06_avatar` | Good: Topps with his controls in view |
| `store_07_joybrush` | Placeholder: needs a real drawing by the owner or the art lane |
| `store_09_joybot` | Better: a question and its answer. Not final: the greeting above them still says "free one", a word STORE_SHOTS keeps off pictures |
| `store_10_library` | Works; real work would sell it better than colour clips |

Not here: **Captions** (transcription cannot run on the emulator, so it needs an arm64 phone) and **Capture** (the emulator's camera shows a test picture).

Make them again: `tools/cloud-build.ps1 emulator <branch> store_shots phone33`, then `python -B tools/show/compose_store_shots.py <folder with the store_*.png>`.
