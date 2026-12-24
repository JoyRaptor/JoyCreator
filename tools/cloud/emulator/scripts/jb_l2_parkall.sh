# L2: full-resolution water, every tile leaving while water runs waits in the park (jb_park_all): no f16 store round trip.
. "$(dirname "${BASH_SOURCE[0]}")/jb_l2_common.sh" 2>/dev/null || . tools/cloud/emulator/scripts/jb_l2_common.sh
l2_run wc-round-fullres-parkall --ez jb_coarse_water false --ei jb_water_park_units 400 --ez jb_park_all true
