# L2: coarse water (2 x 2 cells; queue 102 differed on 65 tiles with 13 parked), every leaving tile parked (jb_park_all).
. "$(dirname "${BASH_SOURCE[0]}")/jb_l2_common.sh" 2>/dev/null || . tools/cloud/emulator/scripts/jb_l2_common.sh
l2_run wc-round-coarse-parkall --ez jb_coarse_water true --ei jb_water_park_units 400 --ez jb_park_all true
