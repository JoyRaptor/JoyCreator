#!/usr/bin/env bash
# Starts tools/motionref/run-motionref.sh from the Studio list: the motion blur reference tool's own test.
exec bash "$(dirname "$0")/../motionref/run-motionref.sh"
