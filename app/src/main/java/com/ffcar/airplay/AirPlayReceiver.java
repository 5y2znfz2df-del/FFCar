package com.ffcar.airplay;

import android.content.Context;
import android.util.Log;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;

/**
 * 直连模式（无线 CarPlay 接收端）的协议入口。
 *
 * iPhone 通过 Bonjour 发现这台车机，然后：
 *   1. GET /info        —— 问能力（features / model / pk…）
 *   2. POST /fp-setup   —— FairPlay 握手（需要 Apple 的算法/材料）
 *   3. POST /pair-setup、/pair-verify —— 配对
 *   4. ANNOUNCE / SETUP / RECORD —— 建立音视频流
 *   5. RTP 推 H.264 画面 + 音频
 *
 * 本类实现了 1、4、5 的完整通路；2、3 依赖 MFi 认证材料（{@link MfiIdentity}），
 * 没有材料时会明确失败并在日志里说明，不会假装配对成功。
 */
public class AirPlayReceiver {

    private static final String TAG = "FFCar/AirPlay";

    public interface Listener {
        void onLog(String line);

        void onState(String state);

        void onVideoConfig(int width, int height);

        void onNal(byte[] annexB);

        void onAudio(byte[] pcm, int sampleRate, int channels);
    }

    private final Context context;
    private final Listener listener;
    private final MfiIdentity mfi;
    private final String deviceId;
    private final String name;
    private final Bonjour bonjour = new Bonjour();
    private final List<Socket> clients = new ArrayList<>();

    private ServerSocket server;
    private Thread acceptThread;
    private volatile boolean running;

    public AirPlayReceiver(Context context, Listener listener, String deviceId, String name) {
        this.context = context.getApplicationContext();
        this.listener = listener;
        this.deviceId = deviceId;
        this.name = name;
        this.mfi = MfiIdentity.load(this.context);
    }

    public boolean hasAuthMaterial() {
        return mfi.available;
    }

    public void start(int port) {
        if (running) {
            return;
        }
        try {
            server = new ServerSocket(port);
            running = true;
            acceptThread = new Thread(this::acceptLoop, "ffcar-airplay-accept");
            acceptThread.start();
            bonjour.advertise(context, name, deviceId, port);
            log("直连服务已启动 :" + port + " ，等 iPhone 在车机列表里选「" + name + "」");
            if (!mfi.available) {
                state("直连就绪，但缺少 MFi 认证材料（只能走到认证那一步）");
            } else {
                state("直连就绪（认证材料：" + mfi.source + "）");
            }
        } catch (IOException e) {
            log("端口 " + port + " 绑定失败：" + e.getMessage());
            state("直连启动失败");
        }
    }

    private void acceptLoop() {
        while (running) {
            try {
                Socket socket = server.accept();
                socket.setTcpNoDelay(true);
                clients.add(socket);
                new RtspConnection(this, socket).start();
                log("iPhone 已连入：" + socket.getInetAddress().getHostAddress());
            } catch (IOException e) {
                if (running) {
                    log("accept 异常：" + e.getMessage());
                }
            }
        }
    }

    public void stop() {
        running = false;
        bonjour.stop();
        try {
            if (server != null) {
                server.close();
            }
        } catch (IOException ignored) {
        }
        for (Socket s : clients) {
            try {
                s.close();
            } catch (IOException ignored) {
            }
        }
        clients.clear();
        server = null;
        acceptThread = null;
    }

    /* ---- 供 RtspConnection 使用 ---- */

    String deviceId() {
        return deviceId;
    }

    String deviceName() {
        return name;
    }

    MfiIdentity mfi() {
        return mfi;
    }

    void log(String line) {
        Log.i(TAG, line);
        if (listener != null) {
            listener.onLog(line);
        }
    }

    void state(String s) {
        if (listener != null) {
            listener.onState(s);
        }
    }

    void videoNal(byte[] annexB) {
        if (listener != null && annexB != null && annexB.length > 0) {
            listener.onNal(annexB);
        }
    }

    void audio(byte[] pcm, int rate, int ch) {
        if (listener != null) {
            listener.onAudio(pcm, rate, ch);
        }
    }

    void videoConfig(int w, int h) {
        if (listener != null) {
            listener.onVideoConfig(w, h);
        }
    }
}
