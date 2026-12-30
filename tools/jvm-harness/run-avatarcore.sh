#!/usr/bin/env bash
# The first Avatar's core: rigs and their checks, pose rules, smoothing, limbs, take replay, the sweep over clips. Eight tests that
# no runner named until 12-29.
set -u
cd "$(dirname "$0")/../.." || exit 1
. tools/jvm-harness/pure-java.sh
H=tools/jvm-harness
pure_java avatarcore - $H/AvatarRigAuthorTest.java $H/ResolverGateTest.java $H/LifeMathTest.java $H/OneEuroTest.java \
  $H/TrackingCoreTest.java $H/ParamTrackTest.java $H/ReplayMappingTest.java $H/SweepTimeMapperTest.java
