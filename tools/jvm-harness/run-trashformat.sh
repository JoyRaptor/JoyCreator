#!/usr/bin/env bash
# The Trash list that is on phones today must still be read: its field names, folders and file name. Before 12-29 only a
# PowerShell file started this test, and no list named that.
set -u
cd "$(dirname "$0")/../.." || exit 1
. tools/jvm-harness/pure-java.sh
pure_java trashformat - tools/trash-tests/TrashFormatTest.java
