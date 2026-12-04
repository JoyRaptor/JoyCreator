# Old names in code and the Menu switch (UI-1, 12-04)

**What was wrong.** The text files were clean, but seven sentences written straight into the code still said "Faditor":
"Edit in Faditor", three clipboard labels, and three lines of the slide prompt people paste into an AI. And taking the
"draw over other apps" permission away while Joy Creator was open left the Menu switch showing ON.

**What changed.** The seven sentences are renamed (the slide code's own `Faditor.register` keeps its name, or old slides
would stop working). Coming back to the screen, the switch turns off and the floating controls stop.

**Failing first (today's code):** `bash tools/jvm-harness/run-app-names.sh` reported 8 problems. **After:** 0.

**Kept on purpose:** the credit line naming FadCam, and the old folder names the folder move talks about.

**Still needs the phone:** turn the Menu switch on, revoke "draw over other apps" in Android settings, return; it should
read off. **Owner calls still open:** the "Camera" label, chip colours.
