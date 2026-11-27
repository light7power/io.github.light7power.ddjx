package com.ddjx.mod;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.CopyOnWriteArrayList;

import io.github.libxposed.service.XposedService;
import io.github.libxposed.service.XposedServiceHelper;

/**
 * 模块 App 侧：通过 libxposed/service 绑定 LSPosed 服务，
 * 设置页写 remote preferences 时必须经由它（目标进程里那份是只读的）。
 * <p>
 * 关键点：服务是<b>异步</b>绑定的（XposedProvider 在进程启动后再去连 LSPosed），
 * 打开设置页时 binder 往往还没到，如果只在 onCreate/onResume 查一次 sService，
 * 就会一直显示「未连接」，直到下一次 onResume（切后台再回来）才刷新。
 * 这里把绑定/断开事件主动分发给 UI，页面就能实时从「连接中」变成「已连接」。
 */
public class ModApp extends Application implements XposedServiceHelper.OnServiceListener {

    /** 连接状态回调；true=已连上，false=断开。回调保证在主线程。 */
    public interface ServiceStateListener {
        void onServiceStateChanged(boolean connected);
    }

    private static volatile XposedService sService;
    private static final CopyOnWriteArrayList<ServiceStateListener> sListeners =
            new CopyOnWriteArrayList<>();
    private static final Handler sMain = new Handler(Looper.getMainLooper());

    public static XposedService service() {
        return sService;
    }

    public static boolean isConnected() {
        return sService != null;
    }

    /** 页面 onStart 注册；注册时立即回放一次当前状态，避免绑定回调早于注册而漏掉。 */
    public static void addServiceStateListener(ServiceStateListener l) {
        if (l == null) return;
        if (!sListeners.contains(l)) sListeners.add(l);
        final boolean connected = sService != null;
        sMain.post(() -> l.onServiceStateChanged(connected));
    }

    public static void removeServiceStateListener(ServiceStateListener l) {
        sListeners.remove(l);
    }

    private static void notifyState(final boolean connected) {
        sMain.post(() -> {
            for (ServiceStateListener l : sListeners) {
                l.onServiceStateChanged(connected);
            }
        });
    }

    @Override
    public void onCreate() {
        super.onCreate();
        XposedServiceHelper.registerListener(this);
    }

    /**
     * 重新向 helper 要一次服务：helper 内部有 mCache，
     * 如果 binder 在 registerListener 之前就到了，会在这里补发 onServiceBind。
     * 页面 onCreate / onResume 时若还没连上就调一次，属于幂等操作。
     */
    public void retryBind() {
        XposedServiceHelper.registerListener(this);
    }

    @Override
    public void onServiceBind(XposedService service) {
        sService = service;
        notifyState(true);
    }

    @Override
    public void onServiceDied(XposedService service) {
        if (sService == service) sService = null;
        notifyState(false);
    }
}
