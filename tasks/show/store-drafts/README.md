# Draft store pictures (SH2-g)

Drafts for the owner to choose from. **Nothing here has been uploaded.** Taken 12-24 with the app of that day on cloud emulators.
The screens are real and only scaled; nothing on them is redrawn (Studio's has Joybot and two of its own chat bubbles laid on top). No private footage, no real face or name.

## Phone, 1080 x 1920, in the order they would stand in the store

| Picture | Words | Alt text (140 letters at most) |
|---|---|---|
| `store_1_joybrush` | Paint in thick oil | A fox at sunset painted in thick oil on the JoyBrush canvas, with the tool strip down the side. |
| `store_2_avatar` | Make your drawing move | Topps, a drawn dinosaur, talking in a sunset scene, with the controls that turn his head and move his mouth. |
| `store_3_studio` | Tell Joybot what to cut | Joy Creator Studio with a painted film on the timeline; Joybot is asked to cut the boring start and says it is done. |
| `store_4_musicscape` | See your music | A glowing city of sound bars moving with a song in MusicScape. |
| `store_5_titlescreen` | Titles like a film poster | The word Foxfire burning in TitleScreen, above a shelf of other title looks. |
| `store_6_fan` | Record and draw on any screen | A screen being recorded while someone draws on it in yellow, with the floating Fan of pens and colours open. |
| `store_7_camera` | Film it. Then cut it. | The camera page filming a painting on an easel, with focus and light held by a tap. |

## Tablet, 1920 x 1080

The app alone, because Google asks for no added words on tablets: `tablet_1_joybrush`, `tablet_2_avatar`, `tablet_3_studio`,
`tablet_4_musicscape`, `tablet_7_camera`. (Four is Google's least.) TitleScreen is left out: its shelf was still half empty when photographed.

## What is ours in them, and what to know

- The two fox paintings were painted by JoyBrush itself, stroke by stroke from a list, with its thick oil brush. Studio's film is that painting being made,
  a MusicScape song and a TitleScreen title.
- **Joybot's answer was a stand-in.** The emulator has no AI account, so a pretend service answered with the same steps a real one
  sends; the app's own cut, its card and its before and after are real. The two chat bubbles are cut from that screen and laid
  larger over Studio, beside Joybot in the owner's own drawing.
- **The camera's subject is ours.** An emulator has no real camera, so its test picture was swapped for a drawn easel scene; the page round it is untouched.
- Topps is the owner's own character, with the part names he gave ("Tops", "Layer 7") showing.
- Not shown: captions (the emulator cannot transcribe).

## Set beside the shelf (12-24, FlipaClip, Infinite Painter and CapCut)

At the size of the store's shelf the words read at a glance and each picture has one thing to look at. FlipaClip has bold words and
bright fields like these; Infinite Painter leads with art, as ours does, in smaller words on black.

## Make them again

1. The raw screens: `store_paint_oil`, `store_studio` (`tools/cloud-build.ps1 emulator <branch> <script> phone` or `tablet`) and
   the tests `StoreAvatarTest`, `StoreTitleScreenTest`, `StoreMusicScapeTest`, `StoreCameraTest`, `StoreFanTest` and their `StoreWide...` pairs (`avatar-emulator`).
2. Name them `phone_<name>.png` and `tablet_<name>.png` in one folder, with `pop_studio.png` from here (Joybot and the two bubbles), then `python -B tools/show/compose_store_shots.py <folder>`.
