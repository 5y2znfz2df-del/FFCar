package com.ffcar;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;

import java.util.ArrayList;
import java.util.List;

/** 还没接入的 App：显示图标 + 名字 + 一句提示，配一张玻璃卡片 */
public class PlaceholderScreen extends Screen {

    private final int type;
    private final Host host;
    private final List<Glass.Panel> panels = new ArrayList<Glass.Panel>();

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF card = new RectF();

    public PlaceholderScreen(int type, Host host) {
        this.type = type;
        this.host = host;
        text.setTextAlign(Paint.Align.CENTER);
        text.setColor(Color.WHITE);
    }

    @Override
    public void layout(int w, int h) {
        float sb = Ui.sidebarW();
        float cw = Math.min(Ui.u(420f), (w - sb) * 0.62f);
        float ch = Math.min(Ui.u(200f), h * 0.52f);
        float cx = sb + (w - sb) * 0.5f;
        float cy = h * 0.5f;
        card.set(cx - cw / 2f, cy - ch / 2f, cx + cw / 2f, cy + ch / 2f);

        panels.clear();
        panels.add(new Glass.Panel(0, 0, sb, h).radius(0f).tint(0xFFFFFFFF, 0.20f)
                .depth(Ui.u(20f), Ui.u(40f)));
        panels.add(new Glass.Panel(card.left, card.top, card.right, card.bottom)
                .radius(Ui.u(26f)).tint(0xFFFFFFFF, 0.30f).depth(Ui.u(20f), Ui.u(42f)));
    }

    @Override
    public List<Glass.Panel> panels(int w, int h) {
        return panels;
    }

    @Override
    public void drawBase(Canvas c, int w, int h) {
        Wallpaper.draw(c, w, h);
    }

    @Override
    public void drawFront(Canvas c, int w, int h) {
        Sidebar.draw(c, w, h, Icons.NAMES[type]);
        float cx = card.centerX();
        text.setTextSize(Ui.u(15f));
        text.setColor(0xCCFFFFFF);
        c.drawText("该应用尚未接入", cx, card.centerY() - Ui.u(6f), text);

        text.setTextSize(Ui.u(11.5f));
        text.setColor(0x99FFFFFF);
        c.drawText("返回主屏点左上角，或按返回键", cx, card.centerY() + Ui.u(20f), text);

        // 中间放个大图标
        Icons.draw(c, type, cx, card.top + Ui.u(58f), Ui.u(56f));
        text.setTextSize(Ui.u(17f));
        text.setColor(Color.WHITE);
        c.drawText(Icons.NAMES[type], cx, card.top + Ui.u(102f), text);
    }

    @Override
    public boolean onTouch(float x, float y) {
        // 点左上角空白区域返回
        if (x < Ui.sidebarW() + Ui.u(12f) && y < Ui.u(40f)) {
            host.back();
            return true;
        }
        host.back();
        return true;
    }

    @Override
    public boolean onBack() {
        host.back();
        return true;
    }
}
