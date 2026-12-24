# L2: full-resolution water, park 96 (queue 102 config), now with the report's "leavings" (why each tile left the atlas).
. "$(dirname "${BASH_SOURCE[0]}")/jb_l2_common.sh" 2>/dev/null || . tools/cloud/emulator/scripts/jb_l2_common.sh
l2_run wc-round-fullres-park96 --ez jb_coarse_water false --ei jb_water_park_units 96
