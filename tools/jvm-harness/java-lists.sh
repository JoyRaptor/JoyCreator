# On Windows, for the run-*.sh files that give java or javac a list of folders and jars ("$OUT;$GSON").
# Git's bash rewrites arguments that look like Linux paths before a Windows program gets them. Git 2.56 does it to a list
# that starts with a relative name too: "tools/out;C:/x/gson.jar" reached java as "tools\out;C;C:\DevTools\Git\x\gson.jar",
# so no class was found. These two functions stand in front of java and javac and ask for such a list to be left as it
# is; every other argument is treated as before. Older Git takes it the same way.
#
# No runner names this file. Bash reads the file in BASH_ENV before each script it runs, and run-studio-all.sh sets it.
# For a runner started alone on Windows, from the repository's root:
#   BASH_ENV=tools/jvm-harness/java-lists.sh bash tools/jvm-harness/run-<name>.sh
# On Linux nothing sets it, and it would do nothing (tools/cloud/linux-shims turns ';' into ':' there).
case "$OSTYPE" in msys*|cygwin*)
  java()  { _java_lists java "$@"; }
  javac() { _java_lists javac "$@"; }
  _java_lists() {
    local tool=$1 a e out prev="" keep="${MSYS2_ARG_CONV_EXCL:-}"
    local -a args=() parts=()
    shift
    for a in "$@"; do
      case "$prev" in -cp|-classpath|--class-path|-sourcepath|--source-path|-processorpath|--processor-path|--module-path)
        case "$a" in *";"*)
          IFS=';' read -r -a parts <<< "$a"
          out=""
          for e in "${parts[@]}"; do
            [ -n "$e" ] || continue
            case "$e" in /*) e=$(cygpath -m "$e") ;; esac   # the list is left alone, so /c/x must be C:/x already
            out="$out${out:+;}$e"
          done
          a=$out
          # an argument that starts with one of these is left alone; the list's first name is enough
          [ -n "$out" ] && keep="$keep${keep:+;}${out%%;*}" ;;
        esac ;;
      esac
      args+=("$a"); prev=$a
    done
    MSYS2_ARG_CONV_EXCL="$keep" command "$tool" "${args[@]}"
  } ;;
esac
