#!/usr/bin/env python3
"""Pad an rnnoise-nu model so FFmpeg's arnndn never reads unset memory.

Why: FFmpeg's arnndn (6.0 to 7.1; fixed upstream later with a memset) feeds the
noise and denoise GRUs an input of 24+24+42 = 90 and 24+48+42 = 114 values, but
its dot product reads a multiple of 4 (92 and 116). The 2 extra floats come from
uninitialised stack memory. On a PC they happen to be finite, so the zero weights
cancel them. On the Note 9 (FFmpegKit 6.0, arm64) they can be NaN or Inf, and
NaN * 0 = NaN: the GRU state locks up, the band gains freeze, and the whole clip
just gets quieter instead of cleaner.

Fix without rebuilding FFmpeg: give the VAD GRU 2 dummy neurons (24 -> 26) that
have only zero weights and zero bias, so they always output exactly 0. Then
noise_gru reads 24+26+42 = 92 values and denoise_gru 26+48+42 = 116, both
multiples of 4, so no unset value is ever read. The downstream weights for the
dummy neurons are 0, so the result is the same as the original model wherever
the original ran correctly.

Usage: pad_rnnn_model.py IN.rnnn OUT.rnnn
"""
import sys


def main(src, dst):
    lines = open(src, encoding="ascii").read().split("\n")
    if lines and lines[-1] == "":
        lines.pop()
    assert lines[0].strip() == "rnnoise-nu model file version 1", "not an rnnoise-nu v1 model"
    assert len(lines) == 22, "expected 22 lines (6 layers)"
    nums = lambda i: lines[i].split()
    hdr = lambda i: [int(v) for v in nums(i)]

    dense_in, dense_n, _ = hdr(1)
    vad_in, vad_n, vad_act = hdr(4)
    noise_in, noise_n, noise_act = hdr(8)
    den_in, den_n, den_act = hdr(12)
    vout_in, vout_n, vout_act = hdr(19)
    assert vad_in == dense_n and noise_in == dense_n + vad_n + 42
    assert den_in == vad_n + noise_n + 42 and vout_in == vad_n
    pad = (-(dense_n + vad_n + 42)) % 4
    assert pad == (-(vad_n + noise_n + 42)) % 4, "one dummy count cannot align both"
    assert dense_n % 4 == 0 and noise_n % 4 == 0
    if pad == 0:
        print("already aligned")
        open(dst, "w", encoding="ascii", newline="\n").write("\n".join(lines) + "\n")
        return
    N, P = vad_n, vad_n + pad
    z = lambda n: ["0"] * n

    def widen_gru_cols(values, rows):
        # File order: for each input row, 3 gates, each N neuron values.
        out = []
        for r in range(rows):
            for g in range(3):
                base = (r * 3 + g) * N
                out += values[base:base + N] + z(pad)
        return out

    out = list(lines)
    # VAD GRU: 24 -> 26 neurons.
    out[4] = f"{vad_in} {P} {vad_act}"
    out[5] = " ".join(widen_gru_cols(nums(5), vad_in))
    rec = widen_gru_cols(nums(6), N) + z(pad * 3 * P)
    out[6] = " ".join(rec)
    b = nums(7)
    out[7] = " ".join(b[0:N] + z(pad) + b[N:2 * N] + z(pad) + b[2 * N:3 * N] + z(pad))

    def insert_input_rows(values, neurons, at):
        row = 3 * neurons
        return values[:at * row] + z(pad * row) + values[at * row:]

    # noise_gru input = [dense_out, vad_state, features]: zero rows after the old vad_state.
    out[8] = f"{noise_in + pad} {noise_n} {noise_act}"
    out[9] = " ".join(insert_input_rows(nums(9), noise_n, dense_n + N))
    # denoise_gru input = [vad_state, noise_state, features].
    out[12] = f"{den_in + pad} {den_n} {den_act}"
    out[13] = " ".join(insert_input_rows(nums(13), den_n, N))
    # vad_output dense: weights are input-major, vout_n per input.
    out[19] = f"{vout_in + pad} {vout_n} {vout_act}"
    out[20] = " ".join(nums(20) + z(pad * vout_n))

    checks = {5: vad_in * P * 3, 6: P * P * 3, 7: 3 * P, 9: (noise_in + pad) * noise_n * 3,
              13: (den_in + pad) * den_n * 3, 20: (vout_in + pad) * vout_n}
    for i, n in checks.items():
        assert len(out[i].split()) == n, (i, len(out[i].split()), n)
    open(dst, "w", encoding="ascii", newline="\n").write("\n".join(out) + "\n")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
