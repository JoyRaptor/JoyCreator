# Makes three small films in the folder it is given: both.mp4 (3 s, pictures and sound), empty_track.mp4 (the same in pieces, with
# every piece of the picture taken out: the track is declared and holds nothing), no_track.mp4 (sound alone). And what is left when a
# take got nothing: opening.mp4 (only the head every film begins with) and nothing.mp4 (0 bytes).
set -e
D=${1:?a folder}; mkdir -p "$D"
ffmpeg -v error -y -f lavfi -i testsrc=size=720x1280:rate=30:duration=3 -f lavfi -i sine=frequency=440:duration=3:sample_rate=48000 \
    -c:v libx264 -pix_fmt yuv420p -g 30 -c:a aac -b:a 96k -movflags +frag_keyframe+empty_moov+default_base_moof+separate_moof "$D/both.mp4"
ffmpeg -v error -y -i "$D/both.mp4" -vn -c:a copy -movflags +frag_keyframe+empty_moov+default_base_moof "$D/no_track.mp4"
PY=python3; $PY -c pass 2>/dev/null || PY=python
$PY - "$D/both.mp4" "$D/empty_track.mp4" <<'END'
import os, struct, sys
b = open(sys.argv[1], "rb").read()
out, i, drop = b"", 0, False
while i < len(b):
    n, kind = struct.unpack(">I4s", b[i:i + 8])
    box = b[i:i + n]
    if kind == b"moof":
        at = box.index(b"tfhd")
        drop = struct.unpack(">I", box[at + 8:at + 12])[0] == 1        # track 1 is the picture
    if not (drop and kind in (b"moof", b"mdat")) and kind not in (b"mfra", b"sidx"):
        out += box
    i += n
open(sys.argv[2], "wb").write(out)
d = os.path.dirname(sys.argv[2])
open(os.path.join(d, "opening.mp4"), "wb").write(b[:b.index(b"moof") - 4])
open(os.path.join(d, "nothing.mp4"), "wb").close()
END
for f in both empty_track no_track; do
    echo "$f: $(wc -c < "$D/$f.mp4") bytes"
    ffprobe -v error -count_packets -show_entries stream=codec_type,nb_read_packets:format=duration -of csv=p=0 "$D/$f.mp4"
done
