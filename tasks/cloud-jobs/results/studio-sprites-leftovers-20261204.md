# Studio and sprites/VisLab leftovers, second pass (12-04)

Session retired at 87% context. Branch `claude/cranky-jennings-643dd6`, pushed as `claude/studio-leftovers2-20261204`.

## Built
| Item | What the owner gets | Proof (new test failed before the change, passes now) |
|---|---|---|
| Shared files start a project | Share pictures, clips or sounds in and start a project; sounds land on the sound lane; pictures alone hold until a longer sound ends | `run-sharedstart.sh` |
| Naming layers (BOT-4) | Sprite bars say the sheet name; picked sounds are called by their file; a name chip on the main strip; picture layers in the missing and relink lists; relinking keeps a given name | `run-itemlabel.sh` |
| Title looks | Look row: Letters, "Look's font" (default) or "My font". Look sliders (TX-01) were already built | `run-titlestyle.sh` |
| VisLab key knobs | 3-4 sliders per look under "This look's own" in Studio's VisLab drawer; keyable | `run-vis-keyknobs.sh`, vislab suites still pass |

Nothing was tried on a phone or emulator.

## Not built: Joybot's chat as a wide-screen panel (TAB-1 K7)
Not started beyond reading the 12-04 handoff on the TAB-1 card. It needs the chat (`ai/ChatAssistantActivity`, over
5,000 lines) moved into a view the editor hosts, then placed by `layoutSideDrawers` / `DrawerPlace`, from 840 dp,
360 dp wide, right, full height, without shrinking the picture. Give it a fresh session of its own.

## Not built: VisLab V2, the per-frame GPU to CPU to GPU copy in Studio
Not looked at. Start from `tasks/VISLAB_REVIEW_V1_V5_20261101.md`, "V2 proposal": GPU time outweighs the copy there,
so measure first. For an Opus session. Note 9 rule: program size is the cost.

## Phone check owed
Share two pictures and a song with no project open; rename a main clip and see the chip; pick a sound; relink a missing
picture layer; a looked title with My font (preview and export); VisLab key knobs on two looks, one keyed, and export.
