package com.ffcar;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import java.util.ArrayList;
import java.util.List;

/**
 * 设置页：照着参考图 4 复刻。
 *
 * 白色玻璃卡片 + 深色文字 + 每行左侧一个彩色小图标 + 右侧箭头，
 * 右边沿还有上下两个折叠箭头。
 */
public class SettingsScreen extends Screen {

    private final Host host;
    private final List<Glass.Panel> panels = new ArrayList<Glass.Panel>();

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thin = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF cardA = new RectF();
    private final RectF cardB = new RectF();

    private static final String[] ROWS_A = {"驾驶专注模式", "播报信息"};
    private static final String[] ROWS_B = {"外观", "自定义图标", "墙纸", "显示屏", "辅助功能"};

    public SettingsScreen(Host host) {
        this.host = host;
        text.setColor(0xFF1C1C1E);
        thin.setColor(0xFFD8D8DC);
        thin.setStrokeWidth(1f);
    }

    @Override
    public void layout(int w, int h) {
        float sb = Ui.sidebarW();
        float left = sb + Ui.u(26f);
        float right = w - Ui.u(30f);
        float top = Ui.u(56f);

        float rowH = Math.min(Ui.u(46f), (h - Ui.u(120f)) / 8.2f);
        float hA = rowH * ROWS_A.length + Ui.u(6f);
        float hB = rowH * ROWS_B.length + Ui.u(6f);
        float gap = Ui.u(16f);

        cardA.set(left, top, right, top + hA);
        cardB.set(left, top + hA + gap, right, top + hA + gap + hB);

        panels.clear();
        panels.add(Sidebar.glass(h));
        panels.add(new Glass.Panel(cardA.left, cardA.top, cardA.right, cardA.bottom)
                .radius(Ui.u(18f)).tint(0xFFFFFFFF, 0.58f).depth(Ui.u(14f), Ui.u(30f)));
        panels.add(new Glass.Panel(cardB.left, cardB.top, cardB.right, cardB.bottom)
                .radius(Ui.u(18f)).tint(0xFFFFFFFF, 0.58f).depth(Ui.u(14f), Ui.u(30f)));
    }

    @Override
    public List<Glass.Panel> panels(int w, int h) {
        return panels;
    }

    @Override
    public void drawBase(Canvas c, int w, int h) {
        // 这里只画"玻璃背后的东西"。侧边栏的内容必须留到 drawFront 画，
        // 否则会被侧边栏那块玻璃糊成一团色斑（踩过）。
        Wallpaper.draw(c, w, h);
    }

    @Override
    public void drawFront(Canvas c, int w, int h) {
        Sidebar.draw(c, w, h, "Settings");

        // 标题
        text.setTextAlign(Paint.Align.LEFT);
        text.setColor(0xFF1C1C1E);
        text.setTypeface(android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD));
        text.setTextSize(Ui.u(26f));
        c.drawText("设置", cardA.left + Ui.u(6f), cardA.top - Ui.u(16f), text);
        text.setTypeface(android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL));

        drawRows(c, cardA, ROWS_A, 0);
        drawRows(c, cardB, ROWS_B, ROWS_A.length);

        // 右边沿的上下折叠箭头
        drawChevrons(c, w, h);
    }

    private void drawRows(Canvas c, RectF card, String[] rows, int offset) {
        float rowH = card.height() / rows.length;
        float iconSize = Ui.u(26f);
        float x0 = card.left + Ui.u(12f);

        for (int i = 0; i < rows.length; i++) {
            float cy = card.top + rowH * (i + 0.5f);

            drawRowIcon(c, x0 + iconSize / 2f, cy, iconSize, offset + i);

            text.setTextSize(Ui.u(15f));
            text.setColor(0xFF1C1C1E);
            c.drawText(rows[i], x0 + iconSize + Ui.u(12f), cy + Ui.u(5.5f), text);

            // 右箭头
            paint.reset();
            paint.setAntiAlias(true);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Ui.u(1.8f));
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(0xFFB0B0B6);
            float ax = card.right - Ui.u(16f);
            c.drawLine(ax - Ui.u(3f), cy - Ui.u(5f), ax + Ui.u(1f), cy, paint);
            c.drawLine(ax + Ui.u(1f), cy, ax - Ui.u(3f), cy + Ui.u(5f), paint);

            // 分隔线（最后一行不画）
            if (i < rows.length - 1) {
                float ly = card.top + rowH * (i + 1);
                c.drawLine(card.left + Ui.u(12f), ly, card.right - Ui.u(12f), ly, thin);
            }
        }
    }

    /** 每行左侧的彩色小图标（简化版，形状能认出来就够） */
    private void drawRowIcon(Canvas c, float cx, float cy, float size, int kind) {
        float hs = size / 2f;
        int color;
        switch (kind) {
            case 0: color = 0xFF7B6BE8; break;   // 驾驶专注
            case 1: color = 0xFFE8453C; break;   // 播报信息
            case 2: color = 0xFF2C2C30; break;   // 外观
            case 3: color = 0xFF3FA9F5; break;   // 自定义图标
            case 4: color = 0xFF3FA9F5; break;   // 墙纸
            case 5: color = 0xFF3FA9F5; break;   // 显示屏
            default: color = 0xFF3FA9F5; break;  // 辅助功能
        }

        paint.reset();
        paint.setAntiAlias(true);
        paint.setColor(color);
        RectF r = new RectF(cx - hs, cy - hs, cx + hs, cy + hs);
        c.drawRoundRect(r, hs * 0.42f, hs * 0.42f, paint);

        paint.setColor(Color.WHITE);
        paint.setStyle(Paint.Style.FILL);
        float s = size;

        switch (kind) {
            case 0: { // 小车
                RectF body = new RectF(cx - s * 0.28f, cy - s * 0.06f, cx + s * 0.28f, cy + s * 0.16f);
                c.drawRoundRect(body, s * 0.06f, s * 0.06f, paint);
                RectF top = new RectF(cx - s * 0.17f, cy - s * 0.22f, cx + s * 0.17f, cy - s * 0.04f);
                c.drawRoundRect(top, s * 0.06f, s * 0.06f, paint);
                break;
            }
            case 1: { // 铃铛
                path.reset();
                path.moveTo(cx - s * 0.20f, cy + s * 0.14f);
                path.cubicTo(cx - s * 0.18f, cy - s * 0.20f, cx + s * 0.18f, cy - s * 0.20f,
                        cx + s * 0.20f, cy + s * 0.14f);
                path.close();
                c.drawPath(path, paint);
                c.drawCircle(cx, cy + s * 0.20f, s * 0.055f, paint);
                break;
            }
            case 2: { // 半圆（外观）
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(s * 0.11f);
                c.drawCircle(cx, cy, s * 0.17f, paint);
                paint.setStyle(Paint.Style.FILL);
                path.reset();
                path.addArc(new RectF(cx - s * 0.17f, cy - s * 0.17f, cx + s * 0.17f, cy + s * 0.17f),
                        90, 180);
                path.close();
                c.drawPath(path, paint);
                break;
            }
            case 3: { // 3x3 点阵
                for (int r2 = 0; r2 < 3; r2++) {
                    for (int c2 = 0; c2 < 3; c2++) {
                        c.drawCircle(cx + (c2 - 1) * s * 0.15f, cy + (r2 - 1) * s * 0.15f,
                                s * 0.045f, paint);
                    }
                }
                break;
            }
            case 4: { // 花（墙纸）
                for (int i = 0; i < 6; i++) {
                    double a = Math.PI * 2 * i / 6;
                    c.drawCircle(cx + (float) Math.cos(a) * s * 0.12f,
                            cy + (float) Math.sin(a) * s * 0.12f, s * 0.075f, paint);
                }
                break;
            }
            case 5: { // 显示器
                RectF m = new RectF(cx - s * 0.22f, cy - s * 0.18f, cx + s * 0.22f, cy + s * 0.10f);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(s * 0.075f);
                c.drawRoundRect(m, s * 0.04f, s * 0.04f, paint);
                paint.setStyle(Paint.Style.FILL);
                c.drawRect(cx - s * 0.03f, cy + s * 0.12f, cx + s * 0.03f, cy + s * 0.20f, paint);
                c.drawRect(cx - s * 0.13f, cy + s * 0.18f, cx + s * 0.13f, cy + s * 0.22f, paint);
                break;
            }
            default: { // 辅助功能：人形
                c.drawCircle(cx, cy - s * 0.10f, s * 0.075f, paint);
                path.reset();
                path.moveTo(cx - s * 0.15f, cy + s * 0.20f);
                path.cubicTo(cx - s * 0.15f, cy - s * 0.02f, cx + s * 0.15f, cy - s * 0.02f,
                        cx + s * 0.15f, cy + s * 0.20f);
                path.close();
                c.drawPath(path, paint);
                break;
            }
        }
    }

    private void drawChevrons(Canvas c, int w, int h) {
        paint.reset();
        paint.setAntiAlias(true);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Ui.u(2.2f));
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(0xFF9A9AA2);
        float x = w - Ui.u(16f);
        float up = h * 0.46f;
        float down = h * 0.56f;
        c.drawLine(x - Ui.u(5f), up + Ui.u(4f), x, up - Ui.u(2f), paint);
        c.drawLine(x, up - Ui.u(2f), x + Ui.u(5f), up + Ui.u(4f), paint);
        c.drawLine(x - Ui.u(5f), down - Ui.u(4f), x, down + Ui.u(2f), paint);
        c.drawLine(x, down + Ui.u(2f), x + Ui.u(5f), down - Ui.u(4f), paint);
    }

    @Override
    public boolean onTouch(float x, float y) {
        if (x < Ui.sidebarW()) {
            host.back();
            return true;
        }
        return false;
    }

    @Override
    public boolean onBack() {
        host.back();
        return true;
    }
}
