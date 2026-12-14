package com.ffcar.shell;

import android.graphics.Paint;
import android.graphics.RectF;

/**
 * 尺寸系统：所有布局都按 800x480 为基准写，运行时按屏幕高度等比缩放。
 *
 * CarPlay 车机分辨率五花八门（800x480 / 1280x720 / 1920x1080 / 1920x720），
 * 长宽比差很多，所以：
 *   - 纵向一律乘 scale（= 屏幕高 / 480），保证图标、字号比例不变
 *   - 横向用实际宽度去分配列数，避免宽屏上两侧留一大片空白
 */
public final class Ui {

    public static float W = 800f;
    public static float H = 480f;
    /** 缩放系数：以 480 高度为基准 */
    public static float S = 1f;

    private Ui() {
    }

    public static void set(int w, int h) {
        W = w;
        H = h;
        S = h / 480f;
        // 超宽屏（比如 1920x720）不要放大到夸张，封顶 1.6
        if (S > 1.6f) S = 1.6f;
    }

    /** 设计单位 -> 像素 */
    public static float u(float v) {
        return v * S;
    }

    public static int i(float v) {
        return Math.round(v * S);
    }

    /** 侧边栏宽度（参考图里约占 9%~10%） */
    public static float sidebarW() {
        // 真 CarPlay 的侧边栏约占宽度的 10%~12%，太窄就不像了
        float w = Math.max(u(84f), W * 0.132f);
        return Math.min(w, W * 0.17f);
    }

    public static float dp(float dp) {
        return dp * S;
    }

    public static void rect(RectF out, float l, float t, float r, float b) {
        out.set(u(l), u(t), u(r), u(b));
    }

    public static void text(Paint p, float size) {
        p.setTextSize(size * S);
    }
}
