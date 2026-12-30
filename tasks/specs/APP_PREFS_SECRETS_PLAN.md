# The phone's own values leave app_prefs: a plan

No code yet. This says what would move, where to, how a phone that already has the app is carried over, and
in which order. It follows `tools/backup_inventory.txt`, where `app_prefs` is marked `never` "to be split".

Line numbers are as of joy-creator 5f902e0660. "Read" means the file was read at that line; nothing here was run.

## 1. Why

`app_prefs` is the app's main settings store. It stays on the phone during a move because a few of its
values belong to one phone only. Once those live elsewhere, the rest (looks, choices, language) can go
along to a new phone.

## 2. Which keys leave

| key | what it is | written and read at |
| --- | --- | --- |
| `remote_pairing_code` | the remote's sign-in value (the code) | `com/fadcam/streaming/RemoteAuthManager.java` 46, 50, 58 |
| `remote_auth_password_hash` | the remote's sign-in value (the password, as kept) | `Constants.java` 87; `RemoteAuthManager.java` 58, 70, 103, 110, 115, 119 |
| `remote_auth_sessions` | the remote's sign-in values (who is signed in) | `Constants.java` 88; `RemoteAuthManager.java` 210, 217 |
| `remote_trust_on`, `remote_trust_ssid`, `remote_trust_gateway` | the network the remote trusts | `com/fadcam/streaming/RemoteTrustStore.java` 20-22, 33, 46, 57, 64, 70 |
| `applock_enabled` | whether the app lock is on | `SharedPreferencesManager.java` 128, 130 |
| `applock_session_unlocked` | whether it is open right now | `SharedPreferencesManager.java` 133-140; set at start in `FadCamApplication.java` 80 |

Both remote classes open the store themselves (`RemoteAuthManager.java` 31, `RemoteTrustStore.java` 29).
The lock's two keys go through `SharedPreferencesManager`'s own store (line 39).

Who asks for them, without touching the store (no change needed there, read):
`cc/joycreator/remote/RemoteHttpServer.java` 54; `com/fadcam/streaming/RemoteStreamService.java` 137, 143;
`com/fadcam/ui/remote/RemoteCardFragment.java` 183, 200, 256, 340, 352, 411, 429;
`com/fadcam/ui/library/LibraryLock.java` 27, 38; `com/fadcam/ui/trash/TrashLock.java` 23, 35;
`com/fadcam/ui/livepage/LockPageFragment.java` 59, 73, 102, 131; `com/fadcam/ui/SecuritySettingsFragment.java`
85, 108, 319, 378; `com/fadcam/ui/RecordsFragment.java` 1989, 5241-5248; `com/fadcam/ui/TrashFragment.java` 1266;
`com/fadcam/ui/settingshub/SettingsStatus.java` 146.

`RecordsFragment.java` 5234 and `TrashFragment.java` 111 each name `"applock_enabled"` as a constant of their
own. Not checked whether either constant is still used; if it is, it reads the old place and must follow.

Already gone: `ai_api_key` (the branch `surface/ai-key-never-plain` removes it at start).

Stays in `app_prefs`, looked at and left: `ai_base_url` (`AiService.java` 21, 45, 74), an address the person
typed. Not checked whether an address can carry a sign-in value inside it; if it can, it joins the list.

The app lock's PIN is not in `app_prefs`: the lock library keeps it in `pin__preferences`, already `never`.

## 3. The new file

Name: `joy_this_phone` (shared preferences).

Inventory line:

```
prefs | joy_this_phone | never | the app lock's switch and the remote's sign-in values; they belong to this phone
```

`tools/check_backup_rules.py` already asks for what follows from that: the store on the list as soon as the
code opens it, and its own exclude line in all three sets (cloud, device transfer, the older file).

## 4. Carrying an existing phone over, once

One place does it: when the app starts, in the main process, before anything reads these keys
(`FadCamApplication.onCreate`, ahead of line 80).

For each key of section 2 that `app_prefs` holds:

1. write the value into `joy_this_phone` and wait until it is on disk (`commit`, not `apply`);
2. then remove it from `app_prefs`.

A key `app_prefs` does not hold is left alone in `joy_this_phone`.

The rule that makes this safe to repeat: **a value found in `app_prefs` is the later one and takes the place
of the one in `joy_this_phone`.** Only a build that does not know the new file writes there.

- **The app is killed between 1 and 2.** Both stores hold the same value. The next start does both steps
  again; the result is the same. Nothing is lost and nothing is doubled.
- **The app is killed before 1.** Nothing has changed; the next start begins again.
- **An older build is installed over it afterwards.** It does not find these keys in `app_prefs` and behaves
  as on a fresh phone for the lock's switch and the remote, until the newer build returns. What it writes
  meanwhile goes to `app_prefs`; when the newer build starts again, those values are the later ones and are
  carried over by the same rule. A key the older build never wrote keeps its value in `joy_this_phone`.
  This is to be said in the release note of the build that brings the change. Android refuses an older
  build over a newer one unless it is forced, so this is a developer's case.
- **The settings file a person saves and loads** (`cc/joycreator/settings/SettingsFile.java`) already leaves
  these out by name (line 69: the kinds `applock`, `remote_`). `joy_this_phone` is not added to its stores,
  so nothing changes for it.

Not checked: whether anything reads these keys from another process. `AfterKill.java` says every recorder
lives in the main process; the remote's service was not checked for this.

## 5. Tests

Exist today:

- `tools/check_backup_rules.py` and `tools/test_check_backup_rules.py`: a new store must be on the list, a
  `never` store must have its own lines. They fail on their own if the new file is opened without them.
- `app/src/androidTest/java/com/fadcam/fadrec/ui/SettingsFileTest.java` (lines 60, 68-69, 82-83, 117): the
  saved settings file leaves the lock and the remote out. It seeds these keys in `app_prefs`; the seeds move.
- `app/src/androidTest/java/com/fadcam/SettingsStoreTest.java` (line 192) with its recorded answers in
  `app/src/androidTest/assets/settings_store.txt` (172-173, 427, 549-556, 1664-1665) and `old_settings.xml`
  (16, 129): what `SharedPreferencesManager` answers and writes. The lock's lines are recorded anew.
- `tools/jvm-harness/run-remotelogin.sh`, `run-remote-lock.sh`: the remote's sign-in rules, apart from the
  store. Expected to be untouched; not run for this plan.
- `tools/cloud/emulator/scripts/backup_move.sh` (branch `surface/backup-proof`): a move on an emulator,
  compared with the list.

New, each failing first:

- `tools/jvm-harness/run-thisphone.sh`: the carrying rules alone, with two stores in memory: carried once;
  stopped between the two steps and started again; a later value in `app_prefs` wins; a key that is absent
  is left alone; nothing of section 2 remains in `app_prefs` afterwards.
- `SettingsStoreTest`: after a start on `old_settings.xml`, the lock's switch answers as before and the key
  is no longer in `app_prefs`.
- An instrumented test for the remote: a code set by the build before is still the code after the start,
  and a signed-in browser stays signed in.
- `backup_move.sh`: `joy_this_phone` is absent after the move.

## 6. Order of commits, and whose fence

| # | commit | touches | fence |
| --- | --- | --- | --- |
| 1 | the carrying rules as a class apart from Android, with `run-thisphone.sh` (red, then green) | a new class, the harness | none |
| 2 | the lock's two keys read and written in `joy_this_phone`; the carry at start; the list line and the exclude lines; `SettingsStoreTest` recorded anew | `SharedPreferencesManager.java`, `FadCamApplication.java`, `tools/backup_inventory.txt`, both rules files, the test's assets | the settings store (whoever holds `SettingsStoreTest`) |
| 3 | the remote's keys read and written in `joy_this_phone` | `com/fadcam/streaming/RemoteAuthManager.java`, `RemoteTrustStore.java` | **streaming/ and the remote: the owner must agree first** |
| 4 | `SettingsFileTest` seeds follow; the two stray constants of section 2, if used | tests, `RecordsFragment.java`, `TrashFragment.java` | none known |
| 5 | the emulator walk run again; what came back against the list | nothing in the app | none |

Commits 2 and 3 can be swapped. Each one alone leaves a working app: a key is either wholly in the old place
or wholly in the new one.

## 7. Then `app_prefs` could travel

After section 6 nothing in `app_prefs` is a sign-in value. What would still tie it to one phone:

| key or kind | why | where |
| --- | --- | --- |
| `storage_mode`, `custom_storage_uri` | the folder chosen on the old phone; the permission for it does not travel | `SharedPreferencesManager.java` 200-211 |
| `opened_video_uris` | addresses of films on the old phone | `Constants.java` 538; `SharedPreferencesManager.java` 221-231 |
| the running-take keys: `PREF_IS_RECORDING_IN_PROGRESS`, `PREF_IS_SCREEN_RECORDING_IN_PROGRESS`, `PREF_SCREEN_RECORDING_STATE`, `recording_start_time`, `recording_pause_started_at`, `recording_accumulated_paused_duration` | a take that was running there | `Constants.java` 41-43, 107, 364, 366 |
| `video_pos_*`, `update_last_*`, `battery_mah`, `fadex_notification_history` | this phone's own counts and places | `SettingsFile.java` 67-69 |
| any value that is a place (`content://`, `file:/`, `/storage/`, `/data/`) | a place on one phone means nothing on another | `SettingsFile.java` 91-95 |
| the two first-start keys (`Constants.COMPLETED_ONBOARDING_KEY`, `FIRST_INSTALL_CHECKED_KEY`) | to be decided: the welcome is asked for the permissions of the new phone | `SettingsFile.java` 64; `MainActivity.java` 450-458 |

The rules files cannot leave out single keys, only whole stores. So these are dropped on arrival, by the app:

- `SettingsFile.phonesOwn(name, value)` (line 80) already answers "does this belong to one phone" for
  exactly this list. On arrival every key of `app_prefs` for which it says yes is removed, before anything
  reads the store.
- "On arrival" is the sign described in `tasks/specs/AFTER_A_MOVE.md` (a marker that is absent while a
  travelled store is present). The drop happens once, before the marker is written.
- The running-take keys are also cleared on every start already (`cc/joycreator/record/AfterKill.java` 22-39),
  so a take that was running on the old phone is not taken for one here even without the drop.

The list line then changes from `never` to `transfer`, and the exclude lines for `app_prefs` leave the
device-transfer set only (cloud backup stays as it is). A test for it: the emulator walk seeds each key of
this section, moves, opens the app once, and finds none of them; the looks and choices are there.

Not checked: every key of `app_prefs` one by one. The list above is what `SettingsFile` names today plus what
was met while reading; a full walk through the store's keys belongs before the verdict changes.
