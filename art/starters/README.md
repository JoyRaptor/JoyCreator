# Starter bodies and faces (AVA-i2)

**In the app since 2026-12-22**, as extras: the owner's own characters come first (`assets/avatar/mine/README.txt`).
These are the drawings the Avatar room's walk-through (`StarterSet` / `GuidedWalkView`) offers someone making a first
character, and the built-in characters on the Menu's shelf.

- **Bodies (4):** Puddle (small, raincoat), Stripes (tall, jumper and scarf), Bolt (tin robot), Bramble (furry monster).
- **Faces (6):** Juno (child), Mae (adult), Otis (adult, beard and hat), Nan (grandparent), Pixel (robot), Bramble (monster).
- Any face sits on any body: bodies show no skin, and every head is drawn round the same neck point.

## The art is code

Each starter is drawn by a small script onto layers (2x fine, 512 x 512 character space), the way the pilot's own
demo character is. No PSDs, no pictures in the repo.

| File | What it holds |
|---|---|
| `st-kit.js` | Brush kit: layers, outlines, the limb shape whose joint end has no outline |
| `st-mouths.js` | The eleven mouth shapes every face gets |
| `st-faces.js` | How a head is built (six angles) and the six faces |
| `st-bodies.js` | The four bodies and their exact limb pins |
| `st-rig.js` | Layers -> a moving character (the pilot's `AL.autoRig`), plus the walk-through's picks: `useBody`, `useFace`, `recolour`, ported line for line from `StarterOps.java` |
| `export.mjs` | Paints and rigs them in a headless browser and writes the app's files (below) |
| `page/` | The review page. `node art/starters/page/serve.mjs` serves it; `--list <file>` prints the files to publish |

They need `tools/avatarlab/al-{format,model,solve,gl,autorig,walk,inputs}.js`, used as they are.

## What the rig is given

- **Layer names** are the ones the automatic rig reads: `Left Arm` / `Right Arm` (one straight drawing each),
  `Head` > `Front`, `Left`, `Up`, `Down`, `Up Left`, `Down Left` (right side mirrored by the rig), each with
  `Nose`, `Mouth`, `Left/Right Eyebrow`, `Left/Right Eye` (`Rim`, `Blink`, `Pupil`, `Eyeball`), `Cheeks`, `Face`,
  and `Body` > `Torso`, `Left Leg`, `Right Leg`, plus anything that dangles.
- **Mouth shapes:** Neutral, Aa, Ee, Oh, W-Oo, M, F, L (sounds), Smile, Surprised, Frown (buttons). The button ids are
  the same on every starter (`st-smile`, `st-surprised`, `st-frown`).
- **Eyes:** the pupil looks about inside the eyeball; lids are made by the rig and slide inside the `Rim`; a `Blink`
  drawing takes over when shut. Nan (dot eyes) and Pixel (lit eyes) have no eyeball, so their lids cut the pupil.
- **Pins**, written in exactly (not guessed from pixels): shoulder / elbow / hand and hip / knee / ankle per limb
  (`body.pins`), the head's neck point (`body.neck`, also where a swapped head lands), the ground at y 468.
- **Joints:** a shoulder's round end has no outline and sits inside the torso in the torso's colour; a hip's round
  end is behind the torso. One soft shade per part, inside that part. No cast shadows.
- **Colours:** skin parts carry `noTone`, so the walk-through's hue turn leaves skin alone. Robot and monster turn all over.
- **Hair**, brows and beards carry `hair: "#rrggbb"`, the colour they were painted in: the clothes' colours leave them
  alone, and the walk's Hair step dyes them (`StarterOps.dye`). Something else drawn on the hair (a tie) keeps its colour.
- **Swinging parts:** braid, hoops, hat bobble, hair puffs, antenna, scarf end, tail.

## How they get into the app

`node art/starters/export.mjs` writes six files to `app/src/main/assets/avatar/starters/`: the four bodies wearing their
own face (Juno, Mae, Pixel, Bramble), and Otis's and Nan's faces on a body of the set. Run it again after changing a
drawing: the same drawings give the same bytes. What the app offers, and in which order, is the list
`app/src/main/assets/avatar/characters.json`; a name in the person's language is `avatar_starter_<id>` in
`strings_avatar_door.xml` (the list's own name is used until there is one).

Buttons have the same ids on every starter (`st-smile`...), so a new face never brings a second "Smile".

Checks: `tools/jvm-harness/run-avatar-firstrun.sh` (every face on every body, the default, hair, saving) and the emulator
test `AvatarStartersTest`, which pictures each of them. Not yet seen on a phone.
