# DR4-d: a project with no film (a blank audio project, one picture layer over the automatic black) previews 9:16, the
# shape its export has (model/NoFilmCanvas). Before NoFilmCanvas the preview measured the 16x16 black spacer and drew a
# square. Look at nofilm_preview.png: the picture area should be a tall portrait rectangle (about 9 wide to 16 high),
# not a square. The dump lists every node's bounds, so the shape is also readable from text.
. "$HERE_LIB/lib_app.sh"
seed_picture_project || echo "seed_picture_project stopped early"
settle 3
shot nofilm_preview
dump nofilm_preview
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -80
adb logcat -d | grep -iE "canvas|aspect|NoFilm" | tail -10
adb logcat -d | grep -E "FATAL|AndroidRuntime" | tail -5
echo "script done"
