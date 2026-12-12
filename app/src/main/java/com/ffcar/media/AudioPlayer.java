package com.ffcar.media;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.util.Log;

/**
 * 棒子送下来的 PCM（S16LE）直接灌进 AudioTrack；直连模式下 RTP 解出来的 PCM 也走这里。
 * 电话、导航、Siri、音乐各是一条流，这里共用一个 track，采样率/声道变了就重建。
 */
public class AudioPlayer {

    private static final String TAG = "FFCar/Audio";

    private AudioTrack track;
    private int sampleRate = 48000;
    private int channels = 2;

    /** 棒子的 decodeType 表。 */
    public synchronized void configure(int decodeType) {
        int[] fmt = map(decodeType);
        ensure(fmt[0], fmt[1]);
    }

    /** 直连模式用：采样率/声道由 RTP 那边直接给。 */
    public synchronized void writeRaw(byte[] pcm, int rate, int ch) {
        ensure(rate, ch);
        if (track == null) {
            return;
        }
        try {
            track.write(pcm, 0, pcm.length);
        } catch (Exception e) {
            Log.w(TAG, "写音频失败: " + e.getMessage());
        }
    }

    public synchronized void write(byte[] pcm, int decodeType) {
        configure(decodeType);
        if (track == null) {
            return;
        }
        try {
            track.write(pcm, 0, pcm.length);
        } catch (Exception e) {
            Log.w(TAG, "写音频失败: " + e.getMessage());
        }
    }

    private void ensure(int rate, int ch) {
        if (rate <= 0 || ch <= 0) {
            return;
        }
        if (track != null && rate == sampleRate && ch == channels) {
            return;
        }
        release();
        sampleRate = rate;
        channels = ch;
        try {
            int channelMask = ch == 1 ? AudioFormat.CHANNEL_OUT_MONO : AudioFormat.CHANNEL_OUT_STEREO;
            int minBuf = AudioTrack.getMinBufferSize(rate, channelMask, AudioFormat.ENCODING_PCM_16BIT);
            int bufSize = Math.max(minBuf * 2, rate * ch * 2 / 4);
            track = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build())
                    .setAudioFormat(new AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(rate)
                            .setChannelMask(channelMask)
                            .build())
                    .setBufferSizeInBytes(bufSize)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build();
            track.play();
            Log.i(TAG, "音频轨道 " + rate + "Hz " + ch + "ch");
        } catch (Exception e) {
            Log.e(TAG, "建 AudioTrack 失败: " + e.getMessage());
            track = null;
        }
    }

    public synchronized void pause() {
        if (track != null) {
            try {
                track.pause();
            } catch (Exception ignored) {
            }
        }
    }

    public synchronized void resume() {
        if (track != null) {
            try {
                track.play();
            } catch (Exception ignored) {
            }
        }
    }

    public synchronized void release() {
        if (track != null) {
            try {
                track.stop();
            } catch (Exception ignored) {
            }
            try {
                track.release();
            } catch (Exception ignored) {
            }
            track = null;
        }
    }

    private static int[] map(int decodeType) {
        switch (decodeType) {
            case 1:
            case 2:
                return new int[]{44100, 2};
            case 3:
                return new int[]{8000, 1};
            case 4:
                return new int[]{48000, 2};
            case 5:
                return new int[]{16000, 1};
            case 6:
                return new int[]{24000, 1};
            case 7:
                return new int[]{16000, 2};
            default:
                return new int[]{48000, 2};
        }
    }
}
