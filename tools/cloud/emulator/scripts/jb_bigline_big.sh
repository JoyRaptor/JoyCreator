# Many painted layers and one line: saved as on leaving, reopened with every layer and line, saved again.
. tools/cloud/emulator/scripts/jb_bigline_common.sh
bench_steps big "manylayers 16 joybrush.softair oneline;saveleave;wait 90000;linecheck big;lineopen big;saveleave;wait 90000"
