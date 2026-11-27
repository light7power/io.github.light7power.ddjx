package com.ddjx.mod;

import android.util.Log;

import java.lang.reflect.Method;

import io.github.libxposed.api.XposedModule;

/**
 * 功能 1（资产部分）：钻石 / 猫粮。
 * <p>
 * DexSQL 定位结果：
 * - 钱包单例 cn.meetalk.baselib.manager.a#b() / #d(DiamondBalanceBean)；
 * - 接口层 cn.meetalk.core.api.user.UserApi 返回 DiamondBalanceBean 的方法（含 lambda$getUserAccount$1）；
 * 字段语义：DiamondBalance=钻石，RevenueBalance=猫粮（提现页 WithdrawActivity、收益页 IncomeActivity 都读它）。
 */
public final class WalletHooks {

    private static final String CLS_BEAN = "cn.meetalk.baselib.data.entity.user.DiamondBalanceBean";
    private static final String CLS_WALLET_MANAGER = "cn.meetalk.baselib.manager.a";
    private static final String CLS_USER_API = "cn.meetalk.core.api.user.UserApi";

    private WalletHooks() {
    }

    public static void install(XposedModule mod, ClassLoader cl, Config cfg) {
        if (cfg.diamond.isEmpty() && cfg.maoliang.isEmpty()) {
            return;
        }
        Class<?> bean = HookKit.load(cl, CLS_BEAN);
        if (bean == null) {
            mod.log(Log.ERROR, ModEntry.TAG, "找不到 " + CLS_BEAN + "，跳过资产改写");
            return;
        }

        // 钱包单例 getter
        Class<?> mgr = HookKit.load(cl, CLS_WALLET_MANAGER);
        Method getter = HookKit.find(mgr, "b", 0);
        if (getter != null && getter.getReturnType() == bean) {
            mod.hook(getter).intercept(chain -> {
                Object ret = chain.proceed();
                apply(ret, cfg);
                return ret;
            });
        } else {
            mod.log(Log.WARN, ModEntry.TAG, "未找到 " + CLS_WALLET_MANAGER + "#b()");
        }

        // 钱包回写
        Method setter = HookKit.find(mgr, "d", 1);
        if (setter != null && setter.getParameterCount() == 1
                && setter.getParameterTypes()[0] == bean) {
            mod.hook(setter).intercept(chain -> {
                Object ret = chain.proceed();
                apply(chain.getArg(0), cfg);
                return ret;
            });
        }

        // 接口层：任何返回钱包 Bean 的方法
        Class<?> api = HookKit.load(cl, CLS_USER_API);
        for (Method m : HookKit.findAllReturning(api, bean, 0)) {
            mod.hook(m).intercept(chain -> {
                Object ret = chain.proceed();
                apply(ret, cfg);
                return ret;
            });
        }
        for (Method m : HookKit.findAllReturning(api, bean, 1)) {
            mod.hook(m).intercept(chain -> {
                Object ret = chain.proceed();
                apply(ret, cfg);
                return ret;
            });
        }
    }

    public static void apply(Object bean, Config cfg) {
        if (bean == null) return;
        if (!cfg.diamond.isEmpty()) {
            ReflectUtil.setField(bean, "DiamondBalance", cfg.diamond);
        }
        if (!cfg.maoliang.isEmpty()) {
            ReflectUtil.setField(bean, "RevenueBalance", cfg.maoliang);
        }
    }
}
