package com.ffcar.core;

import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbDeviceConnection;
import android.hardware.usb.UsbEndpoint;
import android.hardware.usb.UsbInterface;
import android.hardware.usb.UsbManager;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.io.IOException;

/**
 * CarPlay 棒子的 USB 传输层。
 *
 * 棒子是个 vendor 类设备，两个 bulk 端点：一个 IN 收视频/音频/触摸回执，一个 OUT 发指令。
 * 每帧 16 字节头（magic 0x55AA55AA、长度、类型、类型取反）+ 负载。
 *
 * Android 单次 bulkTransfer 上限 16384 字节，视频帧常常十几万字节，所以读写都做了分块。
 */
public class DongleDriver {

    private static final String TAG = "FFCar/Driver";
    private static final int CHUNK = 16384;
    private static final int TIMEOUT_MS = 1200;
    private static final int MAX_ERRORS = 6;

    public interface Listener {
        void onPacket(int type, byte[] payload);

        void onLog(String line);

        void onSessionLost(String reason);
    }

    private final Context appContext;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());

    private UsbDeviceConnection connection;
    private UsbInterface usbInterface;
    private UsbEndpoint epIn;
    private UsbEndpoint epOut;
    private UsbDevice device;

    private volatile boolean running;
    private Thread readerThread;
    private Thread heartbeatThread;
    private int errorCount;

    public DongleDriver(Context context, Listener listener) {
        this.appContext = context.getApplicationContext();
        this.listener = listener;
    }

    public String getDeviceName() {
        return device == null ? "无" : (device.getProductName() == null ? device.getDeviceName() : device.getProductName());
    }

    public boolean isOpen() {
        return running && connection != null;
    }

    /** 打开设备并占用它的 bulk 接口。调用前必须先拿到 USB 授权。 */
    public boolean open(UsbDevice dev) {
        close();
        if (dev == null) {
            log("没有设备");
            return false;
        }
        UsbManager mgr = (UsbManager) appContext.getSystemService(Context.USB_SERVICE);
        if (mgr == null || !mgr.hasPermission(dev)) {
            log("缺少 USB 授权");
            return false;
        }
        connection = mgr.openDevice(dev);
        if (connection == null) {
            log("openDevice 失败（被别的 App 占用？）");
            return false;
        }
        device = dev;

        if (dev.getInterfaceCount() < 1) {
            log("设备没有接口");
            close();
            return false;
        }
        usbInterface = dev.getInterface(0);
        for (int i = 0; i < usbInterface.getEndpointCount(); i++) {
            UsbEndpoint ep = usbInterface.getEndpoint(i);
            if (ep.getType() != android.hardware.usb.UsbConstants.USB_ENDPOINT_XFER_BULK) {
                continue;
            }
            if (ep.getDirection() == android.hardware.usb.UsbConstants.USB_DIR_IN) {
                epIn = ep;
            } else {
                epOut = ep;
            }
        }
        if (epIn == null || epOut == null) {
            log("找不到 bulk 端点");
            close();
            return false;
        }
        if (!connection.claimInterface(usbInterface, true)) {
            log("claimInterface 失败（内核驱动占用了？）");
            close();
            return false;
        }
        running = true;
        errorCount = 0;
        log("已占用 USB：" + getDeviceName());
        readerThread = new Thread(this::readLoop, "ffcar-usb-read");
        readerThread.start();
        return true;
    }

    private void readLoop() {
        byte[] header = new byte[Proto.HEADER_SIZE];
        while (running) {
            try {
                readExact(header, 0, Proto.HEADER_SIZE);
                int magic = Proto.le32(header, 0);
                if (magic != Proto.MAGIC) {
                    throw new IOException("magic 不对: 0x" + Integer.toHexString(magic));
                }
                int length = Proto.le32(header, 4);
                int type = Proto.le32(header, 8);
                int check = Proto.le32(header, 12);
                if ((~type) != check) {
                    throw new IOException("type 校验失败: " + type);
                }
                if (length < 0 || length > 8 * 1024 * 1024) {
                    throw new IOException("长度异常: " + length);
                }
                byte[] payload = null;
                if (length > 0) {
                    payload = new byte[length];
                    readExact(payload, 0, length);
                }
                final byte[] p = payload;
                final int t = type;
                main.post(() -> {
                    if (listener != null) {
                        listener.onPacket(t, p);
                    }
                });
                errorCount = 0;
            } catch (IOException e) {
                if (!running) {
                    return;
                }
                errorCount++;
                Log.w(TAG, "读失败 " + errorCount + ": " + e.getMessage());
                if (errorCount >= MAX_ERRORS) {
                    running = false;
                    final String reason = "USB 通信中断：" + e.getMessage();
                    log(reason);
                    main.post(() -> {
                        if (listener != null) {
                            listener.onSessionLost(reason);
                        }
                    });
                    return;
                }
            }
        }
    }

    private void readExact(byte[] dst, int offset, int length) throws IOException {
        int read = 0;
        while (read < length) {
            int want = Math.min(length - read, CHUNK);
            int n = connection.bulkTransfer(epIn, dst, offset + read, want, TIMEOUT_MS);
            if (n <= 0) {
                throw new IOException("bulkTransfer in 超时/错误 (" + n + ")");
            }
            read += n;
        }
    }

    /** 开始会话：按协议顺序把配置灌给棒子，然后起心跳。 */
    public void startSession(DongleConfig cfg) {
        if (!isOpen()) {
            log("设备未打开，不能开会话");
            return;
        }
        cfg.sanitize();
        log("开会话 " + cfg.width + "x" + cfg.height + "@" + cfg.fps + " dpi=" + cfg.dpi);

        send(Messages.number(cfg.dpi, Proto.F_DPI));
        send(Messages.open(cfg.width, cfg.height, cfg.fps, cfg.format,
                cfg.packetMax, cfg.iBoxVersion, cfg.phoneMode));
        send(Messages.bool(cfg.nightMode, Proto.F_NIGHT));
        send(Messages.number(cfg.rightHandDrive ? 1 : 0, Proto.F_HAND));
        send(Messages.bool(true, Proto.F_CHARGE));
        send(Messages.string(cfg.boxName, Proto.F_BOX_NAME));
        send(Messages.airplayConf(cfg.boxName));
        send(Messages.boxSettings(cfg.width, cfg.height, cfg.mediaDelayMs));

        send(Messages.command(Proto.CMD_WIFI_ENABLE));
        send(Messages.command(cfg.wifi5g ? Proto.CMD_WIFI_5G : Proto.CMD_WIFI_24G));
        send(Messages.command(cfg.micFromBox ? Proto.CMD_BOX_MIC : Proto.CMD_MIC));
        send(Messages.command(Proto.CMD_AUDIO_TRANSFER_OFF));

        main.postDelayed(() -> send(Messages.command(Proto.CMD_WIFI_CONNECT)), 1000);

        if (heartbeatThread == null || !heartbeatThread.isAlive()) {
            heartbeatThread = new Thread(() -> {
                while (running) {
                    try {
                        send(Messages.heartbeat());
                        Thread.sleep(2000);
                    } catch (InterruptedException e) {
                        return;
                    }
                }
            }, "ffcar-heartbeat");
            heartbeatThread.start();
        }
    }

    public void sendTouch(int action, float nx, float ny) {
        send(Messages.touch(action,
                Math.round(nx * 10000f),
                Math.round(ny * 10000f)));
    }

    public void sendCommand(int cmd) {
        send(Messages.command(cmd));
    }

    public void sendMic(byte[] pcm16le) {
        send(Messages.audio(pcm16le, 5, Proto.AUDIO_TYPE_MIC));
    }

    public void send(byte[] frame) {
        if (!running || connection == null || epOut == null) {
            return;
        }
        int off = 0;
        while (off < frame.length) {
            int want = Math.min(frame.length - off, CHUNK);
            byte[] part = frame;
            int n;
            if (off == 0 && want == frame.length) {
                n = connection.bulkTransfer(epOut, part, want, TIMEOUT_MS);
            } else {
                byte[] slice = new byte[want];
                System.arraycopy(frame, off, slice, 0, want);
                n = connection.bulkTransfer(epOut, slice, want, TIMEOUT_MS);
            }
            if (n <= 0) {
                Log.w(TAG, "写失败: " + n);
                return;
            }
            off += n;
        }
    }

    public void close() {
        running = false;
        if (heartbeatThread != null) {
            heartbeatThread.interrupt();
            heartbeatThread = null;
        }
        if (readerThread != null) {
            readerThread.interrupt();
            readerThread = null;
        }
        try {
            if (connection != null) {
                if (usbInterface != null) {
                    connection.releaseInterface(usbInterface);
                }
                connection.close();
            }
        } catch (Exception e) {
            Log.w(TAG, "关闭异常 " + e.getMessage());
        }
        connection = null;
        usbInterface = null;
        epIn = null;
        epOut = null;
        device = null;
    }

    private void log(String s) {
        Log.i(TAG, s);
        main.post(() -> {
            if (listener != null) {
                listener.onLog(s);
            }
        });
    }
}
