# Job 22: Joybot gets 7 or 8 new idle animations (owner, 12-03)

**His words:** "Have the agent invent about 7 or 8 more idle animations, using and reusing the frames we have, and implement them with
their timing and triggers, so that he is an interesting character to watch when nothing's happening."

**Read first:** `tasks/joybot/JOYBOT_ANIMATION_PRINCIPLES.md`, the existing idle set and the sprite sheets.

**Do:**
1. Invent 8 idles in his character: curious, a little mischievous, cute above all. For example: he notices something off-screen and
   peeks; tries to balance on one ring and wobbles; yawns and nods off, then startles awake; polishes his face; practises a bow and
   overdoes it; plays with a speck of dust; does a tiny dance when the music room is open; looks at the user and waves. Use only
   existing frames, combined with squash, stretch, offsets and timing.
2. Write each one up in `tasks/joybot/IDLES_20261203.md`: frames, timing, its trigger (time idle, the room, the time of day, what the
   user just did), how often, and a cooldown so the same one never repeats back to back. Add the new rulings to the principles doc.
3. Implement them through the existing idle scheduler, with host tests for the scheduling (weights, cooldowns, triggers). Show they
   fail first.

Compile the app and run the Joybot suites. **Phone check owed:** leave the app idle in a few rooms and watch the variety.
