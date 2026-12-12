package com.ffcar;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 各屏共用的侧边栏（时间 / 信号 / 最近应用 / 抽屉按钮）。
 *
 * 拆出来是因为主屏、地图、设置、占位页都要有它，而且长得一样 ——
 * 参考图里无论哪一屏，左边那条都是固定的。
 */
public final class Sidebar {

    private static final Paint P = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint T = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint S = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final RectF R = new RectF();
    private static final Path PATH = new Path();

    private Sidebar() {
    }

    /** 侧边栏底下那层玻璃要单独声明，各屏的 panels() 里加 */
    public static Glass.Panel glass(int h) {
        return new Glass.Panel(0, 0, Ui.sidebarW(), h)
                .radius(0f)
                .tint(0xFFFFFFFF, 0.20f)
                .depth(Ui.u(20f), Ui.u(40f));
    }

    public static Glass.Panel darkGlass(int h) {
        return new Glass.Panel(0, 0, Ui.sidebarW(), h)
                .radius(0f)
                .tint(0xFF1A1A1E, 0.55f)
                .depth(Ui.u(20f), Ui.u(40f));
    }

    public static void draw(Canvas c, int w, int h, String title) {
        float sb = Ui.sidebarW();
        float cx = sb * 0.5f;

        T.setTextAlign(Paint.Align.CENTER);
        S.setColor(0x33000000);
        // 阴影必须和正文同对齐，否则会画出两条错开的字（踩过两次）
        S.setTextAlign(Paint.Align.CENTER);
        T.setColor(Color.WHITE);

        // 时间
        String t = new SimpleDateFormat("H:mm", Locale.getDefault()).format(new Date());
        T.setTextSize(Ui.u(19f));
        S.setTextSize(Ui.u(19f));
        c.drawText(t, cx + Ui.u(0.6f), Ui.u(26f) + Ui.u(0.6f), S);
        c.drawText(t, cx, Ui.u(26f), T);

        // 信号 + 5G + 电池
        float bx = cx - Ui.u(20f);
        float by = Ui.u(38f);
        P.reset();
        P.setAntiAlias(true);
        P.setColor(Color.WHITE);
        for (int i = 0; i < 4; i++) {
            float bw = Ui.u(3f);
            float bh = Ui.u(3f + i * 2.2f);
            float x = bx + i * (bw + Ui.u(1.6f));
            c.drawRoundRect(new RectF(x, by - bh, x + bw, by), bw * 0.4f, bw * 0.4f, P);
        }
        T.setTextSize(Ui.u(10f));
        T.setTextAlign(Paint.Align.LEFT);
        c.drawText("5G", bx + Ui.u(21f), by, T);

        float btx = bx + Ui.u(37f);
        P.setStyle(Paint.Style.STROKE);
        P.setStrokeWidth(Math.max(1f, Ui.u(1f)));
        R.set(btx, by - Ui.u(5f), btx + Ui.u(14f), by + Ui.u(1f));
        c.drawRoundRect(R, Ui.u(2f), Ui.u(2f), P);
        P.setStyle(Paint.Style.FILL);
        R.set(btx + Ui.u(1.5f), by - Ui.u(3.5f), btx + Ui.u(11f), by - Ui.u(0.5f));
        c.drawRoundRect(R, Ui.u(1.5f), Ui.u(1.5f), P);

        T.setTextAlign(Paint.Align.CENTER);

        // 最近应用
        float miniSize = Math.min(sb * 0.52f, Ui.u(38f));
        Icons.mini(c, Icons.MAPS, cx, Ui.u(96f), miniSize);
        Icons.mini(c, Icons.MUSIC, cx, Ui.u(150f), miniSize);
        Icons.mini(c, Icons.PHONE, cx, Ui.u(204f), miniSize);

        // 抽屉点阵
        float gy = h - Ui.u(26f);
        P.reset();
        P.setAntiAlias(true);
        P.setColor(0xE6FFFFFF);
        float dot = Math.max(1.6f, Ui.u(2.4f));
        float step = Ui.u(7.5f);
        for (int r = 0; r < 3; r++) {
            for (int col = 0; col < 3; col++) {
                c.drawCircle(cx + (col - 1) * step, gy + (r - 1) * step, dot, P);
            }
        }
    }
}
