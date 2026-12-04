# SHELL-31: a nearly full phone stops a recording safely (12-04)

**What was wrong.** The camera and screen recorders already refused to start, watched the space and stopped in time (the
audit missed it). **Front-and-back camera recording had none of it:** on a full phone it started anyway and carried on
recording into nothing.

**What changed.** `DualCameraRecordingService` now refuses to start without about a minute of room (and removes the empty
file), watches the free space every 3 s, and stops and keeps the file if the phone fills or a write fails.
New check `tools/check_recorders_watch_room.py`, run by `run-recording-room.sh`, which is now part of the Studio suites.

**Failing first (today's code):**

```
FAIL com/fadcam/dualcam/service/DualCameraRecordingService.java never refuses to start without room
FAIL com/fadcam/dualcam/service/DualCameraRecordingService.java never watches free space
FAIL com/fadcam/dualcam/service/DualCameraRecordingService.java never stops when a write fails
recorders watch for room: 3 recorder file(s), 3 problem(s)
```

**After:** `RecordingRoomTest: 21 passed, 0 failed`; `3 recorder file(s), 0 problem(s)`.

**Still needs the phone:** one front-and-back recording on a nearly full Note 9.
