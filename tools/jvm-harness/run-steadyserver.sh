#!/usr/bin/env bash
# SteadyServerTest: rude visitors against the app's small web server. Each planted fault must make it fail.
set -u
cd "$(dirname "$0")/../.." || exit 1
S=app/src/main/java/cc/joycreator/net
OUT=tools/jvm-harness/out-steadyserver.$$
trap 'rm -rf "tools/jvm-harness/out-steadyserver.$$"' EXIT
JAR=$(find "${GRADLE_USER_HOME:-$HOME/.gradle}/caches/modules-2" -name 'nanohttpd-2.3.1.jar' 2>/dev/null | head -1)
if [ -z "$JAR" ]; then echo "FAIL SteadyServerTest: nanohttpd-2.3.1.jar is not in the Gradle cache"; exit 1; fi
mkdir -p "$OUT" && cp "$JAR" "$OUT/n.jar"
SEP=$(java -XshowSettings:properties -version 2>&1 | sed -n 's/^ *path.separator = //p' | tr -d '\r')
run() { # $1 = source dir
  rm -rf "$OUT/cls"; mkdir -p "$OUT/cls"
  javac -nowarn -encoding UTF-8 -cp "$OUT/n.jar" -d "$OUT/cls" "$1/SteadyServer.java" tools/jvm-harness/steadyserver/SteadyServerTest.java 2>&1 | grep -v '^Note'
  java -cp "$OUT/cls$SEP$OUT/n.jar" SteadyServerTest 2>/dev/null
}
run $S; REAL=$?
bad=0
# The library says the length itself; a server that adds its own says it twice.
if grep -rln 'extends SteadyServer' app/src/main/java | xargs grep -n 'addHeader("Content-Length"'; then echo "FAIL a server says Content-Length by hand"; bad=1; fi
fault() { # name, sed expression
  rm -rf "$OUT/f"; mkdir -p "$OUT/f"; cp $S/SteadyServer.java "$OUT/f/"
  sed -i "$2" "$OUT/f/SteadyServer.java"
  if cmp -s "$S/SteadyServer.java" "$OUT/f/SteadyServer.java"; then echo "FAULT $1: sed changed nothing"; bad=1; return; fi
  if run "$OUT/f" 2>&1 | grep -q "^FAIL SteadyServerTest"; then echo "fault caught: $1"; else echo "FAULT $1: NOT caught"; bad=1; fi
}
fault "half a request answered for ever" 's/if (got == -1) socket.close();//'
fault "no limit" 's/if (held.size() >= atOnce) {/if (false) {/'
fault "the newcomer is turned away when full" 's/out = toLetGo(who);/{ c.close(); return; }/; s/held.remove(out);//'
fault "the oldest goes, whoever it is" 's/if (n > most) {/if (best == null) {/'
fault "short answers zipped behind the server's back" 's/return false;   \/\/ never zipped/return super.useGzipWhenAccepted(r);/'
exit $(( REAL != 0 || bad != 0 ))
