package com.ffcar.core;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * 车载 CarPlay 棒子（CarlinKit / AutoKit / U2W 系列）的线协议。
 *
 * 每帧 = 16 字节头 + 负载：
 *   [0..3]  magic   0x55AA55AA
 *   [4..7]  length  负载长度
 *   [8..11] type    消息类型
 *   [12..15] ~type  类型取反，用来校验
 * 全部小端序。
 */
public final class Proto {

    public static final int MAGIC = 0x55AA55AA;
    public static final int HEADER_SIZE = 16;

    /* 下行（棒子 -> 车机） */
    public static final int T_OPEN = 0x01;
    public static final int T_PLUGGED = 0x02;
    public static final int T_PHASE = 0x03;
    public static final int T_UNPLUGGED = 0x04;
    public static final int T_TOUCH = 0x05;
    public static final int T_VIDEO = 0x06;
    public static final int T_AUDIO = 0x07;
    public static final int T_COMMAND = 0x08;
    public static final int T_LOGO = 0x09;
    public static final int T_BT_ADDR = 0x0a;
    public static final int T_BT_PIN = 0x0c;
    public static final int T_BT_NAME = 0x0d;
    public static final int T_WIFI_NAME = 0x0e;
    public static final int T_DISCONNECT_PHONE = 0x0f;
    public static final int T_BT_PAIRED = 0x12;
    public static final int T_MANUFACTURER = 0x14;
    public static final int T_CLOSE = 0x15;
    public static final int T_MULTI_TOUCH = 0x17;
    public static final int T_HICAR_LINK = 0x18;
    public static final int T_BOX_SETTINGS = 0x19;
    public static final int T_MEDIA = 0x2a;
    public static final int T_SEND_FILE = 0x99;
    public static final int T_HEARTBEAT = 0xaa;
    public static final int T_SW_VERSION = 0xcc;

    /* 指令值（type=T_COMMAND 的负载） */
    public static final int CMD_START_RECORD_AUDIO = 1;
    public static final int CMD_STOP_RECORD_AUDIO = 2;
    public static final int CMD_REQUEST_HOST_UI = 3;
    public static final int CMD_SIRI = 5;
    public static final int CMD_MIC = 7;
    public static final int CMD_FRAME = 12;
    public static final int CMD_BOX_MIC = 15;
    public static final int CMD_NIGHT_ON = 16;
    public static final int CMD_NIGHT_OFF = 17;
    public static final int CMD_AUDIO_TRANSFER_ON = 22;
    public static final int CMD_AUDIO_TRANSFER_OFF = 23;
    public static final int CMD_WIFI_24G = 24;
    public static final int CMD_WIFI_5G = 25;
    public static final int CMD_LEFT = 100;
    public static final int CMD_RIGHT = 101;
    public static final int CMD_SELECT_DOWN = 104;
    public static final int CMD_SELECT_UP = 105;
    public static final int CMD_BACK = 106;
    public static final int CMD_UP = 113;
    public static final int CMD_DOWN = 114;
    public static final int CMD_HOME = 200;
    public static final int CMD_PLAY = 201;
    public static final int CMD_PAUSE = 202;
    public static final int CMD_PLAY_OR_PAUSE = 203;
    public static final int CMD_NEXT = 204;
    public static final int CMD_PREV = 205;
    public static final int CMD_ACCEPT_PHONE = 300;
    public static final int CMD_REJECT_PHONE = 301;
    public static final int CMD_REQUEST_VIDEO_FOCUS = 500;
    public static final int CMD_RELEASE_VIDEO_FOCUS = 501;
    public static final int CMD_WIFI_ENABLE = 1000;
    public static final int CMD_WIFI_CONNECT = 1002;

    /* 触摸动作 */
    public static final int TOUCH_DOWN = 14;
    public static final int TOUCH_MOVE = 15;
    public static final int TOUCH_UP = 16;

    /* 音频流类型 */
    public static final int AUDIO_TYPE_MIC = 3;

    /* 棒子内部文件路径，用来下发配置 */
    public static final String F_DPI = "/tmp/screen_dpi";
    public static final String F_NIGHT = "/tmp/night_mode";
    public static final String F_HAND = "/tmp/hand_drive_mode";
    public static final String F_CHARGE = "/tmp/charge_mode";
    public static final String F_BOX_NAME = "/etc/box_name";
    public static final String F_AIRPLAY_CONF = "/etc/airplay.conf";

    private Proto() {
    }

    public static byte[] header(int type, int length) {
        ByteBuffer bb = ByteBuffer.allocate(HEADER_SIZE).order(ByteOrder.LITTLE_ENDIAN);
        bb.putInt(MAGIC);
        bb.putInt(length);
        bb.putInt(type);
        bb.putInt(~type);
        return bb.array();
    }

    public static byte[] packet(int type, byte[] payload) {
        int len = payload == null ? 0 : payload.length;
        byte[] out = new byte[HEADER_SIZE + len];
        System.arraycopy(header(type, len), 0, out, 0, HEADER_SIZE);
        if (len > 0) {
            System.arraycopy(payload, 0, out, HEADER_SIZE, len);
        }
        return out;
    }

    public static int le32(byte[] b, int off) {
        return (b[off] & 0xff)
                | ((b[off + 1] & 0xff) << 8)
                | ((b[off + 2] & 0xff) << 16)
                | ((b[off + 3] & 0xff) << 24);
    }

    public static float leFloat(byte[] b, int off) {
        return Float.intBitsToFloat(le32(b, off));
    }

    public static byte[] le32Bytes(int v) {
        return ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array();
    }

    public static byte[] concat(byte[]... parts) {
        int total = 0;
        for (byte[] p : parts) {
            total += p.length;
        }
        byte[] out = new byte[total];
        int off = 0;
        for (byte[] p : parts) {
            System.arraycopy(p, 0, out, off, p.length);
            off += p.length;
        }
        return out;
    }
}
