package com.playmusic.app.truyen;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;
import java.nio.FloatBuffer;
import java.nio.LongBuffer;
import java.util.HashMap;
import java.util.Map;

/**
 * Chạy giọng Piper (file .onnx) bằng onnxruntime của Android, nhiều luồng, ngoài trang web.
 * Trang vẫn tự tách âm (ra dãy số), chỉ gửi dãy số sang đây và nhận lại tiếng.
 */
public class PiperEngine {
    private OrtEnvironment env;
    private OrtSession sess;
    private String openPath;
    private boolean hasSid;

    public synchronized void open(String path, int threads) throws Exception {
        if (sess != null && path.equals(openPath)) return;
        close();
        if (env == null) env = OrtEnvironment.getEnvironment();
        /* Lần đầu: tối ưu giọng rồi lưu bản đã tối ưu cạnh file giọng. Các lần mở sau mở thẳng bản đó, bỏ qua bước tối ưu (nhanh hơn). */
        java.io.File src = new java.io.File(path), opt = new java.io.File(path + ".opt");
        if (opt.exists() && opt.length() > 0 && opt.lastModified() >= src.lastModified()) {
            try {
                OrtSession.SessionOptions o = new OrtSession.SessionOptions();
                o.setIntraOpNumThreads(Math.max(1, threads));
                o.setInterOpNumThreads(1);
                o.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.NO_OPT);
                sess = env.createSession(opt.getPath(), o);
            } catch (Throwable e) {
                sess = null;
                opt.delete();
                try { new java.io.File(path + ".noopt").createNewFile(); } catch (Throwable ignored) {}
            }
        }
        if (sess == null) {
            OrtSession.SessionOptions o = new OrtSession.SessionOptions();
            o.setIntraOpNumThreads(Math.max(1, threads));
            o.setInterOpNumThreads(1);
            o.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT);
            java.io.File tmp = new java.io.File(path + ".opt.tmp");
            tmp.delete();
            if (!new java.io.File(path + ".noopt").exists()) {
                try { o.setOptimizedModelFilePath(tmp.getPath()); } catch (Throwable ignored) {}
            }
            sess = env.createSession(path, o);
            if (tmp.exists() && tmp.length() > 0) { opt.delete(); if (!tmp.renameTo(opt)) tmp.delete(); }
            else tmp.delete();
        }
        hasSid = sess.getInputNames().contains("sid");
        openPath = path;
    }

    public synchronized boolean isOpen(String path) {
        return sess != null && path.equals(openPath);
    }

    public synchronized void closeIf(String path) {
        if (path.equals(openPath)) close();
    }

    public synchronized void close() {
        if (sess != null) {
            try { sess.close(); } catch (Exception ignored) {}
        }
        sess = null;
        openPath = null;
    }

    /** Trả về tiếng dạng số 16 bit. */
    public synchronized short[] run(long[] ids, float noise, float length, float noiseW, long sid) throws Exception {
        if (sess == null) throw new IllegalStateException("chưa mở giọng");
        Map<String, OnnxTensor> in = new HashMap<>();
        try {
            in.put("input", OnnxTensor.createTensor(env, LongBuffer.wrap(ids), new long[] { 1, ids.length }));
            in.put("input_lengths", OnnxTensor.createTensor(env, LongBuffer.wrap(new long[] { ids.length }), new long[] { 1 }));
            in.put("scales", OnnxTensor.createTensor(env, FloatBuffer.wrap(new float[] { noise, length, noiseW }), new long[] { 3 }));
            if (hasSid) in.put("sid", OnnxTensor.createTensor(env, LongBuffer.wrap(new long[] { sid }), new long[] { 1 }));
            try (OrtSession.Result r = sess.run(in)) {
                OnnxTensor t = (OnnxTensor) r.get(0);
                FloatBuffer fb = t.getFloatBuffer();
                int n = fb.remaining();
                short[] pcm = new short[n];
                for (int i = 0; i < n; i++) {
                    float v = fb.get(i);
                    if (v > 1f) v = 1f; else if (v < -1f) v = -1f;
                    pcm[i] = (short) Math.round(v * 32767f);
                }
                return pcm;
            }
        } finally {
            for (OnnxTensor t : in.values()) t.close();
        }
    }
}
