# The same with a line on every layer.
. tools/cloud/emulator/scripts/jb_bigline_common.sh
bench_steps many "manylayers 16 joybrush.softair lines;saveleave;wait 90000;linecheck many;lineopen many;saveleave;wait 90000"
