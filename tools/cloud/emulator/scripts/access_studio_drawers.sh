# The app for someone who sees, hears or moves differently: "studio_drawers 2.0" (what it does: tools/cloud/emulator/access.py).
# Run with:  tools/cloud-build.ps1 emulator <ref> access_studio_drawers phone33     Then:  python tools/cloud/emulator/access_faults.py <its folder>
. "$HERE_LIB/lib_app.sh"
python3 -c "import PIL" 2>/dev/null || python3 -m pip install -q pillow >/dev/null 2>&1 || true
command -v ffmpeg >/dev/null || { sudo apt-get update -qq; sudo apt-get install -y -qq ffmpeg >/dev/null; }
through_intro; settle 2
python3 "$HERE_LIB/access.py" studio_drawers 2.0
