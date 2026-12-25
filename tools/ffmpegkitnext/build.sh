#!/usr/bin/env bash
# A TRIAL build of FFmpegKitNext, the official successor of the ffmpeg toolkit in app/libs (P105, option 1 of
# tasks/audits/FFMPEG_REPLACEMENT_PLAN.md). It answers one question: can we build it ourselves? What it makes goes
# nowhere near app/libs or Gradle. Linux only; meant for a GitHub runner (see workflow.txt beside this file).
#
#   bash tools/ffmpegkitnext/build.sh fetch  <work folder>                             sources only, checked by commit id
#   bash tools/ffmpegkitnext/build.sh build  <work folder> <arm64-v8a|x86-64> <out>    fetch, build, check
#
# Needs ANDROID_SDK_ROOT, ANDROID_NDK_ROOT, JAVA_HOME (21), the packages named in workflow.txt, and sudo.
# The native part is built with the network cut off: if anything outside sources.txt were wanted, the build stops.
set -euo pipefail
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
WHAT="${1:?fetch or build}"; WORK="${2:?a work folder}"
GRADLE_SHA=6f74b601422d6d6fc4e1f9a1ab6522f642c2fdcbc15ae33ebd30ba3d7198e854   # gradle-8.14.5-bin.zip, services.gradle.org
export GIT_TERMINAL_PROMPT=0

# What today's library has inside (section 2 of the plan). The build adds what these need by itself.
LIBS="x264 lame opus libtheora libvorbis libvpx libwebp freetype zimg soxr openssl libiconv android-media-codec android-zlib"

say() { echo; echo "=== $*"; }

fetch_one() {   # folder url commit tag
    local dir="$WORK/$1" url=$2 id=$3 tag=$4 try got
    mkdir -p "$dir"
    [ -d "$dir/.git" ] || git -C "$dir" init -q
    for try in 1 2 3 4; do
        git -C "$dir" fetch -q --depth 1 "$url" "$id" && break
        [ "$try" = 4 ] && { echo "could not fetch $1 from $url"; exit 1; }
        sleep $((try * 20))
    done
    git -C "$dir" -c advice.detachedHead=false checkout -q "$id"
    git -C "$dir" remote get-url origin > /dev/null 2>&1 || git -C "$dir" remote add origin "$url"
    # FFmpegKitNext asks FFmpeg's folder, and its own, for the tag they stand on
    [ "$tag" = - ] || git -C "$dir" tag -f "$tag" > /dev/null
    got=$(git -C "$dir" rev-parse HEAD)
    [ "$got" = "$id" ] || { echo "$1 is at $got, wanted $id"; exit 1; }
    git -C "$dir" fsck --no-dangling --no-reflogs > /dev/null 2>&1 || { echo "$1: its files do not add up to $id"; exit 1; }
    [ -z "$(git -C "$dir" status --porcelain --untracked-files=no)" ] || { echo "$1 is not clean after the fetch"; exit 1; }
    printf 'ok  %-32s %s\n' "$1" "$id"
}

fetch_all() {
    say "Sources, each by its commit id"
    local dir url id tag origin super
    while read -r dir url id tag origin; do
        case "$dir" in ''|'#'*) continue ;; esac
        if [ "$origin" = submodule ]; then
            # the commit named in the list must be the one its parent names
            case "$dir" in src/freetype/*) super=src/freetype ;; src/libjxl/*) super=src/libjxl ;; *) echo "whose submodule is $dir?"; exit 1 ;; esac
            [ "$(git -C "$WORK/$super" rev-parse "HEAD:${dir#"$super"/}")" = "$id" ] || { echo "$super wants another commit of $dir"; exit 1; }
        fi
        fetch_one "$dir" "$url" "$id" "$tag"
        if [ "$origin" = submodule ]; then
            # known to its parent, so that "git submodule update" finds nothing left to fetch
            git -C "$WORK/$super" submodule -q init "${dir#"$super"/}"
            git -C "$WORK/$super" submodule -q absorbgitdirs "${dir#"$super"/}"
            git -C "$WORK/$super" submodule -q update --no-fetch "${dir#"$super"/}"
        fi
    done < "$HERE/sources.txt"
}

# android.sh in a network of its own with nothing in it, as the same user, with only the settings it needs.
without_network() {
    sudo -n unshare --net setpriv --reuid "$(id -u)" --regid "$(id -g)" --init-groups \
        env -i HOME="$HOME" PATH="$PATH" LANG=C.UTF-8 TERM=dumb JAVA_HOME="$JAVA_HOME" \
        ANDROID_SDK_ROOT="$ANDROID_SDK_ROOT" ANDROID_HOME="$ANDROID_SDK_ROOT" ANDROID_NDK_ROOT="$ANDROID_NDK_ROOT" "$@"
}

build() {
    local arch=$1 out=$2 l opts=() try ok
    case "$arch" in arm64-v8a|x86-64) ;; *) echo "arm64-v8a or x86-64"; exit 1 ;; esac
    mkdir -p "$out"; out="$(cd "$out" && pwd)"
    for l in $LIBS; do opts+=("--enable-lib-$l"); done

    say "Is the network really cut off for the build?"
    if without_network git ls-remote https://github.com/arthenica/ffmpeg-kit-next HEAD > /dev/null 2>&1; then echo "No. Stopping."; exit 1; fi
    without_network true || { echo "cannot start anything without the network"; exit 1; }
    echo "Yes."

    say "Building the native part for $arch"
    cd "$WORK"
    if ! without_network ./android.sh --arch="$arch" --api-level=24 --enable-gpl "${opts[@]}" --no-archive; then
        echo "--- the end of build.log"; tail -120 build.log
        echo "--- the end of FFmpeg's config.log"; tail -40 src/ffmpeg/ffbuild/config.log 2>/dev/null || true
        exit 1
    fi

    say "Packing the library (Gradle; this part needs the network)"
    echo "distributionSha256Sum=$GRADLE_SHA" >> android/gradle/wrapper/gradle-wrapper.properties
    # The Android and Kotlin build tools come from Google's Maven and Maven Central. With verification-metadata.xml
    # beside this file each of them must have the checksum in it. Without it the build writes one, to look at and keep.
    local verify=()
    if [ -f "$HERE/verification-metadata.xml" ]; then cp "$HERE/verification-metadata.xml" android/gradle/; echo "checksums: checked against ours"
    else verify=(--write-verification-metadata sha256); echo "checksums: none kept yet; written to the result"; fi
    ok=0
    for try in 1 2 3; do
        if (cd android && GRADLE_USER_HOME="$WORK/.gradle-home" ./gradlew --no-daemon "${verify[@]}" ffmpeg-kit-next-android-lib:assembleRelease); then ok=1; break; fi
        [ "$try" = 3 ] || { echo "try $try failed; again in a minute"; sleep 60; }
    done
    [ "$ok" = 1 ] || exit 1

    local aar="$out/TRIAL-ffmpeg-kit-next-9.0.2-$arch.aar"
    cp android/ffmpeg-kit-next-android-lib/build/outputs/aar/ffmpeg-kit-next-release.aar "$aar"
    cp android/gradle/verification-metadata.xml "$out/"
    # The GPL's source duty: whoever gets the file also gets the exact list of what it was made from.
    { echo "TRIAL-ffmpeg-kit-next-9.0.2-$arch.aar was made from exactly these sources, by tools/ffmpegkitnext/build.sh"
      echo "of https://github.com/JoyRaptor/JoyCreator. Its licence is the GNU GPL, version 3 or later."; echo; cat "$HERE/sources.txt"; } > "$out/SOURCES.txt"

    say "What came out"
    {
        echo "FFmpegKitNext v9.0.2 for $arch, a trial"
        echo "NDK: $(sed -n 's/^Pkg.Revision *= *//p' "$ANDROID_NDK_ROOT/source.properties")"
        echo "FFmpeg was configured with: $(sed -n 's/^#define FFMPEG_CONFIGURATION "\(.*\)"$/\1/p' src/ffmpeg/config.h)"
        echo
        python3 -I "$HERE/check_aar.py" "$aar" "$arch"
    } | tee "$out/report.txt"
}

case "$WHAT" in
    fetch|build) mkdir -p "$WORK"; WORK="$(cd "$WORK" && pwd)" ;;
    *) echo "fetch or build"; exit 1 ;;
esac
case "$WHAT" in build) ARCH="${3:?arm64-v8a or x86-64}"; OUT="${4:?a folder for the result}"; mkdir -p "$OUT"; OUT="$(cd "$OUT" && pwd)" ;; esac
fetch_all
if [ "$WHAT" = build ]; then build "$ARCH" "$OUT"; fi
