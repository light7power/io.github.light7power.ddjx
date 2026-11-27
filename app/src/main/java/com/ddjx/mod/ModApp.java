package com.ddjx.mod;

import android.app.Application;

import io.github.libxposed.service.XposedService;
import io.github.libxposed.service.XposedServiceHelper;

/**
 * 模块 App 侧：通过 libxposed/service 绑定 LSPosed 服务，
 * 设置页写 remote preferences 时必须经由它（目标进程里那份是只读的）。
 */
public class ModApp extends Application implements XposedServiceHelper.OnServiceListener {

    private static volatile XposedService sService;

    public static XposedService service() {
        return sService;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        XposedServiceHelper.registerListener(this);
    }

    @Override
    public void onServiceBind(XposedService service) {
        sService = service;
    }

    @Override
    public void onServiceDied(XposedService service) {
        sService = null;
    }
}
