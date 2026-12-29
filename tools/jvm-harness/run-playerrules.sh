#!/usr/bin/env bash
# Starts tools/player-tests/run.sh from the Studio list: the player's rules: gestures, skips, resume, frame names.
exec bash "$(dirname "$0")/../player-tests/run.sh"
