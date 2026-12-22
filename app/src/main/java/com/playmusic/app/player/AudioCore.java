package com.playmusic.app.player;

/** Phần tính toán âm thanh thuần (không phụ thuộc Android) để kiểm tra được trên máy tính. */
public final class AudioCore {
    private AudioCore() {}

    /** Chặn đỉnh: không cho tín hiệu vượt ngưỡng, nhả ra từ từ để không nghe thấy "bơm". */
    public static final class Limiter {
        private static final float CEIL = 32000f;
        private final float release;
        private float g = 1f;
        public Limiter(int rate) { release = (float) (1 - Math.exp(-1.0 / (0.2 * rate))); }
        /** Hệ số nhân cho khung có đỉnh peak (trị tuyệt đối lớn nhất của các kênh). */
        public float gain(float peak) {
            g += (1f - g) * release;
            if (peak * g > CEIL) g = CEIL / peak;
            return g;
        }
    }

    /**
     * Cân bằng âm lượng: đo độ to trung bình ~10 giây gần nhất (bỏ đoạn im lặng, bớt âm trầm khi đo)
     * rồi chỉnh dần về một mức chung.
     */
    public static final class Leveler {
        static final double TARGET_DB = -17, MAX_UP = 8, MAX_DOWN = -10, GATE_DB = -50;
        private final int rate, channels, block;
        private final Limiter limiter;
        private final float hpA;
        private float hpLow;
        private double sum, avg;
        private int n, count;
        private float gainDb = 0, target = 0, gain = 1;

        public Leveler(int rate, int channels) {
            this.rate = rate; this.channels = channels; this.block = rate / 10;
            limiter = new Limiter(rate);
            hpA = (float) (1 - Math.exp(-2 * Math.PI * 120 / rate));
        }

        /** Sang bài khác hoặc tua: giữ mức hiện tại nhưng đo lại nhanh */
        public void restart() { count = Math.min(count, 5); sum = 0; n = 0; }

        public float currentGainDb() { return gainDb; }

        /** Xử lý tại chỗ một khung (mỗi phần tử là một kênh). */
        public void frame(float[] f) {
            float mid = 0, peak = 0;
            for (int c = 0; c < channels; c++) { mid += f[c]; peak = Math.max(peak, Math.abs(f[c])); }
            mid /= channels;
            hpLow += hpA * (mid - hpLow);
            final float h = (mid - hpLow) / 32768f;
            sum += h * h;
            if (++n >= block) endBlock();
            final float g = gain * limiter.gain(peak * gain);
            for (int c = 0; c < channels; c++) f[c] *= g;
        }

        private void endBlock() {
            final double e = sum / n;
            sum = 0; n = 0;
            if (e > 1e-9 && 10 * Math.log10(e) > GATE_DB) {
                count = Math.min(count + 1, 100);
                avg += (e - avg) / count;
                target = (float) Math.max(MAX_DOWN, Math.min(MAX_UP, TARGET_DB - 10 * Math.log10(avg)));
            }
            // 2 giây đầu chỉnh nhanh, sau đó tối đa 1,5 dB mỗi giây
            final float step = count < 20 ? 1f : 0.15f;
            gainDb += Math.max(-step, Math.min(step, target - gainDb));
            gain = (float) Math.pow(10, gainDb / 20);
        }
    }

    /**
     * Ghép giọng thu (mono) với beat (stereo xen kẽ), cùng 44,1 kHz.
     * voiceStart: khung của beat ứng với mẫu giọng đầu tiên (có thể âm).
     * Kết quả phủ đúng đoạn beat đã thu.
     */
    public static short[] mix(short[] beat, short[] voice, int voiceStart, int userShift,
                              float beatGain, float voiceGain, float echo, int rate) {
        final int from = Math.max(0, voiceStart);
        final int to = (int) Math.min((long) beat.length / 2, (long) voiceStart + voice.length);
        final int len = Math.max(0, to - from);
        final short[] out = new short[len * 2];
        final Limiter lim = new Limiter(rate);
        final int d = Math.max(1, rate * 170 / 1000);
        final float[] line = new float[d];
        int p = 0;
        for (int i = 0; i < len; i++) {
            final int vi = from + i - voiceStart - userShift;
            final float dry = vi >= 0 && vi < voice.length ? voice[vi] : 0f;
            final float wet = line[p];
            line[p] = dry + wet * 0.35f;
            if (++p == d) p = 0;
            final float v = voiceGain * (dry + echo * wet);
            final int b = (from + i) * 2;
            float l = beat[b] * beatGain + v, r = beat[b + 1] * beatGain + v;
            final float g = lim.gain(Math.max(Math.abs(l), Math.abs(r)));
            out[2 * i] = clip(l * g);
            out[2 * i + 1] = clip(r * g);
        }
        return out;
    }

    /** Mức khuếch đại gợi ý để giọng đạt độ to vừa phải khi ghép. */
    public static float suggestVoiceGain(short[] voice, int rate) {
        final int block = rate / 10;
        double s = 0; int c = 0;
        for (int i = 0; i + block <= voice.length; i += block) {
            double e = 0;
            for (int j = 0; j < block; j++) { final double x = voice[i + j] / 32768.0; e += x * x; }
            e /= block;
            if (e > 1e-5) { s += e; c++; }   // chỉ tính lúc đang hát (> -50 dB)
        }
        if (c == 0) return 1f;
        final double db = 10 * Math.log10(s / c);
        return (float) Math.pow(10, Math.max(-6, Math.min(24, -16 - db)) / 20);
    }

    public static short clip(float v) {
        return (short) Math.max(-32768, Math.min(32767, Math.round(v)));
    }
}
