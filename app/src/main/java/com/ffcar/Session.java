package com.ffcar;

import android.content.Context;
import android.hardware.usb.UsbDevice;
import android.os.Handler;
import android.os.Looper;
import android.view.Surface;

import com.ffcar.core.DongleConfig;
import com.ffcar.core.DongleDriver;
import com.ffcar.core.Proto;
import com.ffcar.media.AudioPlayer;
import com.ffcar.media.Microphone;
import com.ffcar.media.VideoDecoder;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 一次 CarPlay 会话：USB 传输 + 视频解码 + 音频播放 + 麦克风上行。
 * 上层只管收状态和画面，不管协议。
 */
public class Session implements DongleDriver.Listener, Microphone.Sink {

    public interface Ui {
        void onState(String state);

        void onLog(String line);

        void onVideoSize(int width, int height);

        void onPhoneConnected(String phone);

        void onSessionEnd(String reason);
    }

    private final DongleDriver driver;
    private final VideoDecoder video = new VideoDecoder();
    private final AudioPlayer audio = new AudioPlayer();
    private final Microphone mic;
    private final Ui ui;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService videoWorker = Executors.newSingleThreadExecutor();

    private Surface surface;
    private boolean hasVideo;
    private String phone = "未连接";

    public Session(Context context, Ui ui) {
        this.ui = ui;
        this.driver = new DongleDriver(context, this);
        this.mic = new Microphone(context, this);
    }

    public void attachSurface(Surface s) {
        surface = s;
        video.setSurface(s);
    }

    public void detachSurface() {
        surface = null;
        video.setSurface(null);
        video.shutdown();
    }

    public boolean start(UsbDevice device, DongleConfig cfg) {
        if (!driver.open(device)) {
            return false;
        }
        video.setSurface(surface);
        video.setFps(cfg.fps);
        driver.startSession(cfg);
        ui.onState("已连接棒子，正在启动 CarPlay…");
        return true;
    }

    public void stop() {
        mic.stop();
        driver.close();
        video.shutdown();
        audio.release();
        videoWorker.shutdownNow();
    }

    public boolean isRunning() {
        return driver.isOpen();
    }

    public String getDeviceName() {
        return driver.getDeviceName();
    }

    public void touch(int action, float nx, float ny) {
        driver.sendTouch(action, nx, ny);
    }

    public void command(int cmd) {
        driver.sendCommand(cmd);
        if (cmd == Proto.CMD_MIC) {
            mic.start();
        }
    }

    public void setMicEnabled(boolean on) {
        if (on) {
            mic.start();
        } else {
            mic.stop();
        }
    }

    /* ---------------- DongleDriver.Listener ---------------- */

    @Override
    public void onPacket(int type, byte[] payload) {
        switch (type) {
            case Proto.T_VIDEO:
                handleVideo(payload);
                break;
            case Proto.T_AUDIO:
                handleAudio(payload);
                break;
            case Proto.T_OPEN:
                if (payload != null && payload.length >= 12) {
                    int w = Proto.le32(payload, 0);
                    int h = Proto.le32(payload, 4);
                    if (w > 0 && h > 0) {
                        video.setVideoSize(w, h);
                        ui.onVideoSize(w, h);
                    }
                }
                ui.onState("CarPlay 会话已建立");
                break;
            case Proto.T_PLUGGED:
                if (payload != null && payload.length >= 4) {
                    int phoneType = Proto.le32(payload, 0);
                    phone = phoneName(phoneType);
                    ui.onPhoneConnected(phone);
                    ui.onState("手机已接入：" + phone);
                }
                break;
            case Proto.T_UNPLUGGED:
                phone = "未连接";
                ui.onPhoneConnected(phone);
                ui.onState("手机已断开");
                break;
            case Proto.T_PHASE:
                if (payload != null && payload.length >= 4) {
                    ui.onState("阶段 " + Proto.le32(payload, 0));
                }
                break;
            case Proto.T_COMMAND:
                if (payload != null && payload.length >= 4) {
                    handleCommand(Proto.le32(payload, 0));
                }
                break;
            case Proto.T_MEDIA:
                handleMedia(payload);
                break;
            case Proto.T_SW_VERSION:
                ui.onLog("棒子固件 " + ascii(payload));
                break;
            case Proto.T_BT_NAME:
                ui.onLog("蓝牙名 " + ascii(payload));
                break;
            case Proto.T_WIFI_NAME:
                ui.onLog("Wi-Fi " + ascii(payload));
                break;
            case Proto.T_BOX_SETTINGS:
                break;
            default:
                break;
        }
    }

    private void handleCommand(int cmd) {
        switch (cmd) {
            case Proto.CMD_START_RECORD_AUDIO:
                mic.start();
                ui.onLog("上行音频开");
                break;
            case Proto.CMD_STOP_RECORD_AUDIO:
                mic.stop();
                ui.onLog("上行音频关");
                break;
            default:
                break;
        }
    }

    private void handleVideo(byte[] payload) {
        if (payload == null || payload.length <= 20) {
            return;
        }
        int w = Proto.le32(payload, 0);
        int h = Proto.le32(payload, 4);
        int dataLen = Proto.le32(payload, 12);
        int offset = 20;
        int available = payload.length - offset;
        int n = (dataLen > 0 && dataLen <= available) ? dataLen : available;
        if (w > 0 && h > 0 && (w != lastW || h != lastH)) {
            lastW = w;
            lastH = h;
            video.setVideoSize(w, h);
            main.post(() -> ui.onVideoSize(w, h));
        }
        byte[] frame = new byte[n];
        System.arraycopy(payload, offset, frame, 0, n);
        if (!hasVideo) {
            hasVideo = true;
            main.post(() -> ui.onState("画面已到达"));
        }
        videoWorker.execute(() -> video.feed(frame));
    }

    private int lastW;
    private int lastH;

    private void handleAudio(byte[] payload) {
        if (payload == null || payload.length < 12) {
            return;
        }
        int decodeType = Proto.le32(payload, 0);
        int amount = payload.length - 12;
        if (amount == 1) {
            int cmd = payload[12] & 0xff;
            if (cmd == 1 || cmd == 4 || cmd == 6 || cmd == 8 || cmd == 10 || cmd == 12) {
                audio.resume();
            } else if (cmd == 2 || cmd == 5 || cmd == 7 || cmd == 9 || cmd == 11 || cmd == 13) {
                audio.pause();
            }
            return;
        }
        if (amount <= 0) {
            return;
        }
        byte[] pcm = new byte[amount];
        System.arraycopy(payload, 12, pcm, 0, amount);
        audio.write(pcm, decodeType);
    }

    private void handleMedia(byte[] payload) {
        if (payload == null || payload.length <= 4) {
            return;
        }
        int mediaType = Proto.le32(payload, 0);
        if (mediaType != 1) {
            return;
        }
        try {
            String json = new String(payload, 4, payload.length - 5, "UTF-8");
            String song = jsonField(json, "MediaSongName");
            String artist = jsonField(json, "MediaArtistName");
            if (song != null) {
                ui.onLog("♪ " + song + (artist == null ? "" : " - " + artist));
            }
        } catch (Exception ignored) {
        }
    }

    private static String jsonField(String json, String key) {
        String k = "\"" + key + "\":\"";
        int i = json.indexOf(k);
        if (i < 0) {
            return null;
        }
        int start = i + k.length();
        int end = json.indexOf('"', start);
        return end > start ? json.substring(start, end) : null;
    }

    @Override
    public void onLog(String line) {
        ui.onLog(line);
    }

    @Override
    public void onSessionLost(String reason) {
        audio.release();
        mic.stop();
        ui.onSessionEnd(reason);
    }

    @Override
    public void onPcm(byte[] pcm) {
        driver.sendMic(pcm);
    }

    private static String phoneName(int type) {
        switch (type) {
            case 1:
                return "Android 投屏";
            case 3:
                return "iPhone / CarPlay";
            case 4:
                return "iPhone 镜像";
            case 5:
                return "Android Auto";
            case 6:
                return "HiCar";
            default:
                return "未知设备(" + type + ")";
        }
    }

    private static String ascii(byte[] b) {
        return b == null ? "" : new String(b).trim();
    }
}
