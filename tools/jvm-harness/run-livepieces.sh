#!/usr/bin/env bash
# LivePiecesTest: the live picture Remote hands to a browser, and who is watching. Pure Java.
# Fail-first: each planted fault below is applied to a COPY of the source and the test must FAIL on it.
set -u
cd "$(dirname "$0")/../.." || exit 1
S=app/src/main/java/cc/joycreator/remote
OUT=tools/jvm-harness/out-livepieces.$$
trap 'rm -rf "tools/jvm-harness/out-livepieces.$$"' EXIT
FILES="LivePieces.java Watchers.java LiveCutter.java"
run() { # $1 = source dir
  rm -rf "$OUT/cls"; mkdir -p "$OUT/cls"
  javac -nowarn -encoding UTF-8 -d "$OUT/cls" "$1/LivePieces.java" "$1/Watchers.java" "$1/LiveCutter.java" tools/jvm-harness/livepieces/*.java 2>&1 | grep -v '^Note'
  java -cp "$OUT/cls" LivePiecesTest; local r=$?
  java -cp "$OUT/cls" LiveCutterTest && return $r
}
mkdir -p "$OUT"
run $S; REAL=$?
bad=0
fault() { # name, file, sed expression
  rm -rf "$OUT/f"; mkdir -p "$OUT/f"
  for f in $FILES; do cp "$S/$f" "$OUT/f/"; done
  sed -i "$3" "$OUT/f/$2"
  if cmp -s "$S/$2" "$OUT/f/$2"; then echo "FAULT $1: sed changed nothing"; bad=1; return; fi
  if run "$OUT/f" 2>&1 | grep -q "^FAIL Live"; then echo "fault caught: $1"; else echo "FAULT $1: NOT caught"; bad=1; fi
}
fault "a hole stays in the list" LivePieces.java 's/if (!pieces.isEmpty() \&\& number != pieces.peekLast().number + 1) pieces.clear();//'
fault "old take after a new header" LivePieces.java '0,/pieces.clear();/s/pieces.clear();//'
fault "header address never changes" LivePieces.java 's/take++;//'
fault "kept for ever" LivePieces.java 's/while (held > KEEP_MS .*//'
fault "listed from the oldest" LivePieces.java 's/newest.subList(start, newest.size())/newest.subList(0, Math.min(8, newest.size()))/'
fault "the whole picture left off the list" LivePieces.java 's/{ start = back; break; }/break;/'
fault "pieces nothing can play" LivePieces.java 's/if (header == null || data == null) return;//'
fault "every piece called whole" LivePieces.java 's/        return false;/        return true;/'
fault "never asks" LivePieces.java 's/return seen > 0;/return false;/'
fault "long pieces" LiveCutter.java 's/PIECE_US = 500_000/PIECE_US = 2_000_000/'
fault "a slow first piece" LiveCutter.java 's/FIRST_US = 250_000/FIRST_US = 500_000/'
fault "a late microphone not waited for" LiveCutter.java 's/ || allThere()/ || true/'
fault "a dead microphone waited for" LiveCutter.java 's/since >= WAIT_FOR_ALL_US || //'
fault "whole pictures in the middle" LiveCutter.java 's/t.picture ? whole || /t.picture ? /'
fault "marks left in" LiveCutter.java 's/if (t.picture) s.data = withLengths(s.data);//'
fault "last sample guessed" LiveCutter.java 's/followed ? waiting.size() : waiting.size() - 1/waiting.size()/'
fault "sound laid out by the clock" LiveCutter.java 's/GAP_US = 100_000/GAP_US = 0/'
fault "a real gap closed up" LiveCutter.java 's/GAP_US = 100_000/GAP_US = 9_000_000/'
fault "tracks begin at the clock" LiveCutter.java 's/ - zero)/)/'
fault "sound begins at a nought of its own" LiveCutter.java 's/long end = -1;/long end;/'
fault "sound from before the first picture kept" LiveCutter.java 's/t.waiting.removeIf(s -> s.us < zero)/t.waiting.size()/'
fault "gone watchers stay" Watchers.java 's/nowMs - t > GONE_MS/false/'
exit $(( REAL != 0 || bad != 0 ))
