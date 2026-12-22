#!/usr/bin/env bash
# LivePiecesTest: the live picture Remote hands to a browser, and who is watching. Pure Java.
# Fail-first: each planted fault below is applied to a COPY of the source and the test must FAIL on it.
set -u
cd "$(dirname "$0")/../.." || exit 1
S=app/src/main/java/cc/joycreator/remote
OUT=tools/jvm-harness/out-livepieces.$$
trap 'rm -rf "tools/jvm-harness/out-livepieces.$$"' EXIT
FILES="LivePieces.java Watchers.java"
run() { # $1 = source dir
  rm -rf "$OUT/cls"; mkdir -p "$OUT/cls"
  javac -nowarn -encoding UTF-8 -d "$OUT/cls" "$1/LivePieces.java" "$1/Watchers.java" tools/jvm-harness/livepieces/LivePiecesTest.java 2>&1 | grep -v '^Note'
  java -cp "$OUT/cls" LivePiecesTest
}
mkdir -p "$OUT"
run $S; REAL=$?
bad=0
fault() { # name, file, sed expression
  rm -rf "$OUT/f"; mkdir -p "$OUT/f"
  for f in $FILES; do cp "$S/$f" "$OUT/f/"; done
  sed -i "$3" "$OUT/f/$2"
  if cmp -s "$S/$2" "$OUT/f/$2"; then echo "FAULT $1: sed changed nothing"; bad=1; return; fi
  if run "$OUT/f" 2>&1 | grep -q "^FAIL LivePiecesTest"; then echo "fault caught: $1"; else echo "FAULT $1: NOT caught"; bad=1; fi
}
fault "a hole stays in the list" LivePieces.java 's/if (!pieces.isEmpty() \&\& number != pieces.peekLast().number + 1) pieces.clear();//'
fault "old take after a new header" LivePieces.java '0,/pieces.clear();/s/pieces.clear();//'
fault "header address never changes" LivePieces.java 's/take++;//'
fault "kept for ever" LivePieces.java 's/while (pieces.size() > KEEP) pieces.removeFirst();//'
fault "listed from the oldest" LivePieces.java 's/newest.subList(start, newest.size())/newest.subList(0, Math.min(LISTED, newest.size()))/'
fault "the whole picture left off the list" LivePieces.java 's/{ start = back; break; }/break;/'
fault "pieces nothing can play" LivePieces.java 's/if (header == null || data == null) return;//'
fault "every piece called whole" LivePieces.java 's/        return false;/        return true;/'
fault "never asks" LivePieces.java 's/return i > 0;/return false;/'
fault "gone watchers stay" Watchers.java 's/nowMs - t > GONE_MS/false/'
exit $(( REAL != 0 || bad != 0 ))
