package com.ddjx.mod;

import android.util.Log;

import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam;
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam;

/**
 * 模块入口。
 * <p>
 * libxposed API 102 约定：入口类继承 {@link XposedModule}，由 META-INF/xposed/java_init.list 指定；
 * 框架会在 <em>onModuleLoaded</em> 之前自动 attachFramework，因此所有初始化都必须放在回调里。
 * <p>
 * 目标：cn.ddegame.ddapp（dddj.apk，4.7.3）。
 */
public class ModEntry extends XposedModule {

    public static final String TAG = "DDDJMod";
    public static final String TARGET_PKG = "cn.ddegame.ddapp";

    /** 与模块设置页共用同一个 remote preferences 组。 */
    public static final String PREF_GROUP = "dddj";

    @Override
    public void onModuleLoaded(ModuleLoadedParam param) {
        log(Log.INFO, TAG, "onModuleLoaded process=" + param.getProcessName()
                + " framework=" + getFrameworkName() + "/" + getFrameworkVersionCode()
                + " api=" + getApiVersion());
    }

    @Override
    public void onPackageReady(PackageReadyParam param) {
        if (!TARGET_PKG.equals(param.getPackageName())) {
            return;
        }
        try {
            Config cfg = Config.read(this);
            if (!cfg.enabled) {
                log(Log.INFO, TAG, "模块已在设置页关闭，跳过注入");
                return;
            }
            ClassLoader cl = param.getClassLoader();
            ProfileHooks.install(this, cl, cfg);
            WalletHooks.install(this, cl, cfg);
            RevokeHooks.install(this, cl, cfg);
            log(Log.INFO, TAG, "注入完成：profile/wallet/revoke");
        } catch (Throwable t) {
            log(Log.ERROR, TAG, "注入失败", t);
        }
    }
}
