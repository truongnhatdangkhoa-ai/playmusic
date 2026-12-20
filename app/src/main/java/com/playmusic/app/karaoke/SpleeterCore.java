package com.playmusic.app.karaoke;

/**
 * Tách giọng hát bằng mô hình Spleeter 2 phần (giọng / nhạc nền), cùng cách xử lý với sherpa-onnx:
 * STFT 4096 điểm, bước 1024, cửa sổ Hann; mô hình nhận biên độ 1024 dải tần đầu cho từng khối 512 khung,
 * trả về phổ ước lượng; dựng mặt nạ mềm rồi biến đổi ngược. Xử lý theo từng khối để tiết kiệm bộ nhớ.
 */
public final class SpleeterCore {
    /** true: mặt nạ mũ 4 (lọc giọng mạnh hơn, đổi lại nhạc nền có thể hơi "khô"); false: mũ 2 như Spleeter gốc */
    public static volatile boolean strong = true;

    /** Chạy mô hình: x có dạng [2][512][1024] (đã trải phẳng), trả về cùng dạng. */
    public interface Model { float[] run(boolean vocals, float[] x) throws Exception; }
    public interface Progress { void onProgress(int done, int total); }
    public interface Cancel { boolean isCancelled(); }

    static final int NFFT = 4096, HOP = 1024, HALF = NFFT / 2 + 1, BINS = 1024, CHUNK = 512, LEAD = NFFT - HOP;
    private final float[] win = new float[NFFT];
    private final Fft fft = new Fft(NFFT);

    public SpleeterCore() {
        for (int i = 0; i < NFFT; i++) win[i] = (float) (0.5 - 0.5 * Math.cos(2 * Math.PI * i / NFFT)); // Hann tuần hoàn
    }

    /**
     * Trả về nhạc nền (không lời) dạng 16-bit xen kẽ trái/phải, cùng độ dài với đầu vào.
     * Đầu vào: hai kênh 16-bit, tần số lấy mẫu 44100 Hz.
     */
    public short[] accompaniment(short[] left, short[] right, Model model, Progress progress, Cancel cancel) throws Exception {
        final int n = left.length;
        final int frames = (n + HOP - 1) / HOP + 3;   // khung lùi LEAD mẫu: mọi mẫu được đúng 4 khung phủ
        final int chunks = (frames + CHUNK - 1) / CHUNK;
        final short[] out = new short[2 * n];
        float[] carryL = new float[LEAD], carryR = new float[LEAD];
        final float[] re = new float[NFFT], im = new float[NFFT];
        final float[] x = new float[2 * CHUNK * BINS];
        final float norm = 1f / 1.5f;                  // tổng bình phương cửa sổ Hann ở bước 1/4

        for (int k = 0; k < chunks; k++) {
            if (cancel != null && cancel.isCancelled()) throw new InterruptedException("cancelled");
            final int f0 = k * CHUNK, nf = Math.min(frames, f0 + CHUNK) - f0;
            final int p0 = f0 * HOP - LEAD;            // vị trí mẫu đầu vùng của khối này
            final float[] specL = new float[nf * HALF * 2], specR = new float[nf * HALF * 2];
            java.util.Arrays.fill(x, 0f);
            // ---- STFT: gộp hai kênh thực thành một FFT phức ----
            for (int t = 0; t < nf; t++) {
                final int s = p0 + t * HOP;
                for (int i = 0; i < NFFT; i++) {
                    final int p = s + i;
                    if (p >= 0 && p < n) {
                        re[i] = left[p] / 32768f * win[i];
                        im[i] = right[p] / 32768f * win[i];
                    } else { re[i] = 0f; im[i] = 0f; }
                }
                fft.transform(re, im, false);
                final int base = t * HALF * 2;
                for (int b = 0; b < HALF; b++) {
                    final int nb = (NFFT - b) & (NFFT - 1);
                    final float lr = (re[b] + re[nb]) * 0.5f, li = (im[b] - im[nb]) * 0.5f;
                    final float rr = (im[b] + im[nb]) * 0.5f, ri = -(re[b] - re[nb]) * 0.5f;
                    specL[base + 2 * b] = lr; specL[base + 2 * b + 1] = li;
                    specR[base + 2 * b] = rr; specR[base + 2 * b + 1] = ri;
                    if (b < BINS) {
                        x[t * BINS + b] = (float) Math.sqrt(lr * lr + li * li);
                        x[CHUNK * BINS + t * BINS + b] = (float) Math.sqrt(rr * rr + ri * ri);
                    }
                }
            }
            // ---- mô hình ----
            final float[] v = model.run(true, x);
            final float[] a = model.run(false, x);
            // ---- mặt nạ + biến đổi ngược + chồng khung ----
            final int regionLen = nf * HOP + LEAD;
            final float[] accL = new float[regionLen], accR = new float[regionLen];
            System.arraycopy(carryL, 0, accL, 0, LEAD);
            System.arraycopy(carryR, 0, accR, 0, LEAD);
            for (int t = 0; t < nf; t++) {
                final int base = t * HALF * 2;
                float mL = 0f, mR = 0f;
                for (int b = 0; b < HALF; b++) {
                    if (b < BINS) {
                        final int iL = t * BINS + b, iR = CHUNK * BINS + t * BINS + b;
                        float vl = v[iL] * v[iL], al = a[iL] * a[iL];
                        float vr = v[iR] * v[iR], ar = a[iR] * a[iR];
                        if (strong) { vl *= vl; al *= al; vr *= vr; ar *= ar; }   // mặt nạ mũ 4: lọc giọng triệt để hơn
                        mL = (al + 5e-11f) / (vl + al + 1e-10f);
                        mR = (ar + 5e-11f) / (vr + ar + 1e-10f);
                    } // dải trên 11 kHz: giữ mặt nạ của dải 1024 (nhạc nền giữ được âm cao)
                    final float alr = mL * specL[base + 2 * b], ali = mL * specL[base + 2 * b + 1];
                    final float arr = mR * specR[base + 2 * b], ari = mR * specR[base + 2 * b + 1];
                    // Z = A_L + i·A_R, và phần đối xứng liên hợp
                    re[b] = alr - ari; im[b] = ali + arr;
                    if (b > 0 && b < NFFT / 2) {
                        re[NFFT - b] = alr + ari; im[NFFT - b] = -ali + arr;
                    }
                }
                fft.transform(re, im, true);
                final int off = t * HOP;
                for (int i = 0; i < NFFT; i++) {
                    accL[off + i] += re[i] * win[i];
                    accR[off + i] += im[i] * win[i];
                }
            }
            // ---- ghi phần đã hoàn chỉnh, giữ đuôi chồng sang khối sau ----
            final int done = nf * HOP;
            for (int j = 0; j < done; j++) {
                final int p = p0 + j;
                if (p < 0 || p >= n) continue;
                out[2 * p] = clamp(accL[j] * norm);
                out[2 * p + 1] = clamp(accR[j] * norm);
            }
            System.arraycopy(accL, done, carryL, 0, LEAD);
            System.arraycopy(accR, done, carryR, 0, LEAD);
            if (progress != null) progress.onProgress(k + 1, chunks);
        }
        return out;
    }

    private static short clamp(float v) {
        int s = Math.round(v * 32767f);
        if (s > 32767) s = 32767; else if (s < -32768) s = -32768;
        return (short) s;
    }

    /** FFT phức cơ số 2, tại chỗ. */
    static final class Fft {
        private final int n;
        private final float[] cos, sin;
        private final int[] rev;
        Fft(int n) {
            this.n = n;
            cos = new float[n / 2]; sin = new float[n / 2];
            for (int i = 0; i < n / 2; i++) {
                cos[i] = (float) Math.cos(2 * Math.PI * i / n);
                sin[i] = (float) Math.sin(2 * Math.PI * i / n);
            }
            rev = new int[n];
            int bits = Integer.numberOfTrailingZeros(n);
            for (int i = 0; i < n; i++) rev[i] = Integer.reverse(i) >>> (32 - bits);
        }
        void transform(float[] re, float[] im, boolean inverse) {
            for (int i = 0; i < n; i++) {
                int j = rev[i];
                if (j > i) {
                    float t = re[i]; re[i] = re[j]; re[j] = t;
                    t = im[i]; im[i] = im[j]; im[j] = t;
                }
            }
            for (int size = 2; size <= n; size <<= 1) {
                int half = size >> 1, step = n / size;
                for (int i = 0; i < n; i += size) {
                    for (int j = 0, k = 0; j < half; j++, k += step) {
                        float wr = cos[k], wi = inverse ? sin[k] : -sin[k];
                        int a = i + j, b = a + half;
                        float tr = re[b] * wr - im[b] * wi;
                        float ti = re[b] * wi + im[b] * wr;
                        re[b] = re[a] - tr; im[b] = im[a] - ti;
                        re[a] += tr; im[a] += ti;
                    }
                }
            }
            if (inverse) {
                float s = 1f / n;
                for (int i = 0; i < n; i++) { re[i] *= s; im[i] *= s; }
            }
        }
    }
}
