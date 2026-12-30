# For the run-*.sh files of tests that need no phone: compiles each test with the app's own files it names, runs them all, and
# says at the end how many passed. Read in with  . tools/jvm-harness/pure-java.sh  from the repository's root.
#   pure_java <folder name> <folder of stand-in classes read before the usual ones, or -> <test file>...
# A test that fails does not stop the ones after it; the answer is 1 if any failed.
pure_java() {
  local out="tools/jvm-harness/out-$1" first="$2" gson sdk android f name red=0 ran=0
  shift 2
  [ "$first" = - ] && first="" || first="$first;"
  gson=$(find "$HOME/.gradle/caches/modules-2" -name 'gson-2*.jar' 2>/dev/null | head -1 | sed 's|^/c/|C:/|')
  [ -n "$gson" ] || { echo "FAIL: no gson jar in the gradle cache"; return 1; }
  sdk="${ANDROID_HOME:-$HOME/AppData/Local/Android/Sdk}"
  android=$(ls -d "$sdk"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -1 | sed 's|^/c/|C:/|')
  [ -n "$android" ] || { echo "FAIL: no android.jar under $sdk/platforms"; return 1; }
  case "$out" in tools/jvm-harness/out-?*) rm -rf "$out" ;; *) echo "FAIL: a strange folder: $out"; return 1 ;; esac
  mkdir -p "$out"
  # Lists in a file, not on the command line: see run-caption.sh.
  { echo "-nowarn"; echo "-encoding UTF-8"; echo "-d $out"
    printf -- '-cp "%s;%s"\n' "$gson" "$android"
    printf -- '-sourcepath "%stools/jvm-harness/stubs;app/src/main/java;studiokit/src/main/java"\n' "$first"; } > "$out/compile.args"
  printf -- '-cp "%s;%s"\n' "$out" "$gson" > "$out/run.args"
  javac @"$out/compile.args" "$@" || { echo "FAIL: it does not compile"; return 1; }
  for f in "$@"; do
    name=$(basename "$f" .java)
    [ -f "$out/$name.class" ] || { echo "FAIL $name: no class file, the compile did not run"; red=$((red+1)); continue; }
    echo "== $name"
    java -Dfile.encoding=UTF-8 @"$out/run.args" "$name" || { echo "FAIL $name"; red=$((red+1)); }
    ran=$((ran+1))
  done
  echo "$((ran-red)) of $# test programs passed, $red failed"
  [ "$red" = 0 ] && [ "$ran" = "$#" ]
}
