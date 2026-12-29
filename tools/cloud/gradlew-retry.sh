#!/usr/bin/env bash
# ./gradlew with a retry for a failed DOWNLOAD (Maven Central answers HTTP 429 "Too Many Requests" when many of
# our runs start together; Google's Maven and the plugin portal sometimes drop a connection too).
#   tools/cloud/gradlew-retry.sh <the usual gradlew arguments>
# Only a failure whose log shows a network problem is retried (up to 4 more tries, waiting 30 s, 60 s, 90 s, 120 s;
# every try keeps what the last one already downloaded). A compile error or a failing test is never retried.
# A library file "not found" is asked for again once, past Gradle's memory: a restored cache can remember a "not found"
# from a bad moment, and then every build fails in seconds (12-23, kotlin-gradle-plugin-model).
# Gradle's saved plan of the build (its configuration cache) sometimes cannot be read back: "Error while reading task
# graph ... Could not load the value of field `__buildFusService__`" (Kotlin's usage counter). It comes when a Joy
# Brush-only build (-p joybrush) was the first one in the same job (run-tests.sh, jb-android). No task has run then, so
# the same build is asked for once more without the saved plan. Whatever is really wrong with the code comes out of that
# second build, unchanged.
# Tested by tools/jvm-harness/run-gradlewretry.sh.
# Output goes through unchanged, so a caller's `> log 2>&1` still captures everything.

NET='status code (429|5[0-9][0-9]) from server|Too Many Requests|Connection (reset|refused|timed out)|Read timed out|Remote host terminated|Premature end of Content-Length|Received fatal alert|Unexpected end of file from server|Could not install Gradle distribution'

LOG="${RUNNER_TEMP:-${TMPDIR:-/tmp}}/gradlew-retry-$$.log"
MISSING='Could not find [^ ]+\.(jar|pom|module|aar) |Could not find [^ :]+:[^ :]+:[^ :]+\.$'
PLAN='Could not load the value of field .?__buildFusService__'
tries=0
refresh=()
noplan=()
while :; do
    ./gradlew "$@" "${refresh[@]}" "${noplan[@]}" 2>&1 | tee "$LOG"
    code=${PIPESTATUS[0]}
    [ "$code" = 0 ] && { rm -f "$LOG"; exit 0; }
    if [ "${#noplan[@]}" = 0 ] && grep -q -E "$PLAN" "$LOG"; then
        echo "gradlew-retry: Gradle could not read its saved plan of the build; running it again without one."
        noplan=(--no-configuration-cache)
        continue
    fi
    if [ "${#refresh[@]}" = 0 ] && grep -q -E "$MISSING" "$LOG"; then
        echo "gradlew-retry: a library file was not found; asking again with --refresh-dependencies."
        grep -m3 -E "$MISSING" "$LOG" | cut -c1-200
        refresh=(--refresh-dependencies)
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
