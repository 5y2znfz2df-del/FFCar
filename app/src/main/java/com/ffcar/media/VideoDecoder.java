package com.ffcar.media;

import android.media.MediaCodec;
import android.media.MediaFormat;
import android.util.Log;
import android.view.Surface;

import java.nio.ByteBuffer;

/**
 * 棒子推过来的 H.264 裸流 -> MediaCodec -> Surface。
 *
 * 流里带内嵌 SPS/PPS（每个 IDR 前都有），所以第一帧到达时把 SPS/PPS 抽出来当 csd 用，
 * 这样解码器不需要额外配置就能开工。
 */
public class VideoDecoder {

    private static final String TAG = "FFCar/Video";
    private static final String MIME = "video/avc";

    private MediaCodec codec;
    private Surface surface;
    private int width;
    private int height;
    private int fps = 30;
    private long ptsUs;
    private byte[] sps;
    private byte[] pps;
    private boolean started;
    private boolean released;

    public void setSurface(Surface s) {
        this.surface = s;
    }

    public void setVideoSize(int w, int h) {
        this.width = w;
        this.height = h;
    }

    public void setFps(int f) {
        this.fps = f <= 0 ? 30 : f;
    }

    public boolean isStarted() {
        return started;
    }

    public synchronized void feed(byte[] data) {
        if (released || surface == null || data == null || data.length < 8) {
            return;
        }
        byte[] annexB = normalizeAnnexB(data);
        if (!started) {
            scanParameterSets(annexB);
            if (!start()) {
                return;
            }
        }
        try {
            pump(annexB);
        } catch (IllegalStateException e) {
            Log.w(TAG, "解码器异常，重建: " + e.getMessage());
            release();
            scanParameterSets(annexB);
            if (start()) {
                try {
                    pump(annexB);
                } catch (Exception ignored) {
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "送帧失败: " + e.getMessage());
        }
    }

    private void pump(byte[] annexB) {
        int inIndex = codec.dequeueInputBuffer(10000);
        if (inIndex >= 0) {
            ByteBuffer in = codec.getInputBuffer(inIndex);
            if (in != null) {
                in.clear();
                in.put(annexB);
                codec.queueInputBuffer(inIndex, 0, annexB.length, ptsUs, 0);
                ptsUs += 1000000L / fps;
            }
        }
        drain();
    }

    private void drain() {
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        while (true) {
            int outIndex = codec.dequeueOutputBuffer(info, 0);
            if (outIndex >= 0) {
                boolean render = info.size > 0;
                codec.releaseOutputBuffer(outIndex, render);
            } else if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                try {
                    MediaFormat fmt = codec.getOutputFormat();
                    Log.i(TAG, "输出格式 " + fmt);
                    if (fmt.containsKey(MediaFormat.KEY_WIDTH)) {
                        width = fmt.getInteger(MediaFormat.KEY_WIDTH);
                        height = fmt.getInteger(MediaFormat.KEY_HEIGHT);
                    }
                } catch (Exception ignored) {
                }
            } else {
                return;
            }
        }
    }

    private boolean start() {
        try {
            MediaFormat format = MediaFormat.createVideoFormat(MIME, Math.max(width, 16), Math.max(height, 16));
            format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 4 * 1024 * 1024);
            format.setInteger(MediaFormat.KEY_FRAME_RATE, fps);
            if (sps != null && pps != null) {
                format.setByteBuffer("csd-0", ByteBuffer.wrap(sps));
                format.setByteBuffer("csd-1", ByteBuffer.wrap(pps));
            }
            codec = MediaCodec.createDecoderByType(MIME);
            codec.configure(format, surface, null, 0);
            codec.start();
            started = true;
            Log.i(TAG, "解码器启动 " + width + "x" + height + "@" + fps);
            return true;
        } catch (Exception e) {
            Log.e(TAG, "解码器启动失败: " + e.getMessage());
            release();
            return false;
        }
    }

    /** 扫描 Annex-B 里的 SPS(7) / PPS(8)。 */
    private void scanParameterSets(byte[] buf) {
        int i = 0;
        while (i + 4 < buf.length) {
            int nalStart = -1;
            if (buf[i] == 0 && buf[i + 1] == 0 && buf[i + 2] == 1) {
                nalStart = i + 3;
            } else if (buf[i] == 0 && buf[i + 1] == 0 && buf[i + 2] == 0 && buf[i + 3] == 1) {
                nalStart = i + 4;
            }
            if (nalStart < 0) {
                i++;
                continue;
            }
            int nalType = buf[nalStart] & 0x1f;
            int next = findNextStartCode(buf, nalStart);
            int end = next < 0 ? buf.length : next;
            if (nalType == 7 && sps == null) {
                sps = slice(buf, i, end);
            } else if (nalType == 8 && pps == null) {
                pps = slice(buf, i, end);
            }
            i = end;
        }
    }

    private static int findNextStartCode(byte[] buf, int from) {
        for (int i = from; i + 3 < buf.length; i++) {
            if (buf[i] == 0 && buf[i + 1] == 0 && buf[i + 2] == 1) {
                return i;
            }
            if (buf[i] == 0 && buf[i + 1] == 0 && buf[i + 2] == 0 && buf[i + 3] == 1) {
                return i;
            }
        }
        return -1;
    }

    private static byte[] slice(byte[] src, int from, int to) {
        int end = Math.min(to, src.length);
        if (end <= from) {
            return new byte[0];
        }
        byte[] out = new byte[end - from];
        System.arraycopy(src, from, out, 0, out.length);
        return out;
    }

    private static byte[] normalizeAnnexB(byte[] data) {
        boolean hasStart = (data.length >= 4 && data[0] == 0 && data[1] == 0 && data[2] == 0 && data[3] == 1)
                || (data.length >= 3 && data[0] == 0 && data[1] == 0 && data[2] == 1);
        if (hasStart) {
            return data;
        }
        byte[] out = new byte[data.length + 4];
        out[2] = 0;
        out[3] = 1;
        System.arraycopy(data, 0, out, 4, data.length);
        return out;
    }

    public synchronized void release() {
        started = false;
        if (codec != null) {
            try {
                codec.stop();
            } catch (Exception ignored) {
            }
            try {
                codec.release();
            } catch (Exception ignored) {
            }
            codec = null;
        }
        ptsUs = 0;
        sps = null;
        pps = null;
    }

    public synchronized void reset() {
        release();
        released = false;
    }

    public void shutdown() {
        released = true;
        release();
    }
}
