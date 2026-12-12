package com.ffcar;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;

import java.util.ArrayList;
import java.util.List;

/**
 * 地图屏：左边大地图，右边三张深色玻璃卡片。
 *
 * 照参考图 2/3 的版式：地图占约 2/3，右边自上而下是
 * ① 转弯指引 / 目的地 ② 正在播放 ③ 日程。
 */
public class MapScreen extends Screen {

    private final Host host;
    private final TileMap map = new TileMap();
    private final List<Glass.Panel> panels = new ArrayList<Glass.Panel>();

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint route = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF r = new RectF();

    private Rect mapRect = new Rect();
    private final RectF card1 = new RectF();
    private final RectF card2 = new RectF();
    private final RectF card3 = new RectF();

    private float downX, downY;
    private boolean dragging;

    public MapScreen(Host host) {
        this.host = host;
        text.setColor(Color.WHITE);
        route.setStyle(Paint.Style.STROKE);
        route.setStrokeCap(Paint.Cap.ROUND);
        route.setStrokeJoin(Paint.Join.ROUND);
        route.setColor(0xFF2F7BE8);
    }

    @Override
    public void layout(int w, int h) {
        float sb = Ui.sidebarW();
        float gap = Ui.u(10f);
        float rightW = Math.min(Ui.u(230f), (w - sb) * 0.34f);
        float rightL = w - rightW - Ui.u(12f);
        float top = Ui.u(12f);
        float bottom = h - Ui.u(12f);

        mapRect.set((int) (sb + Ui.u(12f)), (int) top,
                (int) (rightL - Ui.u(12f)), (int) bottom);

        float ch = (bottom - top - gap * 2f) / 3f;
        card1.set(rightL, top, w - Ui.u(12f), top + ch);
        card2.set(rightL, top + ch + gap, w - Ui.u(12f), top + ch * 2 + gap);
        card3.set(rightL, top + ch * 2 + gap * 2, w - Ui.u(12f), bottom);

        panels.clear();
        panels.add(Sidebar.darkGlass(h));
        panels.add(dark(card1));
        panels.add(dark(card2));
        panels.add(dark(card3));

        route.setStrokeWidth(Ui.u(9f));
    }

    private Glass.Panel dark(RectF b) {
        return new Glass.Panel(b.left, b.top, b.right, b.bottom)
                .radius(Ui.u(20f))
                .tint(0xFF141419, 0.72f)
                .depth(Ui.u(16f), Ui.u(34f));
    }

    @Override
    public List<Glass.Panel> panels(int w, int h) {
        return panels;
    }

    @Override
    public void drawBase(Canvas c, int w, int h) {
        // 深色底，做出"夜间地图"的感觉
        paint.reset();
        paint.setAntiAlias(true);
        paint.setShader(new LinearGradient(0, 0, 0, h, 0xFF20242A, 0xFF12151A,
                Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, paint);
        paint.setShader(null);

        map.draw(c, mapRect);

        // 注意：不要在真实地图上压暗色蒙层 —— 高德瓦片本身就是浅色底 + 白色道路，
        // 压 16% 黑会把道路和底色的亮度差从 ~10 压到看不出来（踩过）。
        // 需要压暗时只压"没有瓦片"的兜底区域，别动真实瓦片。

        drawRoute(c);
    }

    /** 一条演示路线：从地图下方弯到上方，带个终点箭头 */
    private void drawRoute(Canvas c) {
        float l = mapRect.left, t = mapRect.top;
        float w = mapRect.width(), h = mapRect.height();

        path.reset();
        path.moveTo(l + w * 0.46f, t + h * 1.02f);
        path.cubicTo(l + w * 0.42f, t + h * 0.72f, l + w * 0.62f, t + h * 0.58f,
                l + w * 0.52f, t + h * 0.38f);
        path.cubicTo(l + w * 0.44f, t + h * 0.20f, l + w * 0.50f, t + h * 0.06f,
                l + w * 0.47f, t - h * 0.05f);

        // 外描边（深色），压在地图上更清楚
        Paint outer = new Paint(route);
        outer.setColor(0x66000000);
        outer.setStrokeWidth(route.getStrokeWidth() + Ui.u(5f));
        c.drawPath(path, outer);
        c.drawPath(path, route);

        // 当前位置：蓝色圆点 + 白圈
        paint.reset();
        paint.setAntiAlias(true);
        paint.setColor(0xFFFFFFFF);
        c.drawCircle(l + w * 0.46f, t + h * 0.62f, Ui.u(9f), paint);
        paint.setColor(0xFF2F7BE8);
        c.drawCircle(l + w * 0.46f, t + h * 0.62f, Ui.u(6f), paint);
    }

    @Override
    public void drawFront(Canvas c, int w, int h) {
        Sidebar.draw(c, w, h, "Maps");

        // ---- 卡片 1：转弯指引 ----
        float pad = Ui.u(14f);
        paint.reset();
        paint.setAntiAlias(true);
        paint.setColor(0xFF3A3A42);
        c.drawCircle(card1.left + pad + Ui.u(15f), card1.centerY(), Ui.u(15f), paint);
        // 右转箭头
        paint.setColor(Color.WHITE);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Ui.u(2.4f));
        paint.setStrokeCap(Paint.Cap.ROUND);
        float ax = card1.left + pad + Ui.u(15f);
        float ay = card1.centerY();
        c.drawLine(ax - Ui.u(6f), ay, ax + Ui.u(5f), ay, paint);
        c.drawLine(ax + Ui.u(5f), ay, ax + Ui.u(1f), ay - Ui.u(4f), paint);
        c.drawLine(ax + Ui.u(5f), ay, ax + Ui.u(1f), ay + Ui.u(4f), paint);
        paint.setStyle(Paint.Style.FILL);

        text.setTextAlign(Paint.Align.LEFT);
        text.setColor(Color.WHITE);
        text.setTextSize(Ui.u(15f));
        c.drawText("Start on S Lincoln St", card1.left + pad + Ui.u(38f),
                card1.centerY() - Ui.u(1f), text);
        text.setTextSize(Ui.u(11f));
        text.setColor(0xAAFFFFFF);
        c.drawText("1 hr 12 min · 32 mi", card1.left + pad + Ui.u(38f),
                card1.centerY() + Ui.u(16f), text);

        // ---- 卡片 2：正在播放 ----
        float s = Math.min(card2.height() - Ui.u(24f), Ui.u(46f));
        float ctrlR = Ui.u(15f);
        float btn1 = card2.right - pad - ctrlR;
        float btn2 = btn1 - ctrlR * 2f - Ui.u(10f);

        Icons.draw(c, Icons.MUSIC, card2.left + pad + s / 2f, card2.centerY(), s);
        text.setColor(0xAAFFFFFF);
        text.setTextSize(Ui.u(10.5f));
        c.drawText("正在播放", card2.left + pad + s + Ui.u(10f), card2.centerY() - Ui.u(9f), text);
        text.setColor(Color.WHITE);
        text.setTextSize(Ui.u(13f));
        c.drawText("Block Party", card2.left + pad + s + Ui.u(10f), card2.centerY() + Ui.u(10f), text);

        // 按钮靠右固定间距，别压到文字
        drawCtrl(c, btn1, card2.centerY(), ctrlR, false);
        drawCtrl(c, btn2, card2.centerY(), ctrlR, true);

        // ---- 卡片 3：日程 ----
        paint.reset();
        paint.setAntiAlias(true);
        paint.setColor(0xFFF7F7F9);
        r.set(card3.left + pad, card3.centerY() - s / 2f, card3.left + pad + s, card3.centerY() + s / 2f);
        c.drawRoundRect(r, Ui.u(10f), Ui.u(10f), paint);
        text.setColor(0xFFE23B3B);
        text.setTextSize(Ui.u(8.5f));
        text.setTextAlign(Paint.Align.CENTER);
        c.drawText("WED", r.centerX(), r.top + Ui.u(13f), text);
        text.setColor(0xFF1C1C1E);
        text.setTextSize(Ui.u(22f));
        c.drawText("31", r.centerX(), r.bottom - Ui.u(8f), text);
        text.setTextAlign(Paint.Align.LEFT);

        text.setColor(Color.WHITE);
        text.setTextSize(Ui.u(13f));
        c.drawText("Test CarPlay", card3.left + pad + s + Ui.u(12f), card3.centerY() - Ui.u(4f), text);
        text.setColor(0xAAFFFFFF);
        text.setTextSize(Ui.u(10.5f));
        c.drawText("3:00 – 4:00 PM", card3.left + pad + s + Ui.u(12f), card3.centerY() + Ui.u(13f), text);
    }

    private void drawCtrl(Canvas c, float cx, float cy, float size, boolean next) {
        paint.reset();
        paint.setAntiAlias(true);
        paint.setColor(0xFF3A3A42);
        c.drawCircle(cx, cy, size, paint);
        paint.setColor(Color.WHITE);
        paint.setStyle(Paint.Style.FILL);
        if (next) {
            float tw = size * 0.62f;
            path.reset();
            path.moveTo(cx - tw * 0.36f, cy - tw * 0.5f);
            path.lineTo(cx + tw * 0.16f, cy);
            path.lineTo(cx - tw * 0.36f, cy + tw * 0.5f);
            path.close();
            c.drawPath(path, paint);
            c.drawRect(cx + tw * 0.20f, cy - tw * 0.5f, cx + tw * 0.34f, cy + tw * 0.5f, paint);
        } else {
            c.drawRect(cx - size * 0.20f, cy - size * 0.30f,
                    cx - size * 0.06f, cy + size * 0.30f, paint);
            c.drawRect(cx + size * 0.06f, cy - size * 0.30f,
                    cx + size * 0.20f, cy + size * 0.30f, paint);
        }
    }

    @Override
    public boolean animated() {
        return dragging;
    }

    @Override
    public boolean onTouch(float x, float y) {
        if (x < Ui.sidebarW()) {
            host.back();
            return true;
        }
        if (mapRect.contains((int) x, (int) y)) {
            if (downX == 0 && downY == 0) {
                downX = x;
                downY = y;
                dragging = true;
                return true;
            }
            map.panBy(x - downX, y - downY);
            downX = x;
            downY = y;
            redraw();
            return true;
        }
        return false;
    }

    /** 外部在 ACTION_UP 时调用，结束拖拽 */
    public void endDrag() {
        downX = 0;
        downY = 0;
        dragging = false;
    }

    @Override
    public boolean onBack() {
        host.back();
        return true;
    }
}
