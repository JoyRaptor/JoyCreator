/*
 * Studio Voice speech cleaner: RNNoise ("rnnoise-nu" model files) for one or two channels.
 *
 * Why this exists instead of FFmpeg's arnndn filter (STU-VOICE, 12-07): the bundled FFmpegKit 6.0
 * arnndn reads stack memory it never wrote (the padding after Ly and Exp in its band DCT, and after
 * the noise/denoise GRU inputs). Upstream FFmpeg later fixed this with memsets. On the Note 9 that
 * memory holds leftovers from the AAC encoder (infinities), so NaN * 0 stalled the network and the
 * clip only got quieter. Measured on the phone: arnndn + WAV output cleaned (rain pauses -50.9 dB),
 * arnndn + AAC output in the same run did not (-40.8 dB, voice 11 dB down); PC FFmpeg cleaned both.
 *
 * This file is the maths of FFmpeg's af_arnndn.c (master, with those fixes), with every buffer
 * zeroed and plain C loops, plus a small mixed-radix FFT, so its result does not depend on what
 * else ran on the thread. Same framing as the filter: 480-sample frames, one frame of delay, a
 * trailing partial frame is not output.
 *
 * Copyright (c) 2018 Gregor Richards
 * Copyright (c) 2017 Mozilla
 * Copyright (c) 2005-2009 Xiph.Org Foundation
 * Copyright (c) 2007-2008 CSIRO
 * Copyright (c) 2008-2011 Octasic Inc.
 * Copyright (c) Jean-Marc Valin
 * Copyright (c) 2019 Paul B Mahol
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions
 * are met:
 *
 * - Redistributions of source code must retain the above copyright
 *   notice, this list of conditions and the following disclaimer.
 *
 * - Redistributions in binary form must reproduce the above copyright
 *   notice, this list of conditions and the following disclaimer in the
 *   documentation and/or other materials provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS
 * ``AS IS'' AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT
 * LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR
 * A PARTICULAR PURPOSE ARE DISCLAIMED.  IN NO EVENT SHALL THE FOUNDATION OR
 * CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL,
 * EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO,
 * PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR
 * PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF
 * LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING
 * NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */

#include <math.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#ifndef M_PI
#define M_PI 3.14159265358979323846
#endif

#define FRAME_SIZE_SHIFT 2
#define FRAME_SIZE (120 << FRAME_SIZE_SHIFT)
#define WINDOW_SIZE (2 * FRAME_SIZE)
#define FREQ_SIZE (FRAME_SIZE + 1)

#define PITCH_MIN_PERIOD 60
#define PITCH_MAX_PERIOD 768
#define PITCH_FRAME_SIZE 960
#define PITCH_BUF_SIZE (PITCH_MAX_PERIOD + PITCH_FRAME_SIZE)

#define SQUARE(x) ((x) * (x))
#define NB_BANDS 22
#define CEPS_MEM 8
#define NB_DELTA_CEPS 6
#define NB_FEATURES (NB_BANDS + 3 * NB_DELTA_CEPS + 2)
#define WEIGHTS_SCALE (1.f / 256)
#define MAX_NEURONS 128

#define ACTIVATION_TANH 0
#define ACTIVATION_SIGMOID 1
#define ACTIVATION_RELU 2

#define MAXF(a, b) ((a) > (b) ? (a) : (b))
#define MINF(a, b) ((a) > (b) ? (b) : (a))
#define ABSI(a) ((a) >= 0 ? (a) : -(a))
#define ALIGN4(x) (((x) + 3) & ~3)

typedef struct { float re, im; } cpx;

typedef struct {
    float *bias, *input_weights;
    int nb_inputs, nb_neurons, activation;
} DenseLayer;

typedef struct {
    float *bias, *input_weights, *recurrent_weights;
    int nb_inputs, nb_neurons, activation;
} GRULayer;

typedef struct {
    DenseLayer input_dense, denoise_output, vad_output;
    GRULayer vad_gru, noise_gru, denoise_gru;
} RNNModel;

typedef struct {
    float analysis_mem[FRAME_SIZE];
    float cepstral_mem[CEPS_MEM][NB_BANDS];
    int memid;
    float synthesis_mem[FRAME_SIZE];
    float pitch_buf[PITCH_BUF_SIZE];
    float last_gain;
    int last_period;
    float mem_hp_x[2];
    float lastg[NB_BANDS];
    float history[FRAME_SIZE];
    float vad_gru_state[MAX_NEURONS];
    float noise_gru_state[MAX_NEURONS];
    float denoise_gru_state[MAX_NEURONS];
} DenoiseState;

/* 960 = 4 * 4 * 4 * 3 * 5, decimation in time (kiss_fft layout). */
static const int fft_factors[] = { 4, 240, 4, 60, 4, 15, 3, 5, 5, 1 };

typedef struct StudioVoice {
    RNNModel model;
    float mix;
    int channels;
    DenoiseState *st;
    float window[WINDOW_SIZE];
    float dct_table[NB_BANDS][NB_BANDS];
    cpx twiddle[WINDOW_SIZE];
    cpx itwiddle[WINDOW_SIZE];
} StudioVoice;

/* ---- FFT ---------------------------------------------------------------------------------- */

static void fft_butterfly(cpx *out, int fstride, int m, int p, const cpx *tw)
{
    cpx scratch[5];
    for (int u = 0; u < m; u++) {
        for (int q1 = 0, k = u; q1 < p; q1++, k += m)
            scratch[q1] = out[k];
        for (int q1 = 0, k = u; q1 < p; q1++, k += m) {
            int twidx = 0;
            cpx sum = scratch[0];
            for (int q = 1; q < p; q++) {
                twidx += fstride * k;
                if (twidx >= WINDOW_SIZE) twidx -= WINDOW_SIZE * (twidx / WINDOW_SIZE);
                sum.re += scratch[q].re * tw[twidx].re - scratch[q].im * tw[twidx].im;
                sum.im += scratch[q].re * tw[twidx].im + scratch[q].im * tw[twidx].re;
            }
            out[k] = sum;
        }
    }
}

static void fft_work(cpx *out, const cpx *in, int fstride, const int *factors, const cpx *tw)
{
    const int p = factors[0], m = factors[1];
    cpx *const beg = out, *const end = out + p * m;
    if (m == 1) {
        do { *out = *in; in += fstride; } while (++out != end);
    } else {
        do { fft_work(out, in, fstride * p, factors + 2, tw); in += fstride; out += m; } while (out != end);
    }
    fft_butterfly(beg, fstride, m, p, tw);
}

/* Unscaled DFT of WINDOW_SIZE points; inverse uses the conjugate twiddles (like av_tx, scale 1). */
static void fft(const StudioVoice *s, cpx *out, const cpx *in, int inverse)
{
    fft_work(out, in, 1, fft_factors, inverse ? s->itwiddle : s->twiddle);
}

/* ---- model file --------------------------------------------------------------------------- */

static int read_int(FILE *f, int *v) { return fscanf(f, "%d", v) == 1; }

static void skip_line(FILE *f)
{
    int c;
    while ((c = fgetc(f)) != EOF && c != '\n') {}
}

static int read_activation(FILE *f, int *activation)
{
    int a;
    if (!read_int(f, &a) || a < 0 || a > 128) return 0;
    *activation = a == 1 ? ACTIVATION_SIGMOID : a == 2 ? ACTIVATION_RELU : ACTIVATION_TANH;
    return 1;
}

static int read_size(FILE *f, int *v) { return read_int(f, v) && *v >= 1 && *v <= MAX_NEURONS; }

static float *read_array(FILE *f, int len)
{
    float *values = calloc((size_t) len, sizeof(float));
    int in;
    if (!values) return NULL;
    for (int i = 0; i < len; i++) {
        if (!read_int(f, &in)) { free(values); return NULL; }
        values[i] = (float) in;
    }
    return values;
}

/* Laid out as FFmpeg does: per gate, rows padded to a multiple of 4 inputs (padding stays 0). */
static float *read_array3(FILE *f, int len0, int len1, int len2)
{
    const int a0 = ALIGN4(len0);
    float *values = calloc((size_t) a0 * ALIGN4(len1) * len2, sizeof(float));
    int in;
    if (!values) return NULL;
    for (int k = 0; k < len0; k++)
        for (int i = 0; i < len2; i++)
            for (int j = 0; j < len1; j++) {
                if (!read_int(f, &in)) { free(values); return NULL; }
                values[j * len2 * a0 + i * a0 + k] = (float) in;
            }
    return values;
}

static int read_dense(FILE *f, DenseLayer *l)
{
    if (!read_size(f, &l->nb_inputs) || !read_size(f, &l->nb_neurons) || !read_activation(f, &l->activation))
        return 0;
    skip_line(f);
    if (!(l->input_weights = read_array(f, l->nb_inputs * l->nb_neurons))) return 0;
    skip_line(f);
    if (!(l->bias = read_array(f, l->nb_neurons))) return 0;
    skip_line(f);
    return 1;
}

static int read_gru(FILE *f, GRULayer *l)
{
    if (!read_size(f, &l->nb_inputs) || !read_size(f, &l->nb_neurons) || !read_activation(f, &l->activation))
        return 0;
    skip_line(f);
    if (!(l->input_weights = read_array3(f, l->nb_inputs, l->nb_neurons, 3))) return 0;
    skip_line(f);
    if (!(l->recurrent_weights = read_array3(f, l->nb_neurons, l->nb_neurons, 3))) return 0;
    skip_line(f);
    if (!(l->bias = read_array(f, l->nb_neurons * 3))) return 0;
    skip_line(f);
    return 1;
}

static void free_model(RNNModel *m)
{
    DenseLayer *dense[] = { &m->input_dense, &m->denoise_output, &m->vad_output };
    GRULayer *gru[] = { &m->vad_gru, &m->noise_gru, &m->denoise_gru };
    for (int i = 0; i < 3; i++) {
        free(dense[i]->bias); free(dense[i]->input_weights);
        free(gru[i]->bias); free(gru[i]->input_weights); free(gru[i]->recurrent_weights);
    }
    memset(m, 0, sizeof(*m));
}

static int load_model(RNNModel *m, const char *path)
{
    FILE *f = fopen(path, "r");
    int version, ok;
    if (!f) return 0;
    ok = fscanf(f, "rnnoise-nu model file version %d\n", &version) == 1 && version == 1
        && read_dense(f, &m->input_dense) && read_gru(f, &m->vad_gru) && read_gru(f, &m->noise_gru)
        && read_gru(f, &m->denoise_gru) && read_dense(f, &m->denoise_output) && read_dense(f, &m->vad_output);
    fclose(f);
    /* The same shape checks upstream FFmpeg added. */
    ok = ok && m->input_dense.nb_inputs == NB_FEATURES
        && m->vad_gru.nb_inputs == m->input_dense.nb_neurons
        && m->noise_gru.nb_inputs == m->input_dense.nb_neurons + m->vad_gru.nb_neurons + NB_FEATURES
        && m->denoise_gru.nb_inputs == m->vad_gru.nb_neurons + m->noise_gru.nb_neurons + NB_FEATURES
        && m->denoise_output.nb_inputs == m->denoise_gru.nb_neurons
        && m->denoise_output.nb_neurons == NB_BANDS
        && m->vad_output.nb_inputs == m->vad_gru.nb_neurons
        && m->vad_output.nb_neurons == 1;
    if (!ok) free_model(m);
    return ok;
}

/* ---- signal analysis (FFmpeg af_arnndn.c) ------------------------------------------------- */

static float dot(const float *a, const float *b, int n)
{
    float sum = 0.f;
    for (int i = 0; i < n; i++) sum += a[i] * b[i];
    return sum;
}

static void biquad(float *y, float mem[2], const float *x, const float *b, const float *a, int N)
{
    for (int i = 0; i < N; i++) {
        float xi = x[i], yi = x[i] + mem[0];
        mem[0] = mem[1] + (b[0] * xi - a[0] * yi);
        mem[1] = (b[1] * xi - a[1] * yi);
        y[i] = yi;
    }
}

static void forward_transform(const StudioVoice *s, cpx *out, const float *in)
{
    cpx x[WINDOW_SIZE], y[WINDOW_SIZE];
    for (int i = 0; i < WINDOW_SIZE; i++) { x[i].re = in[i]; x[i].im = 0; }
    fft(s, y, x, 0);
    memcpy(out, y, FREQ_SIZE * sizeof(cpx));
}

static void inverse_transform(const StudioVoice *s, float *out, const cpx *in)
{
    cpx x[WINDOW_SIZE], y[WINDOW_SIZE];
    memcpy(x, in, FREQ_SIZE * sizeof(cpx));
    for (int i = FREQ_SIZE; i < WINDOW_SIZE; i++) {
        x[i].re = x[WINDOW_SIZE - i].re;
        x[i].im = -x[WINDOW_SIZE - i].im;
    }
    fft(s, y, x, 1);
    for (int i = 0; i < WINDOW_SIZE; i++) out[i] = y[i].re / WINDOW_SIZE;
}

static const uint8_t eband5ms[] = {
    0, 1, 2, 3, 4, 5, 6, 7, 8, 10, 12, 14, 16, 20, 24, 28, 34, 40, 48, 60, 78, 100
};

static void compute_band_energy(float *bandE, const cpx *X)
{
    float sum[NB_BANDS] = { 0 };
    for (int i = 0; i < NB_BANDS - 1; i++) {
        const int band_size = (eband5ms[i + 1] - eband5ms[i]) << FRAME_SIZE_SHIFT;
        for (int j = 0; j < band_size; j++) {
            const cpx v = X[(eband5ms[i] << FRAME_SIZE_SHIFT) + j];
            float frac = (float) j / band_size, tmp = SQUARE(v.re) + SQUARE(v.im);
            sum[i] += (1.f - frac) * tmp;
            sum[i + 1] += frac * tmp;
        }
    }
    sum[0] *= 2;
    sum[NB_BANDS - 1] *= 2;
    memcpy(bandE, sum, sizeof(sum));
}

static void compute_band_corr(float *bandE, const cpx *X, const cpx *P)
{
    float sum[NB_BANDS] = { 0 };
    for (int i = 0; i < NB_BANDS - 1; i++) {
        const int band_size = (eband5ms[i + 1] - eband5ms[i]) << FRAME_SIZE_SHIFT;
        for (int j = 0; j < band_size; j++) {
            const int k = (eband5ms[i] << FRAME_SIZE_SHIFT) + j;
            float frac = (float) j / band_size, tmp = X[k].re * P[k].re + X[k].im * P[k].im;
            sum[i] += (1 - frac) * tmp;
            sum[i + 1] += frac * tmp;
        }
    }
    sum[0] *= 2;
    sum[NB_BANDS - 1] *= 2;
    memcpy(bandE, sum, sizeof(sum));
}

static void frame_analysis(const StudioVoice *s, DenoiseState *st, cpx *X, float *Ex, const float *in)
{
    float x[WINDOW_SIZE];
    memcpy(x, st->analysis_mem, FRAME_SIZE * sizeof(float));
    memcpy(x + FRAME_SIZE, in, FRAME_SIZE * sizeof(float));
    memcpy(st->analysis_mem, in, FRAME_SIZE * sizeof(float));
    for (int i = 0; i < WINDOW_SIZE; i++) x[i] *= s->window[i];
    forward_transform(s, X, x);
    compute_band_energy(Ex, X);
}

static void frame_synthesis(const StudioVoice *s, DenoiseState *st, float *out, const cpx *y)
{
    float x[WINDOW_SIZE];
    const float mix = s->mix, imix = 1.f - MAXF(mix, 0.f);
    inverse_transform(s, x, y);
    for (int i = 0; i < WINDOW_SIZE; i++) x[i] *= s->window[i];
    for (int i = 0; i < FRAME_SIZE; i++) x[i] += st->synthesis_mem[i];
    memcpy(out, x, FRAME_SIZE * sizeof(float));
    memcpy(st->synthesis_mem, &x[FRAME_SIZE], FRAME_SIZE * sizeof(float));
    for (int n = 0; n < FRAME_SIZE; n++) out[n] = out[n] * mix + st->history[n] * imix;
}

static void xcorr_kernel(const float *x, const float *y, float sum[4], int len)
{
    float y_0, y_1, y_2, y_3 = 0;
    int j;
    y_0 = *y++; y_1 = *y++; y_2 = *y++;
    for (j = 0; j < len - 3; j += 4) {
        float tmp;
        tmp = *x++; y_3 = *y++;
        sum[0] += tmp * y_0; sum[1] += tmp * y_1; sum[2] += tmp * y_2; sum[3] += tmp * y_3;
        tmp = *x++; y_0 = *y++;
        sum[0] += tmp * y_1; sum[1] += tmp * y_2; sum[2] += tmp * y_3; sum[3] += tmp * y_0;
        tmp = *x++; y_1 = *y++;
        sum[0] += tmp * y_2; sum[1] += tmp * y_3; sum[2] += tmp * y_0; sum[3] += tmp * y_1;
        tmp = *x++; y_2 = *y++;
        sum[0] += tmp * y_3; sum[1] += tmp * y_0; sum[2] += tmp * y_1; sum[3] += tmp * y_2;
    }
    if (j++ < len) {
        float tmp = *x++; y_3 = *y++;
        sum[0] += tmp * y_0; sum[1] += tmp * y_1; sum[2] += tmp * y_2; sum[3] += tmp * y_3;
    }
    if (j++ < len) {
        float tmp = *x++; y_0 = *y++;
        sum[0] += tmp * y_1; sum[1] += tmp * y_2; sum[2] += tmp * y_3; sum[3] += tmp * y_0;
    }
    if (j < len) {
        float tmp = *x++; y_1 = *y++;
        sum[0] += tmp * y_2; sum[1] += tmp * y_3; sum[2] += tmp * y_0; sum[3] += tmp * y_1;
    }
}

static void celt_pitch_xcorr(const float *x, const float *y, float *xcorr, int len, int max_pitch)
{
    int i;
    for (i = 0; i < max_pitch - 3; i += 4) {
        float sum[4] = { 0, 0, 0, 0 };
        xcorr_kernel(x, y + i, sum, len);
        xcorr[i] = sum[0]; xcorr[i + 1] = sum[1]; xcorr[i + 2] = sum[2]; xcorr[i + 3] = sum[3];
    }
    for (; i < max_pitch; i++) xcorr[i] = dot(x, y + i, len);
}

static void celt_autocorr(const float *x, float *ac, int lag, int n)
{
    const int fastN = n - lag;
    celt_pitch_xcorr(x, x, ac, fastN, lag + 1);
    for (int k = 0; k <= lag; k++) {
        float d = 0.f;
        for (int i = k + fastN; i < n; i++) d += x[i] * x[i - k];
        ac[k] += d;
    }
}

static void celt_lpc(float *lpc, const float *ac, int p)
{
    float r, error = ac[0];
    memset(lpc, 0, p * sizeof(float));
    if (ac[0] != 0) {
        for (int i = 0; i < p; i++) {
            float rr = 0;
            for (int j = 0; j < i; j++) rr += (lpc[j] * ac[i - j]);
            rr += ac[i + 1];
            r = -rr / error;
            lpc[i] = r;
            for (int j = 0; j < (i + 1) >> 1; j++) {
                float tmp1 = lpc[j], tmp2 = lpc[i - 1 - j];
                lpc[j] = tmp1 + (r * tmp2);
                lpc[i - 1 - j] = tmp2 + (r * tmp1);
            }
            error = error - (r * r * error);
            if (error < .001f * ac[0]) break;
        }
    }
}

static void celt_fir5(const float *x, const float *num, float *y, int N, float *mem)
{
    float num0 = num[0], num1 = num[1], num2 = num[2], num3 = num[3], num4 = num[4];
    float mem0 = mem[0], mem1 = mem[1], mem2 = mem[2], mem3 = mem[3], mem4 = mem[4];
    for (int i = 0; i < N; i++) {
        float sum = x[i];
        sum += (num0 * mem0); sum += (num1 * mem1); sum += (num2 * mem2);
        sum += (num3 * mem3); sum += (num4 * mem4);
        mem4 = mem3; mem3 = mem2; mem2 = mem1; mem1 = mem0; mem0 = x[i];
        y[i] = sum;
    }
    mem[0] = mem0; mem[1] = mem1; mem[2] = mem2; mem[3] = mem3; mem[4] = mem4;
}

static void pitch_downsample(const float *x, float *x_lp, int len)
{
    float ac[5] = { 0 }, tmp = 1.0f, lpc[4] = { 0 }, mem[5] = { 0 }, lpc2[5];
    const float c1 = .8f;
    for (int i = 1; i < len >> 1; i++)
        x_lp[i] = .5f * (.5f * (x[(2 * i - 1)] + x[(2 * i + 1)]) + x[2 * i]);
    x_lp[0] = .5f * (.5f * (x[1]) + x[0]);
    celt_autocorr(x_lp, ac, 4, len >> 1);
    ac[0] *= 1.0001f;
    for (int i = 1; i <= 4; i++) ac[i] -= ac[i] * (.008f * i) * (.008f * i);
    celt_lpc(lpc, ac, 4);
    for (int i = 0; i < 4; i++) { tmp = .9f * tmp; lpc[i] = (lpc[i] * tmp); }
    lpc2[0] = lpc[0] + .8f;
    lpc2[1] = lpc[1] + (c1 * lpc[0]);
    lpc2[2] = lpc[2] + (c1 * lpc[1]);
    lpc2[3] = lpc[3] + (c1 * lpc[2]);
    lpc2[4] = (c1 * lpc[3]);
    celt_fir5(x_lp, lpc2, x_lp, len >> 1, mem);
}

static void dual_inner_prod(const float *x, const float *y01, const float *y02, int N, float *xy1, float *xy2)
{
    float xy01 = 0, xy02 = 0;
    for (int i = 0; i < N; i++) { xy01 += (x[i] * y01[i]); xy02 += (x[i] * y02[i]); }
    *xy1 = xy01;
    *xy2 = xy02;
}

static float compute_pitch_gain(float xy, float xx, float yy) { return xy / sqrtf(1.f + xx * yy); }

static const uint8_t second_check[16] = { 0, 0, 3, 2, 3, 2, 5, 2, 3, 2, 3, 2, 5, 2, 3, 2 };

static float remove_doubling(float *x, int maxperiod, int minperiod, int N, int *T0_, int prev_period, float prev_gain)
{
    int k, i, T, T0, offset, minperiod0 = minperiod;
    float g, g0, pg, xy = 0, xx = 0, yy, xy2 = 0, xcorr[3], best_xy, best_yy;
    float yy_lookup[PITCH_MAX_PERIOD + 1];
    memset(yy_lookup, 0, sizeof(yy_lookup));
    maxperiod /= 2; minperiod /= 2; *T0_ /= 2; prev_period /= 2; N /= 2;
    x += maxperiod;
    if (*T0_ >= maxperiod) *T0_ = maxperiod - 1;
    T = T0 = *T0_;
    dual_inner_prod(x, x, x - T0, N, &xx, &xy);
    yy_lookup[0] = xx;
    yy = xx;
    for (i = 1; i <= maxperiod; i++) {
        yy = yy + (x[-i] * x[-i]) - (x[N - i] * x[N - i]);
        yy_lookup[i] = MAXF(0, yy);
    }
    yy = yy_lookup[T0];
    best_xy = xy;
    best_yy = yy;
    g = g0 = compute_pitch_gain(xy, xx, yy);
    for (k = 2; k <= 15; k++) {
        int T1, T1b;
        float g1, cont, thresh;
        T1 = (2 * T0 + k) / (2 * k);
        if (T1 < minperiod) break;
        if (k == 2) T1b = T1 + T0 > maxperiod ? T0 : T0 + T1;
        else T1b = (2 * second_check[k] * T0 + k) / (2 * k);
        dual_inner_prod(x, &x[-T1], &x[-T1b], N, &xy, &xy2);
        xy = .5f * (xy + xy2);
        yy = .5f * (yy_lookup[T1] + yy_lookup[T1b]);
        g1 = compute_pitch_gain(xy, xx, yy);
        if (ABSI(T1 - prev_period) <= 1) cont = prev_gain;
        else if (ABSI(T1 - prev_period) <= 2 && 5 * k * k < T0) cont = prev_gain * .5f;
        else cont = 0;
        thresh = MAXF(.3f, (.7f * g0) - cont);
        if (T1 < 3 * minperiod) thresh = MAXF(.4f, (.85f * g0) - cont);
        else if (T1 < 2 * minperiod) thresh = MAXF(.5f, (.9f * g0) - cont);
        if (g1 > thresh) { best_xy = xy; best_yy = yy; T = T1; g = g1; }
    }
    best_xy = MAXF(0, best_xy);
    pg = best_yy <= best_xy ? 1.0f : best_xy / (best_yy + 1);
    for (k = 0; k < 3; k++) xcorr[k] = dot(x, x - (T + k - 1), N);
    if ((xcorr[2] - xcorr[0]) > .7f * (xcorr[1] - xcorr[0])) offset = 1;
    else if ((xcorr[0] - xcorr[2]) > (.7f * (xcorr[1] - xcorr[2]))) offset = -1;
    else offset = 0;
    if (pg > g) pg = g;
    *T0_ = 2 * T + offset;
    if (*T0_ < minperiod0) *T0_ = minperiod0;
    return pg;
}

static void find_best_pitch(const float *xcorr, const float *y, int len, int max_pitch, int *best_pitch)
{
    float best_num[2] = { -1, -1 }, best_den[2] = { 0, 0 }, Syy = 1.f;
    best_pitch[0] = 0;
    best_pitch[1] = 1;
    for (int j = 0; j < len; j++) Syy += y[j] * y[j];
    for (int i = 0; i < max_pitch; i++) {
        if (xcorr[i] > 0) {
            float xcorr16 = xcorr[i] * 1e-12f, num = xcorr16 * xcorr16;
            if ((num * best_den[1]) > (best_num[1] * Syy)) {
                if ((num * best_den[0]) > (best_num[0] * Syy)) {
                    best_num[1] = best_num[0]; best_den[1] = best_den[0]; best_pitch[1] = best_pitch[0];
                    best_num[0] = num; best_den[0] = Syy; best_pitch[0] = i;
                } else {
                    best_num[1] = num; best_den[1] = Syy; best_pitch[1] = i;
                }
            }
        }
        Syy += y[i + len] * y[i + len] - y[i] * y[i];
        Syy = MAXF(1, Syy);
    }
}

static void pitch_search(const float *x_lp, const float *y, int len, int max_pitch, int *pitch)
{
    int best_pitch[2] = { 0, 0 }, offset;
    const int lag = len + max_pitch;
    float x_lp4[WINDOW_SIZE], y_lp4[WINDOW_SIZE], xcorr[WINDOW_SIZE];
    memset(x_lp4, 0, sizeof(x_lp4)); memset(y_lp4, 0, sizeof(y_lp4)); memset(xcorr, 0, sizeof(xcorr));
    for (int j = 0; j < len >> 2; j++) x_lp4[j] = x_lp[2 * j];
    for (int j = 0; j < lag >> 2; j++) y_lp4[j] = y[2 * j];
    celt_pitch_xcorr(x_lp4, y_lp4, xcorr, len >> 2, max_pitch >> 2);
    find_best_pitch(xcorr, y_lp4, len >> 2, max_pitch >> 2, best_pitch);
    for (int i = 0; i < max_pitch >> 1; i++) {
        float sum;
        xcorr[i] = 0;
        if (ABSI(i - 2 * best_pitch[0]) > 2 && ABSI(i - 2 * best_pitch[1]) > 2) continue;
        sum = dot(x_lp, y + i, len >> 1);
        xcorr[i] = MAXF(-1, sum);
    }
    find_best_pitch(xcorr, y, len >> 1, max_pitch >> 1, best_pitch);
    if (best_pitch[0] > 0 && best_pitch[0] < (max_pitch >> 1) - 1) {
        float a = xcorr[best_pitch[0] - 1], b = xcorr[best_pitch[0]], c = xcorr[best_pitch[0] + 1];
        if (c - a > .7f * (b - a)) offset = 1;
        else if (a - c > .7f * (b - c)) offset = -1;
        else offset = 0;
    } else {
        offset = 0;
    }
    *pitch = 2 * best_pitch[0] - offset;
}

/* Exactly NB_BANDS terms: nothing past the end of `in` is read (the FFmpeg 6.0 bug). */
static void dct(const StudioVoice *s, float *out, const float *in)
{
    for (int i = 0; i < NB_BANDS; i++) out[i] = dot(in, s->dct_table[i], NB_BANDS) * sqrtf(2.f / 22);
}

static int compute_frame_features(const StudioVoice *s, DenoiseState *st, cpx *X, cpx *P,
                                  float *Ex, float *Ep, float *Exp, float *features, const float *in)
{
    float E = 0, spec_variability = 0, gain, follow, logMax;
    float *ceps_0, *ceps_1, *ceps_2;
    float Ly[NB_BANDS], p[WINDOW_SIZE], pitch_buf[PITCH_BUF_SIZE >> 1], tmp[NB_BANDS];
    int pitch_index = 0;

    memset(pitch_buf, 0, sizeof(pitch_buf));
    frame_analysis(s, st, X, Ex, in);
    memmove(st->pitch_buf, &st->pitch_buf[FRAME_SIZE], (PITCH_BUF_SIZE - FRAME_SIZE) * sizeof(float));
    memcpy(&st->pitch_buf[PITCH_BUF_SIZE - FRAME_SIZE], in, FRAME_SIZE * sizeof(float));
    pitch_downsample(st->pitch_buf, pitch_buf, PITCH_BUF_SIZE);
    pitch_search(pitch_buf + (PITCH_MAX_PERIOD >> 1), pitch_buf, PITCH_FRAME_SIZE,
                 PITCH_MAX_PERIOD - 3 * PITCH_MIN_PERIOD, &pitch_index);
    pitch_index = PITCH_MAX_PERIOD - pitch_index;
    gain = remove_doubling(pitch_buf, PITCH_MAX_PERIOD, PITCH_MIN_PERIOD, PITCH_FRAME_SIZE,
                           &pitch_index, st->last_period, st->last_gain);
    st->last_period = pitch_index;
    st->last_gain = gain;

    for (int i = 0; i < WINDOW_SIZE; i++)
        p[i] = st->pitch_buf[PITCH_BUF_SIZE - WINDOW_SIZE - pitch_index + i] * s->window[i];
    forward_transform(s, P, p);
    compute_band_energy(Ep, P);
    compute_band_corr(Exp, X, P);
    for (int i = 0; i < NB_BANDS; i++) Exp[i] = Exp[i] / sqrtf(.001f + Ex[i] * Ep[i]);

    dct(s, tmp, Exp);
    for (int i = 0; i < NB_DELTA_CEPS; i++) features[NB_BANDS + 2 * NB_DELTA_CEPS + i] = tmp[i];
    features[NB_BANDS + 2 * NB_DELTA_CEPS] -= 1.3;
    features[NB_BANDS + 2 * NB_DELTA_CEPS + 1] -= 0.9;
    features[NB_BANDS + 3 * NB_DELTA_CEPS] = .01 * (pitch_index - 300);
    logMax = -2;
    follow = -2;
    for (int i = 0; i < NB_BANDS; i++) {
        Ly[i] = log10f(1e-2f + Ex[i]);
        Ly[i] = MAXF(logMax - 7, MAXF(follow - 1.5, Ly[i]));
        logMax = MAXF(logMax, Ly[i]);
        follow = MAXF(follow - 1.5, Ly[i]);
        E += Ex[i];
    }
    if (E < 0.04f) {
        memset(features, 0, NB_FEATURES * sizeof(float));
        return 1;
    }
    dct(s, features, Ly);
    features[0] -= 12;
    features[1] -= 4;
    ceps_0 = st->cepstral_mem[st->memid];
    ceps_1 = (st->memid < 1) ? st->cepstral_mem[CEPS_MEM + st->memid - 1] : st->cepstral_mem[st->memid - 1];
    ceps_2 = (st->memid < 2) ? st->cepstral_mem[CEPS_MEM + st->memid - 2] : st->cepstral_mem[st->memid - 2];
    for (int i = 0; i < NB_BANDS; i++) ceps_0[i] = features[i];
    st->memid++;
    for (int i = 0; i < NB_DELTA_CEPS; i++) {
        features[i] = ceps_0[i] + ceps_1[i] + ceps_2[i];
        features[NB_BANDS + i] = ceps_0[i] - ceps_2[i];
        features[NB_BANDS + NB_DELTA_CEPS + i] = ceps_0[i] - 2 * ceps_1[i] + ceps_2[i];
    }
    if (st->memid == CEPS_MEM) st->memid = 0;
    for (int i = 0; i < CEPS_MEM; i++) {
        float mindist = 1e15f;
        for (int j = 0; j < CEPS_MEM; j++) {
            float dist = 0.f;
            for (int k = 0; k < NB_BANDS; k++) {
                float d = st->cepstral_mem[i][k] - st->cepstral_mem[j][k];
                dist += d * d;
            }
            if (j != i) mindist = MINF(mindist, dist);
        }
        spec_variability += mindist;
    }
    features[NB_BANDS + 3 * NB_DELTA_CEPS + 1] = spec_variability / CEPS_MEM - 2.1;
    return 0;
}

static void interp_band_gain(float *g, const float *bandE)
{
    memset(g, 0, sizeof(*g) * FREQ_SIZE);
    for (int i = 0; i < NB_BANDS - 1; i++) {
        const int band_size = (eband5ms[i + 1] - eband5ms[i]) << FRAME_SIZE_SHIFT;
        for (int j = 0; j < band_size; j++) {
            float frac = (float) j / band_size;
            g[(eband5ms[i] << FRAME_SIZE_SHIFT) + j] = (1.f - frac) * bandE[i] + frac * bandE[i + 1];
        }
    }
}

static float clipf(float v, float lo, float hi) { return v < lo ? lo : v > hi ? hi : v; }

static void pitch_filter(cpx *X, const cpx *P, const float *Ex, const float *Ep, const float *Exp, const float *g)
{
    float newE[NB_BANDS], r[NB_BANDS], norm[NB_BANDS], rf[FREQ_SIZE] = { 0 }, normf[FREQ_SIZE] = { 0 };
    for (int i = 0; i < NB_BANDS; i++) {
        if (Exp[i] > g[i]) r[i] = 1;
        else r[i] = SQUARE(Exp[i]) * (1 - SQUARE(g[i])) / (.001 + SQUARE(g[i]) * (1 - SQUARE(Exp[i])));
        r[i] = sqrtf(clipf(r[i], 0, 1));
        r[i] *= sqrtf(Ex[i] / (1e-8 + Ep[i]));
    }
    interp_band_gain(rf, r);
    for (int i = 0; i < FREQ_SIZE; i++) { X[i].re += rf[i] * P[i].re; X[i].im += rf[i] * P[i].im; }
    compute_band_energy(newE, X);
    for (int i = 0; i < NB_BANDS; i++) norm[i] = sqrtf(Ex[i] / (1e-8 + newE[i]));
    interp_band_gain(normf, norm);
    for (int i = 0; i < FREQ_SIZE; i++) { X[i].re *= normf[i]; X[i].im *= normf[i]; }
}

static const float tansig_table[201] = {
    0.000000f, 0.039979f, 0.079830f, 0.119427f, 0.158649f, 0.197375f, 0.235496f, 0.272905f, 0.309507f, 0.345214f,
    0.379949f, 0.413644f, 0.446244f, 0.477700f, 0.507977f, 0.537050f, 0.564900f, 0.591519f, 0.616909f, 0.641077f,
    0.664037f, 0.685809f, 0.706419f, 0.725897f, 0.744277f, 0.761594f, 0.777888f, 0.793199f, 0.807569f, 0.821040f,
    0.833655f, 0.845456f, 0.856485f, 0.866784f, 0.876393f, 0.885352f, 0.893698f, 0.901468f, 0.908698f, 0.915420f,
    0.921669f, 0.927473f, 0.932862f, 0.937863f, 0.942503f, 0.946806f, 0.950795f, 0.954492f, 0.957917f, 0.961090f,
    0.964028f, 0.966747f, 0.969265f, 0.971594f, 0.973749f, 0.975743f, 0.977587f, 0.979293f, 0.980869f, 0.982327f,
    0.983675f, 0.984921f, 0.986072f, 0.987136f, 0.988119f, 0.989027f, 0.989867f, 0.990642f, 0.991359f, 0.992020f,
    0.992631f, 0.993196f, 0.993718f, 0.994199f, 0.994644f, 0.995055f, 0.995434f, 0.995784f, 0.996108f, 0.996407f,
    0.996682f, 0.996937f, 0.997172f, 0.997389f, 0.997590f, 0.997775f, 0.997946f, 0.998104f, 0.998249f, 0.998384f,
    0.998508f, 0.998623f, 0.998728f, 0.998826f, 0.998916f, 0.999000f, 0.999076f, 0.999147f, 0.999213f, 0.999273f,
    0.999329f, 0.999381f, 0.999428f, 0.999472f, 0.999513f, 0.999550f, 0.999585f, 0.999617f, 0.999646f, 0.999673f,
    0.999699f, 0.999722f, 0.999743f, 0.999763f, 0.999781f, 0.999798f, 0.999813f, 0.999828f, 0.999841f, 0.999853f,
    0.999865f, 0.999875f, 0.999885f, 0.999893f, 0.999902f, 0.999909f, 0.999916f, 0.999923f, 0.999929f, 0.999934f,
    0.999939f, 0.999944f, 0.999948f, 0.999952f, 0.999956f, 0.999959f, 0.999962f, 0.999965f, 0.999968f, 0.999970f,
    0.999973f, 0.999975f, 0.999977f, 0.999978f, 0.999980f, 0.999982f, 0.999983f, 0.999984f, 0.999986f, 0.999987f,
    0.999988f, 0.999989f, 0.999990f, 0.999990f, 0.999991f, 0.999992f, 0.999992f, 0.999993f, 0.999994f, 0.999994f,
    0.999994f, 0.999995f, 0.999995f, 0.999996f, 0.999996f, 0.999996f, 0.999997f, 0.999997f, 0.999997f, 0.999997f,
    0.999997f, 0.999998f, 0.999998f, 0.999998f, 0.999998f, 0.999998f, 0.999998f, 0.999999f, 0.999999f, 0.999999f,
    0.999999f, 0.999999f, 0.999999f, 0.999999f, 0.999999f, 0.999999f, 0.999999f, 0.999999f, 0.999999f, 0.999999f,
    1.000000f, 1.000000f, 1.000000f, 1.000000f, 1.000000f, 1.000000f, 1.000000f, 1.000000f, 1.000000f, 1.000000f,
    1.000000f,
};

static float tansig_approx(float x)
{
    float y, dy, sign = 1;
    int i;
    if (!(x < 8)) return 1;
    if (!(x > -8)) return -1;
    if (isnan(x)) return 0;
    if (x < 0) { x = -x; sign = -1; }
    i = (int) floor(.5f + 25 * x);
    x -= .04f * i;
    y = tansig_table[i];
    dy = 1 - y * y;
    y = y + x * dy * (1 - y * x);
    return sign * y;
}

static float sigmoid_approx(float x) { return .5f + .5f * tansig_approx(.5f * x); }

static float activate(int activation, float v)
{
    if (activation == ACTIVATION_SIGMOID) return sigmoid_approx(v);
    if (activation == ACTIVATION_RELU) return MAXF(0, v);
    return tansig_approx(v);
}

static void compute_dense(const DenseLayer *layer, float *output, const float *input)
{
    const int N = layer->nb_neurons, M = layer->nb_inputs;
    for (int i = 0; i < N; i++) {
        float sum = layer->bias[i];
        for (int j = 0; j < M; j++) sum += layer->input_weights[j * N + i] * input[j];
        output[i] = activate(layer->activation, WEIGHTS_SCALE * sum);
    }
}

/* Weight rows are padded to multiples of 4 with zeros; only the real M and N terms are summed. */
static void compute_gru(const GRULayer *gru, float *state, const float *input)
{
    float z[MAX_NEURONS] = { 0 }, r[MAX_NEURONS] = { 0 }, h[MAX_NEURONS] = { 0 };
    const int M = gru->nb_inputs, N = gru->nb_neurons, AN = ALIGN4(N), AM = ALIGN4(M);
    const int stride = 3 * AN, istride = 3 * AM;
    for (int i = 0; i < N; i++) {
        float sum = gru->bias[i] + dot(gru->input_weights + i * istride, input, M)
                  + dot(gru->recurrent_weights + i * stride, state, N);
        z[i] = sigmoid_approx(WEIGHTS_SCALE * sum);
    }
    for (int i = 0; i < N; i++) {
        float sum = gru->bias[N + i] + dot(gru->input_weights + AM + i * istride, input, M)
                  + dot(gru->recurrent_weights + AN + i * stride, state, N);
        r[i] = sigmoid_approx(WEIGHTS_SCALE * sum);
    }
    for (int i = 0; i < N; i++) {
        float sum = gru->bias[2 * N + i] + dot(gru->input_weights + 2 * AM + i * istride, input, M);
        for (int j = 0; j < N; j++) sum += gru->recurrent_weights[2 * AN + i * stride + j] * state[j] * r[j];
        h[i] = z[i] * state[i] + (1.f - z[i]) * activate(gru->activation, WEIGHTS_SCALE * sum);
    }
    memcpy(state, h, N * sizeof(float));
}

static void compute_rnn(const RNNModel *m, DenoiseState *st, float *gains, float *vad, const float *input)
{
    float dense_out[MAX_NEURONS] = { 0 }, noise_input[MAX_NEURONS * 3] = { 0 }, denoise_input[MAX_NEURONS * 3] = { 0 };
    const int nd = m->input_dense.nb_neurons, nv = m->vad_gru.nb_neurons, nn = m->noise_gru.nb_neurons;
    compute_dense(&m->input_dense, dense_out, input);
    compute_gru(&m->vad_gru, st->vad_gru_state, dense_out);
    compute_dense(&m->vad_output, vad, st->vad_gru_state);
    memcpy(noise_input, dense_out, nd * sizeof(float));
    memcpy(noise_input + nd, st->vad_gru_state, nv * sizeof(float));
    memcpy(noise_input + nd + nv, input, NB_FEATURES * sizeof(float));
    compute_gru(&m->noise_gru, st->noise_gru_state, noise_input);
    memcpy(denoise_input, st->vad_gru_state, nv * sizeof(float));
    memcpy(denoise_input + nv, st->noise_gru_state, nn * sizeof(float));
    memcpy(denoise_input + nv + nn, input, NB_FEATURES * sizeof(float));
    compute_gru(&m->denoise_gru, st->denoise_gru_state, denoise_input);
    compute_dense(&m->denoise_output, gains, st->denoise_gru_state);
}

static void rnnoise_channel(const StudioVoice *s, DenoiseState *st, float *out, const float *in)
{
    static const float a_hp[2] = { -1.99599, 0.99600 };
    static const float b_hp[2] = { -2, 1 };
    cpx X[FREQ_SIZE], P[WINDOW_SIZE];
    float x[FRAME_SIZE], Ex[NB_BANDS], Ep[NB_BANDS], Exp[NB_BANDS], features[NB_FEATURES];
    float g[NB_BANDS], gf[FREQ_SIZE], vad_prob = 0;
    memset(P, 0, sizeof(P)); memset(features, 0, sizeof(features)); memset(g, 0, sizeof(g));

    biquad(x, st->mem_hp_x, in, b_hp, a_hp, FRAME_SIZE);
    if (!compute_frame_features(s, st, X, P, Ex, Ep, Exp, features, x)) {
        compute_rnn(&s->model, st, g, &vad_prob, features);
        pitch_filter(X, P, Ex, Ep, Exp, g);
        for (int i = 0; i < NB_BANDS; i++) {
            g[i] = MAXF(g[i], .6f * st->lastg[i]);
            st->lastg[i] = g[i];
        }
        interp_band_gain(gf, g);
        for (int i = 0; i < FREQ_SIZE; i++) { X[i].re *= gf[i]; X[i].im *= gf[i]; }
    }
    frame_synthesis(s, st, out, X);
    memcpy(st->history, in, FRAME_SIZE * sizeof(float));
}

/* ---- public API --------------------------------------------------------------------------- */

void studio_voice_free(StudioVoice *s)
{
    if (!s) return;
    free_model(&s->model);
    free(s->st);
    free(s);
}

StudioVoice *studio_voice_create(const char *model_path, int channels, float mix)
{
    StudioVoice *s;
    if (channels < 1 || channels > 2 || !(mix >= -1.f && mix <= 1.f)) return NULL;
    s = calloc(1, sizeof(StudioVoice));
    if (!s) return NULL;
    s->st = calloc((size_t) channels, sizeof(DenoiseState));
    if (!s->st || !load_model(&s->model, model_path)) { studio_voice_free(s); return NULL; }
    s->channels = channels;
    s->mix = mix;
    for (int i = 0; i < FRAME_SIZE; i++) {
        s->window[i] = sin(.5 * M_PI * sin(.5 * M_PI * (i + .5) / FRAME_SIZE) * sin(.5 * M_PI * (i + .5) / FRAME_SIZE));
        s->window[WINDOW_SIZE - 1 - i] = s->window[i];
    }
    for (int i = 0; i < NB_BANDS; i++)
        for (int j = 0; j < NB_BANDS; j++) {
            s->dct_table[j][i] = cosf((i + .5f) * j * M_PI / NB_BANDS);
            if (j == 0) s->dct_table[j][i] *= sqrtf(.5);
        }
    for (int i = 0; i < WINDOW_SIZE; i++) {
        double phase = -2 * M_PI * i / WINDOW_SIZE;
        s->twiddle[i].re = (float) cos(phase);
        s->twiddle[i].im = (float) sin(phase);
        s->itwiddle[i].re = s->twiddle[i].re;
        s->itwiddle[i].im = -s->twiddle[i].im;
    }
    return s;
}

/* In place, interleaved; `frames` must be a multiple of 480. Returns 0 on success. */
int studio_voice_process(StudioVoice *s, float *samples, int frames)
{
    float in[FRAME_SIZE], out[FRAME_SIZE];
    if (!s || frames < 0 || frames % FRAME_SIZE) return -1;
    for (int f = 0; f < frames; f += FRAME_SIZE) {
        float *block = samples + (size_t) f * s->channels;
        for (int ch = 0; ch < s->channels; ch++) {
            for (int i = 0; i < FRAME_SIZE; i++) in[i] = block[i * s->channels + ch];
            rnnoise_channel(s, &s->st[ch], out, in);
            for (int i = 0; i < FRAME_SIZE; i++) block[i * s->channels + ch] = out[i];
        }
    }
    return 0;
}

#ifdef STUDIO_VOICE_CLI
/* Bench tool: studio_voice_cli model channels mix in.f32 out.f32 (raw interleaved float, 48 kHz). */
int main(int argc, char **argv)
{
    FILE *in, *out;
    float buf[FRAME_SIZE * 2];
    StudioVoice *s;
    int channels;
    if (argc != 6) { fprintf(stderr, "usage: model channels mix in.f32 out.f32\n"); return 2; }
    channels = atoi(argv[2]);
    s = studio_voice_create(argv[1], channels, (float) atof(argv[3]));
    if (!s) { fprintf(stderr, "cannot load model\n"); return 1; }
    in = fopen(argv[4], "rb");
    out = fopen(argv[5], "wb");
    if (!in || !out) return 1;
    while (fread(buf, sizeof(float) * channels, FRAME_SIZE, in) == FRAME_SIZE) {
        studio_voice_process(s, buf, FRAME_SIZE);
        fwrite(buf, sizeof(float) * channels, FRAME_SIZE, out);
    }
    fclose(in); fclose(out);
    studio_voice_free(s);
    return 0;
}
#endif
