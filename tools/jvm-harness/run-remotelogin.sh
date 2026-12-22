#!/usr/bin/env bash
# RemoteLoginTest: sign-in (code/password, one lock-out) and trusted-Wi-Fi decisions. Pure Java.
# Fail-first: each planted fault below is applied to a COPY of the source and the test must FAIL on it.
set -u
cd "$(dirname "$0")/../.." || exit 1
S=tools/jvm-harness/out-remotelogin.$$/src   # the rules and the server they guard, side by side
rm -rf "tools/jvm-harness/out-remotelogin.$$"; mkdir -p "$S"
cp app/src/main/java/com/fadcam/streaming/*.java app/src/main/java/cc/joycreator/remote/RemoteHttpServer.java "$S/"
OUT=tools/jvm-harness/out-remotelogin.$$   # its own folder: two runs at once must not mix
trap 'rm -rf "tools/jvm-harness/out-remotelogin.$$"' EXIT
run() { # $1 = source dir
  rm -rf "$OUT/cls"; mkdir -p "$OUT/cls"
  javac -nowarn -encoding UTF-8 -d "$OUT/cls" "$1/LoginThrottle.java" "$1/RemoteTrust.java" "$1/RemotePassword.java" "$1/RemoteLogin.java" "$1/RemoteLens.java" "$1/RemoteRoutes.java" "$1/RemoteGate.java" "$1/RecordAsk.java" tools/jvm-harness/remotelogin/RemoteLoginTest.java 2>&1 | grep -v '^Note'
  java -Dserver="$1/RemoteHttpServer.java" -cp "$OUT/cls" RemoteLoginTest
}
mkdir -p "$OUT"
run $S; REAL=$?
bad=0
fault() { # name, file, sed expression
  rm -rf "$OUT/f"; mkdir -p "$OUT/f"
  cp $S/LoginThrottle.java $S/RemoteTrust.java $S/RemotePassword.java $S/RemoteLogin.java $S/RemoteLens.java $S/RemoteRoutes.java $S/RemoteGate.java $S/RecordAsk.java $S/RemoteHttpServer.java "$OUT/f/"
  sed -i "$3" "$OUT/f/$2"
  if cmp -s "$S/$2" "$OUT/f/$2"; then echo "FAULT $1: sed changed nothing"; bad=1; return; fi
  # Caught means the test ran and failed: a copy that does not compile proves nothing.
  if run "$OUT/f" 2>&1 | grep -q "^FAIL RemoteLoginTest"; then echo "fault caught: $1"; else echo "FAULT $1: NOT caught"; bad=1; fi
}
fault "opt-in ignored" RemoteTrust.java 's/if (!optIn) return false;//'
fault "network name not compared" RemoteTrust.java 's/if (!trustedSsid.equals(currentSsid)) return false;//'
fault "unknown name accepted" RemoteTrust.java 's/ \&\& !"<unknown ssid>".equalsIgnoreCase(s)//'
fault "gateway ignored" RemoteTrust.java 's/if (!trustedGateway.equals(currentGateway)) return false;//'
fault "internet source accepted" RemoteTrust.java 's/if (!privateRange(a) || !privateRange(b)) return false;//'
fault "other subnet accepted" RemoteTrust.java 's/a\[2\] == b\[2\]/true/'
fault "password unsalted" RemotePassword.java 's/random.nextBytes(salt);/java.util.Arrays.fill(salt, (byte) 1);/'
fault "password never checked" RemotePassword.java 's/return got != null \&\& MessageDigest.isEqual(got, want);/return got != null;/'
fault "password skips lock-out" RemoteLogin.java 's/if (throttle.waitMs(address, nowMs) > 0) return Result.WAIT;/if (!viaPassword \&\& throttle.waitMs(address, nowMs) > 0) return Result.WAIT;/'
fault "password misses not counted" RemoteLogin.java 's/throttle.failed(address, nowMs);/if (!viaPassword) throttle.failed(address, nowMs);/'
fault "every lens active" RemoteLens.java 's/activeId != null \&\& activeId.equals(l.id)/true/'
fault "no lens active" RemoteLens.java 's/activeId != null \&\& activeId.equals(l.id)/false/'
fault "phone-only route reachable" RemoteRoutes.java 's/uri.equals("\/trust") || uri.startsWith("\/trust\/")/false/'
fault "server check removed" RemoteHttpServer.java 's/if (verdict != RemoteGate.Verdict.OK) {/if (false) {/'
fault "session key back in the answer" RemoteHttpServer.java 's/say(Response.Status.OK, "in")/say(Response.Status.OK, in.getToken())/'
fault "open Wi-Fi trusted" RemoteTrust.java 's/ \&\& lock == Lock.SECURED//'
fault "app on the phone trusted" RemoteTrust.java 's/ || phoneIp.trim().equals(requestIp.trim())//'
fault "trust kept on another gateway" RemoteTrust.java 's/if (currentGateway != null \&\& !currentGateway.equals(trustedGateway)) return true;//'
fault "trust kept on another name" RemoteTrust.java 's/if (!currentSsid.equals(trustedSsid)) return true;//'
fault "any host name (DNS trick)" RemoteGate.java 's/if (!isNumberAddress(host)) return Verdict.WRONG_HOST;//'
fault "other sites may post" RemoteGate.java 's/return Verdict.OTHER_SITE;/{}/'
fault "second Start stops the take" RecordAsk.java 's/if ("start".equals(want)) {/if (false) {/'
fault "no size limit" RemoteGate.java 's/if (!smallBody(contentLength)) return Verdict.TOO_BIG;//'
fault "trust may set a password" RemoteGate.java 's/if (RemoteRoutes.needsSignIn(uri)) return signedIn ? Verdict.OK : Verdict.LOCKED;//'
fault "gate always open" RemoteGate.java 's/return signedIn || trusted ? Verdict.OK : Verdict.LOCKED;/return Verdict.OK;/'
fault "page folder escape" RemoteRoutes.java 's/!uri.contains("..")/true/'
fault "strangers do not share a count" LoginThrottle.java 's/if (!known.contains(k)) strangers.miss(SHARED_TRIES, nowMs);//'
fault "browser trust route added back" RemoteHttpServer.java 's/case "\/config\/zoom":/case "\/trust\/set": case "\/config\/zoom":/'
exit $(( REAL != 0 || bad != 0 ))
