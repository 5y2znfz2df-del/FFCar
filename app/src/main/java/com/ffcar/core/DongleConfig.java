package com.ffcar.core;

/** 会话参数。默认值取社区通用的 CarPlay 画质档：1280x720 / 30fps。 */
public class DongleConfig {

    public int width = 1280;
    public int height = 720;
    public int fps = 30;
    public int dpi = 160;

    /** 编码格式：5 = H.264。 */
    public int format = 5;
    public int packetMax = 49152;
    public int iBoxVersion = 2;
    public int phoneMode = 2;

    public boolean nightMode = false;
    public boolean rightHandDrive = false;
    public boolean micFromBox = false;
    public boolean wifi5g = true;
    public int mediaDelayMs = 300;

    public String boxName = "FFCar";

    /** 会掉帧的校验：把宽高对齐到 16 的倍数，棒子解不出来时会黑屏。 */
    public void sanitize() {
        width = even(align16(width));
        height = even(align16(height));
        if (fps <= 0 || fps > 60) {
            fps = 30;
        }
        if (dpi <= 0 || dpi > 640) {
            dpi = 160;
        }
        if (packetMax <= 0) {
            packetMax = 49152;
        }
    }

    private static int align16(int v) {
        return (v / 16) * 16;
    }

    private static int even(int v) {
        return v % 2 == 0 ? v : v + 1;
    }
}
