package com.ffcar.shell;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;

/**
 * 所有 App 图标都用 Canvas 现画，不塞 PNG 资源。
 *
 * 好处：任意分辨率都清晰、APK 体积小、配色能跟着主题走。
 * 画法是 Apple 那套"圆角方块 + 渐变底 + 白色字形"。
 */
public final class Icons {

    public static final int PHONE = 0;
    public static final int MUSIC = 1;
    public static final int MAPS = 2;
    public static final int MESSAGES = 3;
    public static final int NOW_PLAYING = 4;
    public static final int PODCASTS = 5;
    public static final int AUDIOBOOKS = 6;
    public static final int NEWS = 7;
    public static final int CALENDAR = 8;
    public static final int SETTINGS = 9;
    public static final int RADIO = 10;
    public static final int WEATHER = 11;
    public static final int CAR = 12;
    public static final int STOP = 13;

    public static final String[] NAMES = {
            "Phone", "Music", "Maps", "Messages", "Now Playing",
            "Podcasts", "Audiobooks", "News", "Calendar", "Settings",
            "Radio", "Weather", "Car", "Stop"
    };

    private static final RectF R = new RectF();
    private static final Paint P = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Path PATH = new Path();

    private Icons() {
    }

    /** 在 (cx,cy) 处画一个边长 size 的图标 */
    public static void draw(Canvas c, int type, float cx, float cy, float size) {
        float hs = size / 2f;
        R.set(cx - hs, cy - hs, cx + hs, cy + hs);
        float radius = size * 0.205f;   // 参考图的圆角比 Apple 标准略小

        // 投影：参考图里图标是"浮"在壁纸上的，没有这一层会明显发平。
        // 没有便宜的高斯，就用两层递增的偏移模拟软一点。
        P.reset();
        P.setAntiAlias(true);
        P.setColor(0x26000000);
        c.drawRoundRect(cx - hs + size * 0.012f, cy - hs + size * 0.045f,
                cx + hs + size * 0.012f, cy + hs + size * 0.045f,
                radius, radius, P);
        P.setColor(0x1F000000);
        c.drawRoundRect(cx - hs, cy - hs + size * 0.022f,
                cx + hs, cy + hs + size * 0.022f,
                radius, radius, P);

        switch (type) {
            case PHONE:      base(c, R, radius, 0xFF63D471, 0xFF3FB85C); break;
            case MUSIC:      base(c, R, radius, 0xFFFB5B7A, 0xFFE8314F); break;
            case MAPS:       mapsIcon(c, R, radius); break;
            case MESSAGES:   base(c, R, radius, 0xFF6BE07B, 0xFF29B84A); break;
            case NOW_PLAYING:base(c, R, radius, 0xFFFFFFFF, 0xFFEDEDF0); break;
            case PODCASTS:   base(c, R, radius, 0xFFC86BF0, 0xFF8E3ED8); break;
            case AUDIOBOOKS: base(c, R, radius, 0xFFFFA733, 0xFFF27C12); break;
            case NEWS:       base(c, R, radius, 0xFFFFFFFF, 0xFFE9E9EE); break;
            case CALENDAR:   base(c, R, radius, 0xFFFFFFFF, 0xFFF2F2F5); break;
            case SETTINGS:   base(c, R, radius, 0xFFB9BEC6, 0xFF8C929C); break;
            case RADIO:      base(c, R, radius, 0xFFFF7A9A, 0xFFE2446A); break;
            case WEATHER:    base(c, R, radius, 0xFF5EC8F5, 0xFF2E8FE0); break;
            case CAR:        base(c, R, radius, 0xFF6D7684, 0xFF464E5A); break;
            case STOP:       base(c, R, radius, 0xFFFF6B6B, 0xFFD93B3B); break;
            default:         base(c, R, radius, 0xFFAAAAAA, 0xFF888888); break;
        }

        // 字形统一用白色（白底图标用彩色字形）
        float u = size;
        switch (type) {
            case PHONE:      glyphPhone(c, cx, cy, u); break;
            case MUSIC:      glyphMusic(c, cx, cy, u); break;
            case MESSAGES:   glyphBubble(c, cx, cy, u, Color.WHITE); break;
            case NOW_PLAYING:glyphBars(c, cx, cy, u); break;
            case PODCASTS:   glyphPodcast(c, cx, cy, u); break;
            case AUDIOBOOKS: glyphBook(c, cx, cy, u); break;
            case NEWS:       glyphNews(c, cx, cy, u); break;
            case CALENDAR:   glyphCalendar(c, cx, cy, u); break;
            case SETTINGS:   glyphGear(c, cx, cy, u); break;
            case RADIO:      glyphRadio(c, cx, cy, u); break;
            case WEATHER:    glyphWeather(c, cx, cy, u); break;
            case CAR:        glyphCar(c, cx, cy, u); break;
            case STOP:       glyphPower(c, cx, cy, u); break;
            default: break;
        }
    }

    /** 渐变圆角底 */
    private static void base(Canvas c, RectF r, float radius, int top, int bottom) {
        P.reset();
        P.setAntiAlias(true);
        P.setShader(new LinearGradient(r.left, r.top, r.left, r.bottom, top, bottom, Shader.TileMode.CLAMP));
        c.drawRoundRect(r, radius, radius, P);
        P.setShader(null);
    }

    // ------------------------------------------------------------ 字形 --

    private static Paint stroke(float w) {
        P.reset();
        P.setAntiAlias(true);
        P.setStyle(Paint.Style.STROKE);
        P.setStrokeWidth(w);
        P.setStrokeCap(Paint.Cap.ROUND);
        P.setStrokeJoin(Paint.Join.ROUND);
        P.setColor(Color.WHITE);
        return P;
    }

    private static Paint fill(int color) {
        P.reset();
        P.setAntiAlias(true);
        P.setStyle(Paint.Style.FILL);
        P.setColor(color);
        return P;
    }

    /** 电话：斜放的话筒（横杆 + 两端圆头，整体转 -45 度） */
    private static void glyphPhone(Canvas c, float cx, float cy, float u) {
        float s = u;
        c.save();
        c.rotate(-45f, cx, cy);
        P.reset();
        P.setAntiAlias(true);
        P.setStyle(Paint.Style.FILL);
        P.setColor(Color.WHITE);
        // 横杆
        c.drawRoundRect(cx - 0.235f * s, cy - 0.055f * s, cx + 0.235f * s, cy + 0.055f * s,
                0.055f * s, 0.055f * s, P);
        // 两端圆头
        c.drawCircle(cx - 0.225f * s, cy, 0.105f * s, P);
        c.drawCircle(cx + 0.225f * s, cy, 0.105f * s, P);
        // 中间挖两个小凹口，看起来更像听筒
        P.setColor(0xFF3FB85C);
        c.drawCircle(cx - 0.115f * s, cy, 0.045f * s, P);
        c.drawCircle(cx + 0.115f * s, cy, 0.045f * s, P);
        c.restore();
    }
    /** 音乐：八分音符 */
    private static void glyphMusic(Canvas c, float cx, float cy, float u) {
        float s = u;
        P.reset();
        P.setAntiAlias(true);
        P.setStyle(Paint.Style.FILL);
        P.setColor(Color.WHITE);
        c.drawCircle(cx - 0.085f * s, cy + 0.145f * s, 0.10f * s, P);
        // 符干
        c.drawRoundRect(cx + 0.005f * s, cy - 0.235f * s, cx + 0.045f * s, cy + 0.145f * s,
                0.02f * s, 0.02f * s, P);
        // 符尾
        PATH.reset();
        PATH.moveTo(cx + 0.045f * s, cy - 0.235f * s);
        PATH.cubicTo(cx + 0.20f * s, cy - 0.19f * s, cx + 0.205f * s, cy - 0.06f * s,
                cx + 0.115f * s, cy + 0.005f * s);
        PATH.cubicTo(cx + 0.185f * s, cy - 0.10f * s, cx + 0.16f * s, cy - 0.17f * s,
                cx + 0.045f * s, cy - 0.175f * s);
        PATH.close();
        c.drawPath(PATH, P);
    }

    /** 地图：绿色陆地 + 蓝色水 + 黄色路 + 一个定位点 */
    private static void mapsIcon(Canvas c, RectF r, float radius) {
        c.save();
        c.clipPath(roundPath(r, radius));
        P.reset();
        P.setAntiAlias(true);
        P.setColor(0xFFEFF3E7);
        c.drawRect(r, P);

        // 左侧绿地
        PATH.reset();
        PATH.moveTo(r.left, r.top);
        PATH.lineTo(r.left + r.width() * 0.46f, r.top);
        PATH.lineTo(r.left + r.width() * 0.30f, r.bottom);
        PATH.lineTo(r.left, r.bottom);
        PATH.close();
        P.setColor(0xFFA8D97A);
        c.drawPath(PATH, P);

        // 中间水域
        PATH.reset();
        PATH.moveTo(r.left + r.width() * 0.46f, r.top);
        PATH.lineTo(r.left + r.width() * 0.78f, r.top);
        PATH.lineTo(r.left + r.width() * 0.62f, r.bottom);
        PATH.lineTo(r.left + r.width() * 0.30f, r.bottom);
        PATH.close();
        P.setColor(0xFF7EC8F0);
        c.drawPath(PATH, P);

        // 黄色路
        P.setColor(0xFFF7CE4A);
        P.setStyle(Paint.Style.STROKE);
        P.setStrokeWidth(r.width() * 0.075f);
        PATH.reset();
        PATH.moveTo(r.left + r.width() * 0.10f, r.bottom);
        PATH.cubicTo(r.left + r.width() * 0.42f, r.bottom - r.height() * 0.42f,
                r.left + r.width() * 0.60f, r.top + r.height() * 0.30f,
                r.left + r.width() * 0.80f, r.top);
        c.drawPath(PATH, P);

        // 定位点
        P.setStyle(Paint.Style.FILL);
        P.setColor(0xFF2F7BE8);
        c.drawCircle(r.left + r.width() * 0.52f, r.top + r.height() * 0.44f, r.width() * 0.115f, P);
        P.setColor(Color.WHITE);
        c.drawCircle(r.left + r.width() * 0.52f, r.top + r.height() * 0.44f, r.width() * 0.048f, P);
        c.restore();
    }

    /** 消息：白色对话气泡 */
    private static void glyphBubble(Canvas c, float cx, float cy, float u, int color) {
        float s = u;
        P.reset();
        P.setAntiAlias(true);
        P.setStyle(Paint.Style.FILL);
        P.setColor(color);
        RectF b = new RectF(cx - 0.27f * s, cy - 0.21f * s, cx + 0.27f * s, cy + 0.14f * s);
        c.drawRoundRect(b, 0.13f * s, 0.13f * s, P);
        PATH.reset();
        PATH.moveTo(cx - 0.10f * s, cy + 0.12f * s);
        PATH.lineTo(cx - 0.02f * s, cy + 0.27f * s);
        PATH.lineTo(cx + 0.04f * s, cy + 0.12f * s);
        PATH.close();
        c.drawPath(PATH, P);
    }

    /** 正在播放：四根高低不同的柱子（粉->橙） */
    private static void glyphBars(Canvas c, float cx, float cy, float u) {
        float s = u;
        P.reset();
        P.setAntiAlias(true);
        P.setShader(new LinearGradient(cx - 0.3f * s, cy, cx + 0.3f * s, cy,
                0xFFF45B8E, 0xFFFF9F45, Shader.TileMode.CLAMP));
        float[] hs = {0.20f, 0.34f, 0.26f, 0.40f};
        float bw = 0.075f * s;
        float gap = 0.105f * s;
        float x = cx - (bw * 4 + gap * 3) / 2f;
        for (float hh : hs) {
            float top = cy - hh * s;
            c.drawRoundRect(x, top, x + bw, cy + hh * s, bw / 2f, bw / 2f, P);
            x += bw + gap;
        }
        P.setShader(null);
    }

    /** 播客：同心圆弧 + 中间的点 */
    private static void glyphPodcast(Canvas c, float cx, float cy, float u) {
        float s = u;
        for (int i = 0; i < 3; i++) {
            stroke(0.055f * s);
            P.setColor(0xFFFFFFFF);
            P.setAlpha(i == 0 ? 255 : (i == 1 ? 210 : 150));
            float rad = (0.13f + i * 0.075f) * s;
            RectF arc = new RectF(cx - rad, cy - rad, cx + rad, cy + rad);
            c.drawArc(arc, -60, 120, false, P);
        }
        fill(Color.WHITE);
        P.setAlpha(255);
        c.drawCircle(cx, cy - 0.05f * s, 0.075f * s, P);
        // 底座
        c.drawRoundRect(cx - 0.035f * s, cy + 0.03f * s, cx + 0.035f * s,
                cy + 0.17f * s, 0.035f * s, 0.035f * s, P);
    }

    /** 有声书：一本打开的书 */
    private static void glyphBook(Canvas c, float cx, float cy, float u) {
        float s = u;
        P.reset();
        P.setAntiAlias(true);
        P.setStyle(Paint.Style.FILL);
        P.setColor(Color.WHITE);
        // 左页
        PATH.reset();
        PATH.moveTo(cx - 0.30f * s, cy - 0.19f * s);
        PATH.lineTo(cx - 0.02f * s, cy - 0.12f * s);
        PATH.lineTo(cx - 0.02f * s, cy + 0.20f * s);
        PATH.lineTo(cx - 0.30f * s, cy + 0.12f * s);
        PATH.close();
        c.drawPath(PATH, P);
        // 右页
        PATH.reset();
        PATH.moveTo(cx + 0.30f * s, cy - 0.19f * s);
        PATH.lineTo(cx + 0.02f * s, cy - 0.12f * s);
        PATH.lineTo(cx + 0.02f * s, cy + 0.20f * s);
        PATH.lineTo(cx + 0.30f * s, cy + 0.12f * s);
        PATH.close();
        c.drawPath(PATH, P);
    }

    /** 新闻：白色底 + 红色飘带 */
    private static void glyphNews(Canvas c, float cx, float cy, float u) {
        float s = u;
        P.reset();
        P.setAntiAlias(true);
        P.setStyle(Paint.Style.STROKE);
        P.setStrokeWidth(0.075f * s);
        P.setColor(0xFFF03B3B);
        // 一条从左下升到右上的红色弧 + 左下角的点，像 Apple News 那个红色笔画
        PATH.reset();
        PATH.moveTo(cx - 0.26f * s, cy + 0.17f * s);
        PATH.cubicTo(cx - 0.20f * s, cy - 0.12f * s, cx + 0.04f * s, cy - 0.26f * s,
                cx + 0.26f * s, cy - 0.16f * s);
        c.drawPath(PATH, P);
        P.setStyle(Paint.Style.FILL);
        c.drawCircle(cx - 0.20f * s, cy + 0.16f * s, 0.062f * s, P);
    }

    /** 日历：白色卡片 + 红色星期 + 黑色日期 */
    private static void glyphCalendar(Canvas c, float cx, float cy, float u) {
        float s = u;
        P.reset();
        P.setAntiAlias(true);
        P.setStyle(Paint.Style.FILL);
        P.setColor(0xFFF03B3B);
        P.setTextAlign(Paint.Align.CENTER);
        P.setTextSize(0.155f * s);
        c.drawText("Tue", cx, cy - 0.13f * s, P);
        P.setColor(0xFF1C1C1E);
        P.setTextSize(0.52f * s);
        c.drawText("1", cx, cy + 0.26f * s, P);
        P.setTextAlign(Paint.Align.LEFT);
    }

    /** 设置：齿轮 */
    private static void glyphGear(Canvas c, float cx, float cy, float u) {
        float s = u;
        stroke(0.085f * s);
        P.setColor(Color.WHITE);
        c.drawCircle(cx, cy, 0.155f * s, P);
        // 8 个齿
        float inner = 0.155f * s;
        float outer = 0.255f * s;
        for (int i = 0; i < 8; i++) {
            double a = Math.PI * 2 * i / 8;
            float x1 = cx + (float) Math.cos(a) * inner;
            float y1 = cy + (float) Math.sin(a) * inner;
            float x2 = cx + (float) Math.cos(a) * outer;
            float y2 = cy + (float) Math.sin(a) * outer;
            c.drawLine(x1, y1, x2, y2, P);
        }
    }

    /** 侧边栏的小图标：只画字形，不要底色 */
    public static void mini(Canvas c, int type, float cx, float cy, float size) {
        float u = size;
        switch (type) {
            case MAPS: {
                // 小图标直接缩小整张地图
                draw(c, MAPS, cx, cy, size);
                break;
            }
            case MUSIC: {
                base(c, new RectF(cx - size / 2, cy - size / 2, cx + size / 2, cy + size / 2),
                        size * 0.235f, 0xFFFB5B7A, 0xFFE8314F);
                glyphMusic(c, cx, cy, u);
                break;
            }
            case PHONE: {
                base(c, new RectF(cx - size / 2, cy - size / 2, cx + size / 2, cy + size / 2),
                        size * 0.235f, 0xFF63D471, 0xFF3FB85C);
                glyphPhone(c, cx, cy, u);
                break;
            }
            default: break;
        }
    }

    /** 收音机：天线 + 机身 + 刻度 */
    private static void glyphRadio(Canvas c, float cx, float cy, float u) {
        float s = u;
        stroke(0.06f * s);
        P.setColor(Color.WHITE);
        // 天线
        c.drawLine(cx + 0.16f * s, cy - 0.10f * s, cx + 0.26f * s, cy - 0.26f * s, P);
        // 机身
        P.setStyle(Paint.Style.FILL);
        RectF body = new RectF(cx - 0.26f * s, cy - 0.10f * s, cx + 0.20f * s, cy + 0.18f * s);
        c.drawRoundRect(body, 0.05f * s, 0.05f * s, P);
        // 喇叭网（几条短线，用底色挖出来）
        P.setColor(0xFFE2446A);
        for (int i = 0; i < 3; i++) {
            float y = cy - 0.03f * s + i * 0.07f * s;
            c.drawRect(cx - 0.20f * s, y, cx - 0.05f * s, y + 0.018f * s, P);
        }
        c.drawCircle(cx + 0.11f * s, cy + 0.06f * s, 0.045f * s, P);
    }

    /** 天气：太阳 + 云 */
    private static void glyphWeather(Canvas c, float cx, float cy, float u) {
        float s = u;
        // 太阳
        P.reset();
        P.setAntiAlias(true);
        P.setStyle(Paint.Style.FILL);
        P.setColor(0xFFFFD34D);
        c.drawCircle(cx - 0.10f * s, cy - 0.10f * s, 0.11f * s, P);
        // 云
        P.setColor(Color.WHITE);
        c.drawCircle(cx - 0.02f * s, cy + 0.06f * s, 0.10f * s, P);
        c.drawCircle(cx + 0.10f * s, cy + 0.02f * s, 0.13f * s, P);
        c.drawCircle(cx + 0.20f * s, cy + 0.09f * s, 0.09f * s, P);
        c.drawRect(cx - 0.02f * s, cy + 0.06f * s, cx + 0.20f * s, cy + 0.18f * s, P);
    }

    /** 车辆：车头剪影 */
    private static void glyphCar(Canvas c, float cx, float cy, float u) {
        float s = u;
        P.reset();
        P.setAntiAlias(true);
        P.setStyle(Paint.Style.FILL);
        P.setColor(Color.WHITE);
        c.drawRoundRect(cx - 0.28f * s, cy - 0.06f * s, cx + 0.28f * s, cy + 0.16f * s,
                0.06f * s, 0.06f * s, P);
        c.drawRoundRect(cx - 0.17f * s, cy - 0.22f * s, cx + 0.17f * s, cy - 0.04f * s,
                0.06f * s, 0.06f * s, P);
        P.setColor(0xFF464E5A);
        c.drawRoundRect(cx - 0.13f * s, cy - 0.18f * s, cx + 0.13f * s, cy - 0.08f * s,
                0.04f * s, 0.04f * s, P);
        P.setColor(Color.WHITE);
        c.drawRoundRect(cx - 0.26f * s, cy + 0.14f * s, cx - 0.14f * s, cy + 0.22f * s,
                0.03f * s, 0.03f * s, P);
        c.drawRoundRect(cx + 0.14f * s, cy + 0.14f * s, cx + 0.26f * s, cy + 0.22f * s,
                0.03f * s, 0.03f * s, P);
    }

    /** 电源符号：断口圆弧 + 竖线（表示停止/断开） */
    private static void glyphPower(Canvas c, float cx, float cy, float u) {
        float s = u;
        P.reset();
        P.setAntiAlias(true);
        P.setStyle(Paint.Style.STROKE);
        P.setStrokeWidth(0.085f * s);
        P.setStrokeCap(Paint.Cap.ROUND);
        P.setColor(Color.WHITE);
        float r = 0.20f * s;
        RectF arc = new RectF(cx - r, cy - r + 0.02f * s, cx + r, cy + r + 0.02f * s);
        c.drawArc(arc, -50, 280, false, P);
        c.drawLine(cx, cy - 0.26f * s, cx, cy - 0.02f * s, P);
        P.setStyle(Paint.Style.FILL);
    }

    private static Path roundPath(RectF r, float radius) {
        Path p = new Path();
        p.addRoundRect(r, radius, radius, Path.Direction.CW);
        return p;
    }
}
