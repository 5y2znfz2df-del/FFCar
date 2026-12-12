package com.ffcar.airplay;

import android.content.Context;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;

/**
 * MFi 认证材料。
 *
 * CarPlay 接收端必须能完成 iAP2 的 MFi 认证；这一步要么有 Apple 授权芯片，要么有授权材料。
 * FFCar 不附带任何材料 —— 把材料放进
 *   应用私有目录 files/mfi/    （adb push 进去）
 * 或
 *   assets/mfi/identity.bin    （自建构建时打入）
 *
 * 没有材料时，直连模式会在认证阶段停下并在日志里写明原因，不会假装配对成功。
 */
public final class MfiIdentity {

    private static final String TAG = "FFCar/MFI";
    private static final String[] CANDIDATES = {
            "mfi/identity.bin",
            "mfi/identity.dat",
            "mfi/auth.bin",
    };

    public final boolean available;
    public final byte[] material;
    public final String source;

    private MfiIdentity(boolean available, byte[] material, String source) {
        this.available = available;
        this.material = material;
        this.source = source;
    }

    public static MfiIdentity load(Context context) {
        File dir = new File(context.getFilesDir(), "mfi");
        if (dir.isDirectory()) {
            File[] files = dir.listFiles();
            if (files != null) {
                for (File f : files) {
                    byte[] data = read(f);
                    if (data != null && data.length > 64) {
                        Log.i(TAG, "从私有目录加载认证材料 " + f.getName() + " (" + data.length + "B)");
                        return new MfiIdentity(true, data, f.getAbsolutePath());
                    }
                }
            }
        }
        for (String asset : CANDIDATES) {
            try {
                InputStream in = context.getAssets().open(asset);
                byte[] data = new byte[in.available()];
                int n = in.read(data);
                in.close();
                if (n > 64) {
                    Log.i(TAG, "从 assets 加载认证材料 " + asset);
                    return new MfiIdentity(true, data, "assets:" + asset);
                }
            } catch (Exception ignored) {
            }
        }
        Log.w(TAG, "没有 MFi 认证材料：直连模式只能走到认证那一步");
        return new MfiIdentity(false, null, null);
    }

    private static byte[] read(File f) {
        try {
            FileInputStream in = new FileInputStream(f);
            byte[] data = new byte[(int) f.length()];
            int off = 0;
            while (off < data.length) {
                int n = in.read(data, off, data.length - off);
                if (n <= 0) {
                    break;
                }
                off += n;
            }
            in.close();
            return data;
        } catch (Exception e) {
            return null;
        }
    }

    /** 供协议层取一段材料（按用途切分由使用方定义）。 */
    public byte[] slice(int offset, int length) {
        if (!available || material == null || offset < 0 || offset + length > material.length) {
            return null;
        }
        byte[] out = new byte[length];
        System.arraycopy(material, offset, out, 0, length);
        return out;
    }
}
