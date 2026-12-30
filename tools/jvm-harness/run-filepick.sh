#!/usr/bin/env bash
# FILES-1: the film chooser's plain rules (what is shown, the order of choosing, the rows, names by number).
set -u
cd "$(dirname "$0")/../.." || exit 1
bash tools/files-tests/run.sh
