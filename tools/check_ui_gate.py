#!/usr/bin/env python3
"""One gate for new buttons and words (W1-P106).

Runs the label and word checks that already exist, one after another, and fails if any of them does:
  - every tappable view has a spoken name, so it gets a hover label        (check_hover_labels, check_hover_code)
  - no new hard-coded English on screen                                    (check_hardcoded_english)
  - every translated string file is well formed                            (check_strings, and test_check_strings:
    words or plural forms not translated yet fall back and pass, a wrong one fails)
  - no new raw technical error shown to the person                         (check_plain_errors)
  - no new action that changes the work without an undo step               (check_undo_steps)
  - every outside website the code names is on the written list             (check_hosts, test_check_hosts)
  - part previews stay where they were done                                (check_part_previews)
  - every promise of the hover widget keeps its test                       (check_hover_contract)
  - every lobby demo clip has the right shape, length and size             (check_lobby_demos)
  - a message is seen above an open sheet or dialog                         (check_toast_on_top)
  - every test script runs on GitHub by itself                             (check_test_lists, test_check_test_lists)
  - the words a person sees: no old names, no jargon, no misspellings     (check_visible_words)
  - the palette's cyan and pink, and JoyBrush's colours, from one place    (check_palette_hex, check_joybrush_tokens)
  - Detect keeps the house look; the web SpriteLab is the real tool        (check_detect_restyle, check_spritelab_web)
  - JoyBrush's live pages have no broken links; its blending sums hold     (check_joybrush_docs, check_ordered_contributions)
  - a test that leaves work out says so, and is on a list                  (check_no_silent_skips, test_check_no_silent_skips)
  - what Android may carry off the phone follows the written list           (check_backup_rules, test_check_backup_rules)
Each check keeps its own baseline file, so an old gap never fails the gate; only a NEW one does.

Usage: python -B tools/check_ui_gate.py            (from anywhere in the repo; exit 0 = all clear)
       python -B tools/check_ui_gate.py --list     (just print what it runs)
The build workflow runs it before compiling (`.github/workflows/build.yml`, step "UI label and word gate").
"""
import os
import subprocess
import sys
import time

HERE = os.path.dirname(os.path.abspath(__file__))
CHECKS = [
    ("hover labels (layouts)", "check_hover_labels.py"),
    ("hover labels (views built in code)", "check_hover_code.py"),
    ("the hover label check itself, code", "test_check_hover_code.py"),
    ("hard-coded English", "check_hardcoded_english.py"),
    ("the hard-coded English check itself, buttons", "test_check_hardcoded_english_buttons.py"),
    ("the hard-coded English check itself, layouts", "test_check_hardcoded_english_xml.py"),
    ("translation files", "check_strings.py"),
    ("the translation check itself", "test_check_strings.py"),
    ("times follow the phone's clock", "check_clock_times.py"),
    ("plain error words", "check_plain_errors.py"),
    ("the words a person sees", "check_visible_words.py"),
    ("undo steps", "check_undo_steps.py"),
    ("part previews", "check_part_previews.py"),
    ("removed FadCam leftovers stay removed", "check_dead_fadcam.py"),
    ("debug-only hooks stay out of release", "check_debug_only_hooks.py"),
    ("outside websites are on the list", "check_hosts.py"),
    ("the website check itself", "test_check_hosts.py"),
    ("the hover widget's promises have tests", "check_hover_contract.py"),
    ("the lobby's demo clips fit", "check_lobby_demos.py"),
    ("messages show above open sheets", "check_toast_on_top.py"),
    ("cyan and pink come from the palette", "check_palette_hex.py"),
    ("JoyBrush's colours match Studio's", "check_joybrush_tokens.py"),
    ("Detect keeps the house look", "check_detect_restyle.py"),
    ("the web SpriteLab is the real tool", "check_spritelab_web.py"),
    ("JoyBrush's live pages: links", "check_joybrush_docs.py"),
    ("JoyBrush's blending sums", "check_ordered_contributions.py"),
    ("every test script is on a list", "check_test_lists.py"),
    ("the list check itself", "test_check_test_lists.py"),
    ("a test says what it leaves out", "check_no_silent_skips.py"),
    ("the silent skip check itself", "test_check_no_silent_skips.py"),
    ("backup rules follow the list", "check_backup_rules.py"),
    ("the backup rules check itself", "test_check_backup_rules.py"),
]


def main(argv):
    if "--list" in argv:
        for name, script in CHECKS:
            print("%-38s tools/%s" % (name, script))
        return 0
    failed = []
    for name, script in CHECKS:
        t0 = time.time()
        proc = subprocess.run(
            [sys.executable, "-B", os.path.join(HERE, script)],
            cwd=os.path.dirname(HERE), stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
            universal_newlines=True, errors="replace",
        )
        last = [l for l in proc.stdout.splitlines() if l.strip()][-1:] or [""]
        ok = proc.returncode == 0
        print("%s  %-38s %5.1fs  %s" % ("PASS" if ok else "FAIL", name, time.time() - t0, last[0][:110]))
        if not ok:
            failed.append(name)
            print(proc.stdout[-2500:])
    if failed:
        print("\nUI gate FAILED: " + ", ".join(failed))
        return 1
    print("\nUI gate: all %d checks clear" % len(CHECKS))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
