package com.ffcar;

import android.graphics.Bitmap;
import android.graphics.Canvas;

import java.util.ArrayList;
import java.util.List;

/**
 * 一个界面 = 底图 + 若干玻璃面板 + 前景。
 *
 * 分成三层是因为液态玻璃必须"知道背后是什么"：
 * 先把所有非玻璃内容画进底图 -> 模糊 -> 玻璃面板从模糊图里取样 -> 最后画前景（图标/文字）。
 * 前景压在玻璃上，所以字永远是清晰的，不会被模糊掉。
 */
public abstract class Screen {

    /** 用户点了一下（屏幕坐标） */
    public interface Host {
        void open(Screen s);

        void back();
    }

    private static final List<Glass.Panel> EMPTY = new ArrayList<Glass.Panel>();

    /** 首次显示 / 尺寸变化时调用 */
    public void layout(int w, int h) {
    }

    /** 画底图（壁纸 + 玻璃背后的所有内容） */
    public abstract void drawBase(Canvas c, int w, int h);

    /** 这一屏要用几块玻璃 */
    public List<Glass.Panel> panels(int w, int h) {
        return EMPTY;
    }

    /** 画在玻璃之上的内容（图标、文字） */
    public abstract void drawFront(Canvas c, int w, int h);

    /** 是否每帧都在动（决定要不要每帧重新模糊） */
    public boolean animated() {
        return false;
    }

    /** 触摸；返回 true 表示已消费 */
    public boolean onTouch(float x, float y) {
        return false;
    }

    /** 返回键；返回 true 表示已处理 */
    public boolean onBack() {
        return false;
    }

    /** 需要重绘时通知外面刷新 */
    protected void redraw() {
        CarView.requestFrame();
    }
}
