# Job 21: Joybot tumbles when flicked, leaves his shouts behind, can be picked up, takes notes again, hops on options (owner, 12-03)

**Read first:** `tasks/joybot/JOYBOT_ANIMATION_PRINCIPLES.md` (the owner's rulings on Joybot motion; follow them), the Joybot sprite
sheets and how frames are named and drawn, and the Joybot cards (BOT-2, BOT-5, BOT-7) for where his actor and chat live.

**His words, condensed:**
1. **Tumbling:** "When you flick Joybot he needs to tumble more realistically. Use some frames from bowing, dancing, nervous or
   others to give the illusion of tumbles and spin, so it feels like he's tumbling in three axes." Build a tumble sequence from
   existing frames (squash, stretch, a flip with scaleX through 0, rotation, frames that read as back or side views) timed to the flight.
   Make no new art.
2. **Shouts left behind:** "When you flick him the 'weee' goes with him. Instead the letters should be emitted as if left behind:
   'weeeee e e e e e   e     e'."
   - Variants: "Aghhhh", "Yeet!", "Yeeeeeeeeeeeee", "Waaaaaa", "Oof".
   - Short ones (Yeet!, Oof) are whole words left at the launch point.
   - Long ones are open-ended: letters dropped one by one along his path, spacing growing with speed, each fading where it was dropped.
3. **Hitting a wall:** "ah", "ow", "oof", "uh" or "ngk" appears ON the wall at the point of impact, pops out and comically fades away.
4. **Picking him up:** "The user should be able to tap and drag on him to lift him up, and he may gently hover there for a little
   bit and fall to the ground, or fly to the ground with his hovering rings, and return to his spot."
5. **The regression:** "On my Note 9, when I started typing, he was not taking notes. Before, when I typed, he would take notes as we
   went." Find what stopped the note-taking reaction to typing (`git log -S` on the trigger, typing listeners, recent Joybot or chat
   changes). Add a failing-first test of the trigger logic, then fix it.
6. **Hopping on options:** "When options are given, he should sometimes hop on them as they come in, to make it feel more cinematic
   and interactive." Not every time; vary it, following the principles doc.

7. **Scooting and nudging (owner, later 12-03):** "Light touches to his edges, or drags along the bottom, can scoot him. He'll
   interact with your finger and walk away from it. Or he gets nudged by your finger with momentum, glides to a stop, dusts himself
   off, sits there a little while, and then, when he feels like it, travels back." Tell a light edge touch or bottom drag apart from
   the grab-to-lift of item 4 and the flick, with thresholds in a tested class. Two responses:
   - He walks away from a slow finger.
   - A quick nudge sends him gliding with friction; then he dusts himself off, rests for a random while, and walks or flies home.

Put the pure logic (flight path, trail letter emission, wall hit point, which word, hop scheduling) in small classes with host tests.
Joybot always animates (never still, even with reduced motion: slower, not off). Compile the app and run the Joybot suites.
**Phone check owed:** flick him (tumble, trail, wall word), drag-lift-hover-return, type a chat message (he takes notes), receive
options (he sometimes hops).
