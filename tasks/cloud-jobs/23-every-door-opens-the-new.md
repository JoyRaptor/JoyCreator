# Job 23 (urgent): every door opens the new Avatar Studio, and every landed feature can actually be reached (owner, 12-03)

**His words:** "It said Avatar Studio parity was done. How come Avatar Studio on my phone looks like the same one from months ago?
Everything needs to be available for me to test. All the new things that landed should be available and accessible."

**Cause found:** there are two Avatar Studios. The new room is `cc.joycreator.avatar.AvatarRoomActivity`, where all AVA-1 and parity
work landed. The old one is `com.fadcam.ui.faditor.avatar.AvatarStudioActivity`. The lobby room tile opens the new one, but these
still open the OLD one:
- `MainActivity.java` ~1058 (`case "avatar"`, the lobby floor-word or deep-link route)
- `ui/library/LibraryOpener.java` `openAvatar` (opening a saved character from the Library)
- `ui/faditor/ai/ChatAssistantActivity.java` ~2607 (Joybot)
- `ui/FaditorMiniFragment.java` ~187
- `FaditorEditorActivity.java` ~45847 (the Studio "insert a character / rig" dialog; the newer dialog at ~45961 already uses the new room)

**Do:**
1. Point every door at `AvatarRoomActivity`. Where a door passes a character (a library dir, a project id or a rig), make the new room
   open that character (add the extra and handling in the new room if missing, with a host test of the intent → character mapping).
   Never lose the user's existing characters: if the old room's characters are stored differently, the new room must list and open
   them too (a one-time read or adapter, tested; never delete the old files).
2. Keep the old room reachable only as "Classic Avatar Studio" from the new room's menu (owner rule: keep the old behaviour selectable),
   not from any main door.
3. **Reachability sweep:** for every row of `tasks/STATE.md` and every cloud-job result in `tasks/cloud-jobs/results/` marked built
   since 11-20, find the user-facing door: the button, menu, tile or gesture that reaches it. If a feature has no door, is behind a
   hidden switch or is only reachable through an old screen, add the door in the obvious place (house look, hover label), or fix
   the routing. Write `tasks/audits/REACHABILITY_20261203.md`: feature → the door (exact taps) → reachable yes or fixed.
   This list doubles as the owner's test map, so write the taps plainly.
4. Compile the app and run the Studio and avatar suites. **Phone check owed:** each door opens the new room.
