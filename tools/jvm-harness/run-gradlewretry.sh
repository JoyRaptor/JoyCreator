#!/usr/bin/env bash
# tools/cloud/gradlew-retry.sh with a made-up ./gradlew: which failures are run again, how, and which never are.
# No Gradle, no waiting, no internet.
# Usage:  bash tools/jvm-harness/run-gradlewretry.sh [another copy of gradlew-retry.sh]
set -u
cd "$(dirname "$0")/../.." || exit 1
RETRY="${1:-$PWD/tools/cloud/gradlew-retry.sh}"
D=$(mktemp -d); trap 'rm -rf "$D"' EXIT
cd "$D" || exit 1
export RUNNER_TEMP="$D"
sleep() { echo "$1" >> waits; }; export -f sleep
pass=0; fail=0
check() { if [ "$2" = "$3" ]; then pass=$((pass+1)); else fail=$((fail+1)); echo "FAIL  $1: wanted [$2], got [$3]"; fi; }

# the made-up build: its first run prints the text in "first" and fails; the next ones print "then" and end with "code"
cat > gradlew <<'EOF'
#!/usr/bin/env bash
echo "$*" >> calls
if [ "$(wc -l < calls)" -eq 1 ]; then cat first; exit 1; fi
cat then; exit "$(cat code)"
EOF
chmod +x gradlew
try() {   # first-text then-text code
  rm -f calls waits; printf '%s\n' "$1" > first; printf '%s\n' "$2" > then; echo "$3" > code
  bash "$RETRY" :x:test --continue > out 2>&1; got=$?
  runs=$(wc -l < calls | tr -d ' ')
}
# as it stood in cloud run 51781541956 (12-25)
PLAN='FAILURE: Build failed with an exception.

* What went wrong:
Error while reading task graph
> Exception while loading configuration for :joybrush:androidkit: Could not load the value of field `__buildFusService__` of task `:joybrush:androidkit:compileKotlin` of type `org.jetbrains.kotlin.gradle.tasks.KotlinCompile`.
> Exception while loading configuration for :joybrush:core: Could not load the value of field `__buildFusService__` of task `:joybrush:core:compileKotlinJvm` of type `org.jetbrains.kotlin.gradle.tasks.KotlinCompile`.

* Try:
> Run with --stacktrace option to get the stack trace.'

try "$PLAN" "BUILD SUCCESSFUL" 0
check "a saved plan that cannot be read: run again" 2 "$runs"
check "... without the saved plan" ":x:test --continue --no-configuration-cache" "$(tail -1 calls)"
check "... and it passes" 0 "$got"

try "$PLAN" "e: Foo.kt:3 Unresolved reference 'bar'" 1
check "a real compile error behind it is not run a third time" 2 "$runs"
check "... it fails" 1 "$got"
check "... and is shown" 1 "$(grep -c 'Unresolved reference' out)"

try "$PLAN" "$PLAN" 1
check "the same trouble again is the end of it" 2 "$runs"

try "e: Foo.kt:3 Unresolved reference 'bar'" "BUILD SUCCESSFUL" 0
check "a compile error is never run again" 1 "$runs"
check "... it fails" 1 "$got"

# a whole compile failure as Gradle prints it, in the module the lost plan names too
try "> Task :joybrush:androidkit:compileKotlin FAILED
e: file:///w/joybrush/androidkit/src/main/kotlin/A.kt:3:5 Unresolved reference 'bar'.

FAILURE: Build failed with an exception.

* What went wrong:
Execution failed for task ':joybrush:androidkit:compileKotlin'.
> A failure occurred while executing org.jetbrains.kotlin.compilerRunner.GradleCompilerRunnerWithWorkers\$GradleKotlinCompilerWorkAction
   > Compilation error. See log for more details" "BUILD SUCCESSFUL" 0
check "a compile error in the same module is never run again" 1 "$runs"
check "... it fails" 1 "$got"

try "> There were failing tests." "BUILD SUCCESSFUL" 0
check "a failing test is never run again" 1 "$runs"

try "Could not GET 'https://repo1.maven.org/x.jar'. Received status code 429 from server: Too Many Requests" "BUILD SUCCESSFUL" 0
check "a 429 is run again" 2 "$runs"
check "... after a minute" 60 "$(cat waits)"
check "... with the same words" ":x:test --continue" "$(tail -1 calls)"

try "Could not find org.jetbrains.kotlin:kotlin-gradle-plugin-model:2.2.0." "BUILD SUCCESSFUL" 0
check "a library not found is asked for afresh" ":x:test --continue --refresh-dependencies" "$(tail -1 calls)"

echo "$pass passed, $fail failed"
[ "$fail" = 0 ]
