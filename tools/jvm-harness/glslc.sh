# Finds the NDK's shader compiler, for tests that compile our shaders. Use:  . tools/jvm-harness/glslc.sh  (from the repo's root)
#   $GLSLC      its path, or empty (none under ANDROID_HOME, ANDROID_SDK_ROOT or ANDROID_NDK_HOME): then the test prints NOT RUN
# Looks in the places the environment names first (Windows and Linux), then where Android Studio puts it on Windows.

find_glslc() {
  local sdk ndk f
  for ndk in "${ANDROID_NDK_HOME:-}" "${ANDROID_NDK_ROOT:-}"; do
    [ -n "$ndk" ] || continue
    for f in "${ndk//\\//}"/shader-tools/*/glslc "${ndk//\\//}"/shader-tools/*/glslc.exe; do [ -f "$f" ] && { echo "$f"; return; }; done
  done
  for sdk in "${ANDROID_HOME:-}" "${ANDROID_SDK_ROOT:-}" "$HOME/AppData/Local/Android/Sdk"; do
    [ -n "$sdk" ] || continue
    for f in "${sdk//\\//}"/ndk/*/shader-tools/*/glslc "${sdk//\\//}"/ndk/*/shader-tools/*/glslc.exe; do [ -f "$f" ] && { echo "$f"; return; }; done
  done
}
GLSLC=$(find_glslc)
