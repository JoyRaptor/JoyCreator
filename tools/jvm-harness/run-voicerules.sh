#!/usr/bin/env bash
# Starts tools/voice-tests/run.sh from the Studio list: the voice recorder's rules: takes, punch-in, bookmarks, undo, silences.
exec bash "$(dirname "$0")/../voice-tests/run.sh"
