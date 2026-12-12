package com.ffcar.core;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** 上行报文的构造（车机 -> 棒子）。 */
public final class Messages {

    private Messages() {
    }

    /** 0x01 开启会话：分辨率 / 帧率 / 编码格式 / 单包上限 / iBox 版本 / 手机工作模式。 */
    public static byte[] open(int width, int height, int fps, int format,
                              int packetMax, int iBoxVersion, int phoneMode) {
        ByteBuffer bb = ByteBuffer.allocate(28).order(ByteOrder.LITTLE_ENDIAN);
        bb.putInt(width);
        bb.putInt(height);
        bb.putInt(fps);
        bb.putInt(format);
        bb.putInt(packetMax);
        bb.putInt(iBoxVersion);
        bb.putInt(phoneMode);
        return Proto.packet(Proto.T_OPEN, bb.array());
    }

    /** 0x08 指令。 */
    public static byte[] command(int cmd) {
        return Proto.packet(Proto.T_COMMAND, Proto.le32Bytes(cmd));
    }

    /**
     * 0x05 触摸。x / y 归一化到 0..10000。
     */
    public static byte[] touch(int action, int x, int y) {
        ByteBuffer bb = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN);
        bb.putInt(action);
        bb.putInt(clamp(x, 0, 10000));
        bb.putInt(clamp(y, 0, 10000));
        bb.putInt(0);
        return Proto.packet(Proto.T_TOUCH, bb.array());
    }

    /** 0x07 麦克风上行：12 字节头 + 16bit LE PCM。 */
    public static byte[] audio(byte[] pcm, int decodeType, int audioType) {
        ByteBuffer bb = ByteBuffer.allocate(12 + pcm.length).order(ByteOrder.LITTLE_ENDIAN);
        bb.putInt(decodeType);
        bb.putFloat(0f);
        bb.putInt(audioType);
        bb.put(pcm);
        return Proto.packet(Proto.T_AUDIO, bb.array());
    }

    /** 0x19 会话参数（JSON），告诉棒子音画延迟与目标画布。 */
    public static byte[] boxSettings(int width, int height, int mediaDelayMs) {
        String json = "{\"mediaDelay\":" + mediaDelayMs
                + ",\"syncTime\":" + System.currentTimeMillis()
                + ",\"androidAutoSizeW\":" + width
                + ",\"androidAutoSizeH\":" + height + "}";
        return Proto.packet(Proto.T_BOX_SETTINGS, json.getBytes(java.nio.charset.Charset.forName("US-ASCII")));
    }

    /** 0x99 写棒子内部文件：4 字节文件名长度 + 名字(NUL) + 4 字节内容长度 + 内容。 */
    public static byte[] file(String path, byte[] content) {
        byte[] name = Proto.concat(path.getBytes(java.nio.charset.Charset.forName("US-ASCII")), new byte[]{0});
        byte[] payload = Proto.concat(
                Proto.le32Bytes(name.length), name,
                Proto.le32Bytes(content.length), content);
        return Proto.packet(Proto.T_SEND_FILE, payload);
    }

    public static byte[] number(int value, String path) {
        return file(path, Proto.le32Bytes(value));
    }

    public static byte[] bool(boolean value, String path) {
        return number(value ? 1 : 0, path);
    }

    public static byte[] string(String value, String path) {
        return file(path, value.getBytes(java.nio.charset.Charset.forName("US-ASCII")));
    }

    /** airplay.conf：让 iPhone 在车里显示成 "FFCar" 而不是默认名字。 */
    public static byte[] airplayConf(String label) {
        String conf = "oemIconVisible = 1\n"
                + "name = FFCar\n"
                + "model = Magic-Car-Link-1.00\n"
                + "oemIconPath = /etc/oem_icon.png\n"
                + "oemIconLabel = " + label + "\n";
        return file(Proto.F_AIRPLAY_CONF, conf.getBytes(java.nio.charset.Charset.forName("US-ASCII")));
    }

    public static byte[] heartbeat() {
        return Proto.packet(Proto.T_HEARTBEAT, null);
    }

    public static byte[] closeDongle() {
        return Proto.packet(Proto.T_CLOSE, null);
    }

    public static byte[] disconnectPhone() {
        return Proto.packet(Proto.T_DISCONNECT_PHONE, null);
    }

    public static byte[] logoType(int type) {
        return Proto.packet(Proto.T_LOGO, Proto.le32Bytes(type));
    }

    private static int clamp(int v, int min, int max) {
        return v < min ? min : (v > max ? max : v);
    }
}
