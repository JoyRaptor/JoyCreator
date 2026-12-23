#!/usr/bin/env bash
# ./gradlew with a retry for a failed DOWNLOAD (Maven Central answers HTTP 429 "Too Many Requests" when many of
# our runs start together; Google's Maven and the plugin portal sometimes drop a connection too).
#   tools/cloud/gradlew-retry.sh <the usual gradlew arguments>
# Only a failure whose log shows a network problem is retried (up to 4 more tries, waiting 30 s, 60 s, 90 s, 120 s;
# every try keeps what the last one already downloaded). A compile error or a failing test is never retried.
# 12-23: Gradle also remembers "that file does not exist". When the plugin portal said so for a moment, the cache our runs
# share kept it, and every run after it failed within seconds. "Could not find x.jar" is therefore asked afresh, once.
# Output goes through unchanged, so a caller's `> log 2>&1` still captures everything.

NET='status code (429|5[0-9][0-9]) from server|Too Many Requests|Connection (reset|refused|timed out)|Read timed out|Remote host terminated|Premature end of Content-Length|Received fatal alert|Unexpected end of file from server|Could not install Gradle distribution'

LOG="${RUNNER_TEMP:-${TMPDIR:-/tmp}}/gradlew-retry-$$.log"
tries=0
fresh=()
while :; do
    ./gradlew "$@" ${fresh[@]+"${fresh[@]}"} 2>&1 | tee "$LOG"
    code=${PIPESTATUS[0]}
    [ "$code" = 0 ] && { rm -f "$LOG"; exit 0; }
    if [ ${#fresh[@]} = 0 ] && grep -q -E 'Could not find [^ ]+\.(jar|aar|pom)' "$LOG"; then
        echo "gradlew-retry: Gradle says a library's file does not exist; asking the servers afresh, once."
        fresh=(--refresh-dependencies)
        continue
    fi
    # A 429 (Central rate-limiting our runners) waits twice as long and gets 6 more tries instead of 4.
    max=4; mult=30
    grep -q -E 'status code 429|Too Many Requests' "$LOG" && { max=6; mult=60; }
    if [ "$tries" -ge "$max" ] || ! grep -q -E "$NET" "$LOG"; then
        rm -f "$LOG"; exit "$code"
    fi
    tries=$((tries + 1))
    wait=$((mult * tries))
    echo "gradlew-retry: a download failed (try $tries of $max more); waiting $wait s, then running it again."
    grep -m3 -E "$NET" "$LOG" | cut -c1-200
    sleep "$wait"
done
