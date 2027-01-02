# JB-TIMELAPSE: one time-lapse over three visits, the app's process ended between them (jblapse.py).
. "$HERE_LIB/lib_app.sh"
python3 -c "import PIL" 2>/dev/null || python3 -m pip install -q pillow >/dev/null 2>&1 || true
python3 "$HERE_LIB/jblapse.py"
