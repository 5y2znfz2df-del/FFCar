package com.ffcar;

import android.app.Activity;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;

/**
 * FFCar 入口。
 *
 * 强制横屏 + 全屏沉浸 + 常亮 —— 车机上这三件事是必须的。
 */
public class MainActivity extends Activity implements Screen.Host {

    private CarView view;
    private Screen home;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // 全屏 + 常亮
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN,
                WindowManager.LayoutParams.FLAG_FULLSCREEN);
        hideSystemUi();

        view = new CarView(this, this);
        setContentView(view);

        home = new HomeScreen(this);
        view.setScreen(home);
    }

    private void hideSystemUi() {
        View d = getWindow().getDecorView();
        d.setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        // API 30+ 用 insets 控制器，否则 Android 11 之后状态栏会回来盖住左上角
        if (Build.VERSION.SDK_INT >= 30) {
            android.view.WindowInsetsController ctl = getWindow().getInsetsController();
            if (ctl != null) {
                ctl.hide(android.view.WindowInsets.Type.statusBars()
                        | android.view.WindowInsets.Type.navigationBars());
                ctl.setSystemBarsBehavior(
                        android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        }
        // 把手势条也藏掉
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(lp);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        hideSystemUi();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemUi();
    }

    // ------------------------------------------------- Screen.Host --

    @Override
    public void open(Screen s) {
        view.setScreen(s);
    }

    @Override
    public void back() {
        if (view.screen() != home) {
            view.setScreen(home);
        }
    }

    @Override
    public void onBackPressed() {
        Screen s = view == null ? null : view.screen();
        if (s != null && s.onBack()) {
            return;
        }
        if (s != home) {
            view.setScreen(home);
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        Screen s = view == null ? null : view.screen();
        if (s instanceof MapScreen) {
            // 让地图的下载线程停下来
            try {
                java.lang.reflect.Field f = MapScreen.class.getDeclaredField("map");
                f.setAccessible(true);
                ((TileMap) f.get(s)).shutdown();
            } catch (Throwable ignored) {
            }
        }
    }
}
