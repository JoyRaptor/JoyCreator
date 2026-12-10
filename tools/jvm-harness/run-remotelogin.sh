#!/usr/bin/env bash
# RemoteLoginTest: sign-in (code/password, one lock-out) and trusted-Wi-Fi decisions. Pure Java.
# Fail-first: each planted fault below is applied to a COPY of the source and the test must FAIL on it.
set -u
cd "$(dirname "$0")/../.." || exit 1
S=app/src/main/java/com/fadcam/streaming
OUT=tools/jvm-harness/out-remotelogin
run() { # $1 = source dir
  rm -rf "$OUT/cls"; mkdir -p "$OUT/cls"
  javac -nowarn -encoding UTF-8 -d "$OUT/cls" "$1/LoginThrottle.java" "$1/RemoteTrust.java" "$1/RemotePassword.java" "$1/RemoteLogin.java" "$1/RemoteLens.java" tools/jvm-harness/remotelogin/RemoteLoginTest.java 2>&1 | grep -v '^Note'
  java -cp "$OUT/cls" RemoteLoginTest
}
rm -rf "$OUT"; mkdir -p "$OUT"
run $S; REAL=$?
bad=0
fault() { # name, file, sed expression
  rm -rf "$OUT/f"; mkdir -p "$OUT/f"
  cp $S/LoginThrottle.java $S/RemoteTrust.java $S/RemotePassword.java $S/RemoteLogin.java $S/RemoteLens.java "$OUT/f/"
  sed -i "$3" "$OUT/f/$2"
  if cmp -s "$S/$2" "$OUT/f/$2"; then echo "FAULT $1: sed changed nothing"; bad=1; return; fi
  if run "$OUT/f" >/dev/null 2>&1; then echo "FAULT $1: NOT caught"; bad=1; else echo "fault caught: $1"; fi
}
fault "opt-in ignored" RemoteTrust.java 's/if (!optIn) return false;//'
fault "network name not compared" RemoteTrust.java 's/if (!trustedSsid.equals(currentSsid)) return false;//'
fault "unknown name accepted" RemoteTrust.java 's/ \&\& !"<unknown ssid>".equalsIgnoreCase(s)//'
fault "gateway ignored" RemoteTrust.java 's/if (currentGateway == null || !trustedGateway.equals(currentGateway)) return false;//'
fault "internet source accepted" RemoteTrust.java 's/if (!privateRange(a) || !privateRange(b)) return false;//'
fault "other subnet accepted" RemoteTrust.java 's/a\[2\] == b\[2\]/true/'
fault "password unsalted" RemotePassword.java 's/random.nextBytes(salt);/java.util.Arrays.fill(salt, (byte) 1);/'
fault "password never checked" RemotePassword.java 's/return got != null \&\& MessageDigest.isEqual(got, want);/return got != null;/'
fault "password skips lock-out" RemoteLogin.java 's/if (throttle.waitMs(address, nowMs) > 0) return Result.WAIT;/if (!viaPassword \&\& throttle.waitMs(address, nowMs) > 0) return Result.WAIT;/'
fault "password misses not counted" RemoteLogin.java 's/throttle.failed(address, nowMs);/if (!viaPassword) throttle.failed(address, nowMs);/'
fault "ultra-wide mistaken for main" RemoteLens.java 's/eq < 21f/eq < 1f/'
fault "two lenses both active" RemoteLens.java 's/!markedActive \&\& //'
exit $(( REAL != 0 || bad != 0 ))
