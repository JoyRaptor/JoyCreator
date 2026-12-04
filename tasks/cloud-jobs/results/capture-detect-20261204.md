# Record on motion or on sound (SHELL-51, 12-04)

**What was missing.** Motion detection existed only as a switch buried in Smart Detection, and there was no way to start a
recording from a noise. The camera screen offered no choice.

**What changed.**
- Under the quick tiles on the camera screen: **Always / On motion / On sound**. The chosen one is solid cyan; each has a
  hover label (`CaptureTriggerRow`).
- On sound: the recording starts paused, the microphone keeps listening, a sound lasting a moment starts it, and a quiet
  stretch pauses it again (`SoundTrigger`, using the same start and stop rules as motion).
- It uses Smart Detection's sensitivity and "keep recording after" settings.
- No microphone (or sound recording off): it records the whole time and says why.
- A change made while recording applies to the next recording.

**Failing first (today's code):** `bash tools/jvm-harness/run-capture-trigger.sh` could not compile
(`file not found: ...\CaptureTrigger.java`). **After:** `CaptureTriggerTest: 20 passed, 0 failed`,
`capture trigger wiring: ok`. (The test's two sensitivity checks start their clock at 100 ms, not 0: the state rules
treat time 0 as "not started", which a real phone clock never shows.)

**Still needs the phone (Note 9, microphone):** choose On sound, press record, stay quiet, clap or speak, go quiet; one
file with only the loud stretches. Then On motion the same way.

**Not done here:** the "evidence board" decoration on the Smart Detection screen needs a design page for the owner; the
colour pass is already in.
