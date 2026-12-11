# Dialog kit shots (DLG-a, 2026-12-11)

One emulator shot per `DialogKind` (all 33 values of the enum; the 24 the audit counts are among them) and one per toast kind, rendered through the real `StudioDialog` / `JoyToast` route by the debug bench `DialogBenchActivity` (`--es kind kit_<kind>` or `toast_<kind>`). Contact sheet: [index.html](index.html). Words in the shots are bench sample words per kind, not the real call sites; the real calls per kind are in [DLG_A_KINDS_20261210](../../audits/DLG_A_KINDS_20261210.md).

Source: scripts `dialog_kit_all_a..d.sh` and `dialog_kit_toasts.sh` (tools/cloud/emulator/scripts), phone33 emulator (API 33, glass look, upright). Runs: 48838251098, 48838819466, 48838883786, 48838945343 (kits, APK from 48835859767), 48840232501 (toasts). All shots were looked at.

The old (pre-kit) look: no pre-kit dialog screenshots exist in tasks/screens, so there are no before shots; only after.

Seen in the shots: Joybot sits clear of the words in every toast; in the PICK, MENU and SETTING_LIST lists the last row sits beside his corner and the bench list is tall enough that his head touches the last row (no text overlap seen).

| Kind | Shot | Real calls |
|---|---|---|
| AI_JOB | [kit_ai_job.jpg](kit_ai_job.jpg) | 0 (not used by a call yet) |
| COST | [kit_cost.jpg](kit_cost.jpg) | 0 (not used by a call yet) |
| DELETE | [kit_delete.jpg](kit_delete.jpg) | 36 |
| ERROR | [kit_error.jpg](kit_error.jpg) | 1 |
| ERROR_EXPORT | [kit_error_export.jpg](kit_error_export.jpg) | 2 |
| ERROR_FILE | [kit_error_file.jpg](kit_error_file.jpg) | 2 |
| EXPORT | [kit_export.jpg](kit_export.jpg) | 0 (not used by a call yet) |
| FORK | [kit_fork.jpg](kit_fork.jpg) | 13 |
| HELP | [kit_help.jpg](kit_help.jpg) | 3 |
| INSTALL | [kit_install.jpg](kit_install.jpg) | 0 (not used by a call yet) |
| MENU | [kit_menu.jpg](kit_menu.jpg) | 15 |
| NAME | [kit_name.jpg](kit_name.jpg) | 28 |
| NOTICE | [kit_notice.jpg](kit_notice.jpg) | 0 (not used by a call yet) |
| NUMBER | [kit_number.jpg](kit_number.jpg) | 15 |
| OVERWRITE | [kit_overwrite.jpg](kit_overwrite.jpg) | 2 |
| PERMISSION | [kit_permission.jpg](kit_permission.jpg) | 1 |
| PERMISSION_MIC | [kit_permission_mic.jpg](kit_permission_mic.jpg) | 0 (not used by a call yet) |
| PICK | [kit_pick.jpg](kit_pick.jpg) | 42 |
| PICKER_GRID | [kit_picker_grid.jpg](kit_picker_grid.jpg) | 15 |
| PIN | [kit_pin.jpg](kit_pin.jpg) | 0 (not used by a call yet) |
| RESET | [kit_reset.jpg](kit_reset.jpg) | 3 |
| RESULT | [kit_result.jpg](kit_result.jpg) | 4 |
| SETTING_LIST | [kit_setting_list.jpg](kit_setting_list.jpg) | 6 |
| TRACKING | [kit_tracking.jpg](kit_tracking.jpg) | 2 |
| TRANSCRIBE | [kit_transcribe.jpg](kit_transcribe.jpg) | 0 (not used by a call yet) |
| UNLOCK | [kit_unlock.jpg](kit_unlock.jpg) | 1 |
| WARN | [kit_warn.jpg](kit_warn.jpg) | 1 |
| WARN_MISSING | [kit_warn_missing.jpg](kit_warn_missing.jpg) | 2 |
| WARN_PHONE | [kit_warn_phone.jpg](kit_warn_phone.jpg) | 1 |
| WELCOME | [kit_welcome.jpg](kit_welcome.jpg) | 0 (not used by a call yet) |
| WORDS | [kit_words.jpg](kit_words.jpg) | 5 |
| WORKING | [kit_working.jpg](kit_working.jpg) | 2 |
| YES_NO | [kit_yes_no.jpg](kit_yes_no.jpg) | 24 |

| Toast | Shot |
|---|---|
| action | [toast_action.jpg](toast_action.jpg) |
| done | [toast_done.jpg](toast_done.jpg) |
| error | [toast_error.jpg](toast_error.jpg) |
| select | [toast_select.jpg](toast_select.jpg) |
| warn | [toast_warn.jpg](toast_warn.jpg) |
