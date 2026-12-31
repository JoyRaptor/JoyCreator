# Parked work

- **CAP-soundhole, parked 12-31** (branch `surface/cap-soundhole`). DONE: a forced stall in TakeTimesTest, red first, now 46 and 14 green; sound lost to a busy phone is told once a take, by both recorders (SoundFeed, TakeSound, GLRecordingPipeline, ScreenRecordingPipeline, the sentence `sound_has_gaps`); UI gate clear at `ab1fa0ac7f`. The Samsung said yes to the old recorder's telling line (filming unchanged) and to the sentence.
  HALF DONE, its conditions: the hover contract check is the same before and after (118 lines, 109 by tests, 9 by hand); the app was never compiled to the end or run: the full run was stopped, and neither recorder's walks were run.
  NEXT: merge the newest joy-creator, full run, then the walks with `OursForUiTakesTest#ours` and `#old` (the old recorder's are the condition), READY. The cure itself, a queue so that nothing is lost, is CAP-soundkeep and not started.
