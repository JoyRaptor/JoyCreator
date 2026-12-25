#!/usr/bin/env bash
# The Settings hub's own tests (tools/settingshub-tests), by a name run-studio-all.sh can run: until 12-25 no list named
# them, and for 15 days nobody saw that they could not start.
exec bash "$(dirname "$0")/../settingshub-tests/run.sh"
