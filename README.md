# Joy Creator

> Beta. **Get it:** [Google Play link: PLACEHOLDER until the listing exists] · **Website:** [PLACEHOLDER] ·
> **Contact:** [PLACEHOLDER, owner to give the public email].
> Features are at different stages of proof; [tasks/STATE.md](tasks/STATE.md) says honestly which are which.

**A whole creative studio on your phone.** Draw and animate, edit video and sound, build sprites and characters, and
make visualisers — one app, made by an artist, for people who make things one-handed on the couch as much as at a desk.

## The wings

| | |
|---|---|
| **JoyBrush** | Painting, illustration and animation: pressure and tilt brushes, real papers, layers, boards for frames and sprite sheets. |
| **Studio** | Video and audio editing: a layered timeline, captions from on-device transcription, transitions, keyframes, slides, fast export. |
| **SpriteLab** | Sprite sheets and animations, named cells, straight into Studio. |
| **MusicScape** | Music visualisers built from parts you can mix, used inside Studio videos. |
| **TitleScreen** | Film-poster title looks (chrome, gold, neon, fire...) that any title can wear. |
| **Capture** | Camera, screen and dual-camera recording that lands straight in your projects. |
| **Joybot** | An AI helper that can see your project and do the fiddly parts. Bring your own key; free models work. |

## Your work is yours

Everything you make lives in **one folder you choose** — plain files you can open, move and back up with any file
manager. Removing the app never takes your work with it. No account, no ads, no tracking: see [PRIVACY.md](PRIVACY.md).

## Building

You need Git, JDK 17 (with `JAVA_HOME` pointing at it) and the Android SDK with platform 36, build-tools 36.0.0 and the
NDK and CMake versions named in [build.yml](.github/workflows/build.yml) (`NDK_VERSION`, `CMAKE_VERSION`). Android
Studio can install the SDK parts, but is not required. Use a short folder path **without spaces**.

Two sources live **outside** this repository: **whisper.cpp** (speech to text) and a **patched Media3** (Studio's
export). Both must be at the exact commits the cloud build uses, and Media3 also needs this project's own patch. The
newest versions do not work: the build can stop with "Using multiple versions of the Android Gradle plugin".
[build.yml](.github/workflows/build.yml) is the one place the commits are written down; the commands below read them
from there.

Run these in a Bash shell (on Windows, Git Bash), starting in an empty folder:

```bash
git clone -c core.longpaths=true https://github.com/JoyRaptor/JoyCreator.git
cd JoyCreator

# Fetch the two outside sources next to this folder, at the commits build.yml names
pin() { sed -n "s/^ *$1: *//p" .github/workflows/build.yml | tr -d '\r' | head -n 1; }
fetch_at() {  # repo commit folder
  git init -q "$3" && git -C "$3" config core.autocrlf false && git -C "$3" config core.longpaths true &&
  git -C "$3" fetch -q --depth 1 "$1" "$2" && git -C "$3" checkout -q FETCH_HEAD
}
fetch_at "$(pin WHISPER_REPO)" "$(pin WHISPER_SHA)" ../whisper.cpp
fetch_at "$(pin MEDIA3_REPO)" "$(pin MEDIA3_SHA)" ../media3-patched
git -C ../media3-patched apply --whitespace=nowarn "$PWD/tools/cloud/media3-fadcam.patch"
```

Set `ANDROID_HOME` to your Android SDK folder. `sdk.dir` in this project's `local.properties` is not enough on its own:
Media3 is a separate build and does not read it ("SDK location not found").

```bash
export ANDROID_HOME=/path/to/Android/Sdk    # Windows, in Git Bash: 'C:/path/to/Android/Sdk'
```

Then create `local.properties` in the JoyCreator folder (Git ignores it):

```properties
media3.patched.path=../media3-patched
```

whisper.cpp is found by itself in the folder next to this one. To keep it elsewhere, add `whisper.cpp.path=` with a full
path; a relative one fails in the native build.

`gradle.properties` puts temporary files in `C:/Temp`, so on Windows make that folder first (`mkdir -p /c/Temp`). On
Linux or macOS, override `org.gradle.jvmargs` in `~/.gradle/gradle.properties`, as build.yml's step "Gradle settings for
this runner" does.

Build the debug app with `./gradlew assembleDefaultDebug` (on Windows, `./gradlew.bat assembleDefaultDebug`). The APKs land
in `app/build/outputs/apk/default/debug/`. If Media3 is missing, Gradle only warns and uses the stock version, and some
export behaviour differs. When the commits in build.yml change, fetch both sources again and reapply the patch.

The app module depends on `studiokit` and on the JoyBrush modules under `joybrush/` and `joybrush-android/`. Release
signing reads `KEYSTORE_*` entries from `local.properties`.

Contributors and agents: start with [START_HERE.md](START_HERE.md). The FadCam documentation this project
inherited is kept in [tasks/archive/fadcam-docs/](tasks/archive/fadcam-docs/README.md).

## Credits and licence

Joy Creator grew out of **[FadCam](https://github.com/anonfaded/FadCam)** by anonfaded, and keeps its recorder at
its core. Thank you. Like FadCam, Joy Creator is free software under the **GNU General Public License v3** — see
[LICENSE](LICENSE), **except the folder [`portal/`](portal/)**: Joy Portal has a stricter licence of its own,
[portal/LICENSE](portal/LICENSE). "Joy Creator" and "JoyBrush" are the owner's marks and are not covered by the code licence: see [TRADEMARK.md](TRADEMARK.md).
