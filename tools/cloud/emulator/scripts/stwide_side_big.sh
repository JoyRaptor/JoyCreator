# Studio on a wide screen: "drawers side big" (what it does: tools/cloud/emulator/stwide.py).
. "$HERE_LIB/lib_app.sh"
python3 -c "import PIL" 2>/dev/null || python3 -m pip install -q pillow >/dev/null 2>&1 || true
command -v ffmpeg >/dev/null || { sudo apt-get update -qq; sudo apt-get install -y -qq ffmpeg >/dev/null; }
through_intro; settle 2
python3 "$HERE_LIB/stwide.py" drawers side big
