package com.ffcar.media;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.util.Log;

/**
 * 车机麦克风 -> 棒子。16kHz 单声道 16bit，20ms 一包（640 字节），对应棒子的 decodeType 5。
 * Siri / 通话的上行全靠它。
 */
public class Microphone {

    private static final String TAG = "FFCar/Mic";
    private static final int RATE = 16000;
    private static final int FRAME_BYTES = 640; // 20ms

    public interface Sink {
        void onPcm(byte[] pcm);
    }

    private final Context context;
    private final Sink sink;
    private AudioRecord record;
    private Thread thread;
    private volatile boolean running;

    public Microphone(Context context, Sink sink) {
        this.context = context.getApplicationContext();
        this.sink = sink;
    }

    public boolean hasPermission() {
        return context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    public boolean isRunning() {
        return running;
    }

    public synchronized void start() {
        if (running || !hasPermission()) {
            return;
        }
        try {
            int minBuf = AudioRecord.getMinBufferSize(RATE,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            int size = Math.max(minBuf, FRAME_BYTES * 8);
            record = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, size);
            if (record.getState() != AudioRecord.STATE_INITIALIZED) {
                record.release();
                record = null;
                Log.w(TAG, "AudioRecord 初始化失败");
                return;
            }
            record.startRecording();
            running = true;
            thread = new Thread(() -> {
                byte[] buf = new byte[FRAME_BYTES];
                while (running) {
                    int n = record.read(buf, 0, FRAME_BYTES);
                    if (n > 0 && sink != null) {
                        if (n == FRAME_BYTES) {
                            sink.onPcm(buf.clone());
                        } else {
                            byte[] part = new byte[n];
                            System.arraycopy(buf, 0, part, 0, n);
                            sink.onPcm(part);
                        }
                    }
                }
            }, "ffcar-mic");
            thread.start();
            Log.i(TAG, "麦克风开");
        } catch (Exception e) {
            Log.e(TAG, "麦克风启动失败: " + e.getMessage());
        }
    }

    public synchronized void stop() {
        running = false;
        if (thread != null) {
            thread.interrupt();
            thread = null;
        }
        if (record != null) {
            try {
                record.stop();
            } catch (Exception ignored) {
            }
            try {
                record.release();
            } catch (Exception ignored) {
            }
            record = null;
        }
        Log.i(TAG, "麦克风关");
    }
}
