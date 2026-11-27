package com.ddjx.mod;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

/**
 * 目标进程里没有 Activity 引用，走 ActivityThread#currentApplication 拿 Application 再弹 Toast。
 * ActivityThread 是隐藏类，android.jar 里没有，只能反射。
 */
public final class ToastKit {

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile Context sApp;

    private ToastKit() {
    }

    public static void show(final String text) {
        if (text == null || text.isEmpty()) return;
        MAIN.post(() -> {
            try {
                Context ctx = app();
                if (ctx != null) {
                    Toast.makeText(ctx, text, Toast.LENGTH_SHORT).show();
                }
            } catch (Throwable ignored) {
            }
        });
    }

    private static Context app() {
        Context ctx = sApp;
        if (ctx != null) return ctx;
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Object app = at.getMethod("currentApplication").invoke(null);
            if (app instanceof Context) {
                sApp = (Context) app;
                return sApp;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }
}
