# Arabic and Hebrew titles and captions read the right way round, still or moving letter by letter; "five" keeps its i.
# Judged by eye: the timeline block of each title is drawn by Android itself, so the picture must match it.
. "$HERE_LIB/lib_edge_studio.sh"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest; adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
choose_folder || echo "choose_folder stopped early"
media
A='"textAnimPreset":"RISE","textAnimGranularity":"LETTER","textAnimInPct":0.2,"textAnimOutPct":0.0'
proj TEST-still '{"clips":[c("wide",4000)],"textOverlays":[t(1,"مرحبا بالعالم 123",0.12),t(2,"שלום עולם! (טוב)",0.3),t(3,"Say שלום עולם now",0.48),t(4,"five offices",0.66),t(5,"مرحبا\nשלום\nfive",0.85)]}'
proj TEST-moving "{\"clips\":[c(\"wide\",4000)],\"textOverlays\":[t(1,\"مرحبا بالعالم 123\",0.15,**{$A}),t(2,\"שלום עולם!\",0.4,**{$A}),t(3,\"five offices\",0.65,**{$A})]}"
W='"words":[{"t":"مرحبا","s":0,"e":900},{"t":"بالعالم","s":900,"e":1900},{"t":"123","s":1900,"e":2600},{"t":"اليوم","s":2600,"e":3900}]'
for g in WORD LETTER; do
    proj TEST-captions-$g "{\"clips\":[c(\"wide\",4000,0,**{\"captionsEnabled\":True,\"captionStyleId\":\"pop\",\"captionCenterX\":0.5,\"captionCenterY\":0.7,\"captionSizeFraction\":0.08,\"captionAnimPreset\":\"$([ $g = LETTER ] && echo FADE || echo NONE)\",\"captionAnimGranularity\":\"$g\",\"captionAnimInPct\":0.1,\"transcripts\":[{\"id\":\"TEST-tr\",\"label\":\"Test\",\"engine\":\"vosk\",$W}],\"activeTranscript\":0})]}"
done
for p in still moving captions-WORD captions-LETTER; do
    echo "######## $p"; adb logcat -c; C0=0; A0=0
    open_studio TEST-$p; see ${p}_open; calm "$p: opening"
    in_studio || { say "FAULT $p: the Studio did not stay open (front: $(front))"; continue; }
    swipe 800 1900 700 1900 400; settle 2; see ${p}_early
    swipe 800 1900 300 1900 400; settle 2; see ${p}_later; calm "$p: scrolling"
    [ $p = still ] && { export_now $p 90; calm "$p: exporting"; }
    say "LOOK $p: ${p}_open, ${p}_early, ${p}_later"
done
F=$(adb shell "find /sdcard/Documents/JoyCreatorTest -name '*.mp4' | head -1" | tr -d '\r')
if [ -n "$F" ]; then adb pull "$F" /tmp/titles.mp4 >/dev/null; ffmpeg -loglevel error -y -ss 1 -i /tmp/titles.mp4 -frames:v 1 "$OUT/exported_frame.png" && say "LOOK the exported film: exported_frame"; else say "FAULT still: no exported film found"; fi
