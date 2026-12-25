#!/usr/bin/env bash
# Starts tools/githooks-test/run-keyguard.sh from the Studio list: the guard that refuses a commit with a key in it.
exec bash "$(dirname "$0")/../githooks-test/run-keyguard.sh"
