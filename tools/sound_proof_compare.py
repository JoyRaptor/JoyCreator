"""Is the exported sound the sound the preview played? (EQ-1, GEN-1; pairs with SoundProofActivity)

  python tools/sound_proof_compare.py <soundproof folder> <exported file> <voice id> <tone id> <test voice wav>

The folder holds what each sound lane's preview player put out (ID.pcm) and where the lane starts (ID.txt). The lanes are
laid at their places and added, and compared with the export second by second: after lining up, how alike they are and how
much louder or quieter. Control: the same comparison with the untouched recording must come out clearly different, or the
check proves nothing. Needs numpy and ffmpeg."""
import subprocess
import sys

import numpy as np

SR = 48000


def decode(path):
    # Both channels, averaged here: ffmpeg's own "-ac 1" adds the two at -3 dB each in float, so the same sound came out 3 dB louder.
    raw = subprocess.run(["ffmpeg", "-nostdin", "-v", "error", "-i", path, "-vn", "-af", "aformat=channel_layouts=stereo|mono", "-ar", str(SR), "-f", "f32le", "-"],
                         check=True, capture_output=True).stdout
    ch = int(subprocess.run(["ffprobe", "-v", "error", "-select_streams", "a:0", "-show_entries", "stream=channels", "-of", "csv=p=0", path],
                            check=True, capture_output=True, text=True).stdout.strip().strip(","))
    return np.frombuffer(raw, "<f4").astype(np.float64).reshape(-1, min(ch, 2)).mean(axis=1)


def lane(folder, ident):
    notes = dict()
    flushes = []
    for line in open(f"{folder}/{ident}.txt", encoding="utf8"):
        k, v = line.split()
        if k == "flush":
            flushes.append(int(v))
        else:
            notes[k] = int(v)
    pcm = np.frombuffer(open(f"{folder}/{ident}.pcm", "rb").read(), "<i2").astype(np.float64) / 32768
    ch = notes["channels"]
    pcm = pcm[: len(pcm) // ch * ch].reshape(-1, ch).mean(axis=1)
    if notes["rate"] != SR:
        raise SystemExit(f"FAIL lane {ident} ran at {notes['rate']} Hz")
    inside = [f for f in flushes if 0 < f < len(pcm) * 2 * ch]
    # the lane starts where the editor put it: at its clip's edge, or a tick later and as much further into the clip
    return round((notes["offsetMs"] + notes.get("startUs", 0) / 1000) * SR / 1000), pcm, inside


def line_up(part, whole, at, reach=9600):
    """Best place for part near sample `at` of whole."""
    a, z = max(0, at - reach), min(len(whole), at + len(part) + reach)
    w = whole[a:z]
    n = 1 << int(np.ceil(np.log2(len(w) + len(part))))
    c = np.fft.irfft(np.fft.rfft(w, n) * np.conj(np.fft.rfft(part, n)), n)[: len(w) - len(part) + 1]
    return a + int(np.argmax(c))


def alike(a, b):
    g = np.dot(a, b) / max(1e-12, np.dot(a, a))
    return np.dot(a, b) / max(1e-12, np.sqrt(np.dot(a, a) * np.dot(b, b))), 20 * np.log10(max(1e-6, abs(g)))


def quarter(x):
    """x a quarter of a wave on: with x itself, any phase of the same sound."""
    n = 1 << int(np.ceil(np.log2(len(x) + 1)))
    f = np.fft.rfft(x, n)
    f[0] = f[-1] = 0
    return np.fft.irfft(f * -1j, n)[:len(x)]


def fit(parts, heard):
    """How alike the best mix of the parts is to what is heard, and how loud each part is in it."""
    m = np.stack(parts, axis=1)
    g = np.linalg.lstsq(m, heard, rcond=None)[0]
    made = m @ g
    return np.dot(made, heard) / max(1e-12, np.sqrt(np.dot(made, made) * np.dot(heard, heard))), g


def main():
    folder, exported, voice_id, tone_id, wav = sys.argv[1:6]
    bad = 0

    def say(ok, words):
        nonlocal bad
        bad += not ok
        print(("PASS " if ok else "FAIL ") + words)

    out = decode(exported)
    preview = np.zeros(max(len(out), 24 * SR) + SR)
    laid = {}
    for name, ident in (("voice", voice_id), ("tone", tone_id)):
        off, pcm, cuts = lane(folder, ident)
        say(not cuts, f"{name}: the preview played {len(pcm) / SR:.2f} s in one piece ({len(cuts)} breaks)")
        n = min(len(pcm), len(preview) - off)
        preview[off:off + n] += pcm[:n]
        laid[name] = np.zeros_like(preview)
        laid[name][off:off + n] = pcm[:n]
    turned = quarter(laid["tone"])
    raw = decode(wav)[2 * SR:20 * SR]
    plain = np.zeros_like(preview)
    plain[SR:SR + len(raw)] = raw
    worst, level, control, lags = 1.0, 0.0, 1.0, []
    for s in range(1, 19):
        part = preview[s * SR:(s + 1) * SR]
        if np.sqrt(np.mean(part ** 2)) < 1e-3:
            continue
        at = line_up(part, out, s * SR)
        lags.append(at - s * SR)
        tone = laid["tone"][s * SR:(s + 1) * SR]
        if np.sqrt(np.mean(tone ** 2)) < 1e-3:
            # the editor starts a lane a moment after the playhead reaches it, in step: compare from where it is heard
            first = int(np.argmax(np.abs(part) > 0))
            same, gain = alike(part[first:], out[at + first:at + SR])
        else:
            # A tone's wave starts from zero wherever the player starts it, so its phase is its own (nobody hears that);
            # its pitch, its level and its place beside the voice are not. The voice says where the second stands.
            at = s * SR + int(np.median(lags[:2]))
            lags[-1] = at - s * SR
            same, g = fit([laid["voice"][s * SR:(s + 1) * SR], tone, turned[s * SR:(s + 1) * SR]], out[at:at + SR])
            both = 20 * np.log10(np.maximum(1e-6, [abs(g[0]), np.hypot(g[1], g[2])]))
            gain = both[np.argmax(np.abs(both))]
        worst, level = min(worst, same), max(level, abs(gain))
        base = plain[s * SR:(s + 1) * SR]
        k = line_up(base, out, s * SR)
        other, _ = alike(base, out[k:k + SR])
        control = min(control, other)
        print(f"INFO second {s:2d}: alike {same:.4f}, {gain:+.2f} dB, {lags[-1] / 48:+.1f} ms   (untouched recording {other:.3f})")
    say(worst > 0.98, f"every second of the export is the sound the preview played (least alike {worst:.4f}, need 0.98)")
    say(level < 0.3, f"and as loud (within {level:.2f} dB)")
    say(lags and max(lags) - min(lags) < 48 and max(map(abs, lags)) < 48 * 45, f"and in step from start to end ({min(lags) / 48:+.1f} to {max(lags) / 48:+.1f} ms)")
    say(control < 0.9, f"control: the untouched recording is told apart ({control:.3f})")
    return bad


sys.exit(1 if main() else 0)
