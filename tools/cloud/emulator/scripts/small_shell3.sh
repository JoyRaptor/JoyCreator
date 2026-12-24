# Biggest text and largest display size together on a small phone (320 x 569 dp): access.py says what is done.
# Then: python tools/cloud/emulator/access_faults.py <its folder> cut reach small
. "$HERE_LIB/lib_app.sh"
python3 -c "import PIL" 2>/dev/null || python3 -m pip install -q pillow >/dev/null 2>&1 || true
command -v ffmpeg >/dev/null || { sudo apt-get update -qq; sudo apt-get install -y -qq ffmpeg >/dev/null; }
through_intro; settle 2
python3 "$HERE_LIB/access.py" cards:detect,storyboard,joybot-chat,whatsnew 2.0 small
