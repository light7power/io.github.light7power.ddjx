package com.ddjx.mod;

import android.util.Log;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import io.github.libxposed.api.XposedModule;

/**
 * 功能 1：自定义身份数据（粉丝/关注/好友/财富等级/VIP 身份）。
 * <p>
 * 目标应用的资料实体 MTUserInfo 是「公共字段 + Gson 反序列化」的模型，UI 直接读字段，
 * 所以只能在实体每次产出/合并/绑定时把字段改掉。已确认的产出与消费点：
 * <ul>
 *   <li>用户单例 cn.meetalk.baselib.manager.c#k()；C/D 为回写</li>
 *   <li>接口层 cn.meetalk.core.api.user.UserApi 里返回/接收 MTUserInfo 的方法</li>
 *   <li>聊天室 cn.meetalk.chatroom.r#d()</li>
 *   <li><b>UserHomeInfo → PageUserInfo 的转换</b> cn.meetalk.core.entity.user.UserHomeInfoKt#toPageUserInfo：
 *       它会 new 一个新的 MTUserInfo，好友数/东友圈数就是从这条链路进「个人主页」的，
 *       不钩这里就会出现「设了值但页面还是旧数字」</li>
 *   <li>UI 绑定入口 MineFragment#v1(MTUserInfo)、UserHomePageFragment#q2(MTUserInfo)：
 *       兜底，保证真正拿去渲染的那份对象一定被改过</li>
 * </ul>
 */
public final class ProfileHooks {

    private static final String CLS_USER_INFO = "cn.meetalk.baselib.data.entity.user.MTUserInfo";
    private static final String CLS_USER_MANAGER = "cn.meetalk.baselib.manager.c";
    private static final String CLS_USER_API = "cn.meetalk.core.api.user.UserApi";
    private static final String CLS_CHATROOM_HOLDER = "cn.meetalk.chatroom.r";
    private static final String CLS_HOME_INFO_KT = "cn.meetalk.core.entity.user.UserHomeInfoKt";
    private static final String CLS_MINE_FRAGMENT = "cn.meetalk.core.main.mine.MineFragment";
    private static final String CLS_HOME_FRAGMENT = "cn.meetalk.core.profile.home.UserHomePageFragment";
    private static final String CLS_VIP_ICON = "cn.meetalk.baselib.data.entity.user.VipIcon";

    /** 财富等级名称（图片里的等级预览表，0 为未达到任何等级）。 */
    private static final String[] NOBILITY_NAMES = {
            "普通用户", "坚韧白银", "闪耀黄金", "流光铂金", "璀璨钻石", "冰凝翡翠",
            "绮梦粉钻", "星辉蓝钻", "幻彩绿钻", "永恒星钻", "至臻绯红", "星璨紫晶"
    };
    /** 各等级所需的东东值。 */
    private static final int[] NOBILITY_EXP = {
            0, 20000, 50000, 125000, 625000, 1250000,
            2500000, 3750000, 5500000, 7500000, 10000000, 20000000
    };

    private static volatile ClassLoader sCl;
    private static volatile Class<?> sVipIconClass;
    private static volatile int sVipBadgeRes;

    private ProfileHooks() {
    }

    public static void install(XposedModule mod, ClassLoader cl, Config cfg) {
        sCl = cl;
        Class<?> userInfo = HookKit.load(cl, CLS_USER_INFO);
        if (userInfo == null) {
            mod.log(Log.ERROR, ModEntry.TAG, "找不到 " + CLS_USER_INFO + "，跳过资料改写");
            return;
        }
        sVipIconClass = HookKit.load(cl, CLS_VIP_ICON);
        sVipBadgeRes = drawableId(cl, "icon_vip_tag_home_page");

        // 1) 单例 getter
        hookGetter(mod, cl, CLS_USER_MANAGER, "k", userInfo, cfg);
        // 2) 单例回写（C/D 各接一个 MTUserInfo），回写后同样改写
        hookSetter(mod, cl, CLS_USER_MANAGER, userInfo, cfg);
        // 3) 接口层所有返回/接收 MTUserInfo 的方法
        hookApi(mod, cl, CLS_USER_API, userInfo, cfg);
        // 4) 聊天室侧持有者
        hookGetter(mod, cl, CLS_CHATROOM_HOLDER, "d", userInfo, cfg);
        // 5) 个人主页数据转换（好友数/东友圈数走这里）
        hookReturning(mod, cl, CLS_HOME_INFO_KT, "toPageUserInfo", userInfo, cfg);
        // 6) UI 绑定入口兜底
        hookParam(mod, cl, CLS_MINE_FRAGMENT, "v1", userInfo, cfg);
        hookParam(mod, cl, CLS_HOME_FRAGMENT, "q2", userInfo, cfg);
    }

    private static void hookGetter(XposedModule mod, ClassLoader cl, String clsName,
                                   String methodName, Class<?> returnType, Config cfg) {
        Class<?> cls = HookKit.load(cl, clsName);
        Method m = HookKit.find(cls, methodName, 0);
        if (m == null || m.getReturnType() != returnType) {
            mod.log(Log.WARN, ModEntry.TAG, "未找到 " + clsName + "#" + methodName);
            return;
        }
        mod.hook(m).intercept(chain -> {
            Object ret = chain.proceed();
            apply(ret, cfg);
            return ret;
        });
    }

    private static void hookSetter(XposedModule mod, ClassLoader cl, String clsName,
                                   Class<?> paramType, Config cfg) {
        Class<?> cls = HookKit.load(cl, clsName);
        List<Method> methods = HookKit.findAllTaking(cls, paramType);
        for (Method m : methods) {
            if (m.getReturnType() != void.class) continue;
            mod.hook(m).intercept(chain -> {
                Object ret = chain.proceed();
                apply(chain.getArg(0), cfg);
                return ret;
            });
        }
    }

    /** 钩「返回 MTUserInfo」的指定方法。 */
    private static void hookReturning(XposedModule mod, ClassLoader cl, String clsName,
                                      String methodName, Class<?> returnType, Config cfg) {
        Class<?> cls = HookKit.load(cl, clsName);
        Method m = HookKit.find(cls, methodName, 1);
        if (m == null || m.getReturnType() != returnType) {
            mod.log(Log.WARN, ModEntry.TAG, "未找到 " + clsName + "#" + methodName);
            return;
        }
        mod.hook(m).intercept(chain -> {
            Object ret = chain.proceed();
            apply(ret, cfg);
            return ret;
        });
    }

    /** 钩「以 MTUserInfo 为参数」的 UI 绑定方法，在渲染前改写。 */
    private static void hookParam(XposedModule mod, ClassLoader cl, String clsName,
                                  String methodName, Class<?> paramType, Config cfg) {
        Class<?> cls = HookKit.load(cl, clsName);
        Method m = HookKit.find(cls, methodName, 1);
        if (m == null || m.getParameterTypes()[0] != paramType) {
            mod.log(Log.WARN, ModEntry.TAG, "未找到 " + clsName + "#" + methodName + "(MTUserInfo)");
            return;
        }
        mod.hook(m).intercept(chain -> {
            apply(chain.getArg(0), cfg);
            return chain.proceed();
        });
    }

    private static void hookApi(XposedModule mod, ClassLoader cl, String clsName,
                               Class<?> userInfo, Config cfg) {
        Class<?> cls = HookKit.load(cl, clsName);
        if (cls == null) return;
        for (Method m : cls.getDeclaredMethods()) {
            if (!HookKit.isHookable(m)) continue;
            if (m.getReturnType() == userInfo) {
                HookKit.prepare(m);
                mod.hook(m).intercept(chain -> {
                    Object ret = chain.proceed();
                    apply(ret, cfg);
                    return ret;
                });
                continue;
            }
            if (m.getParameterCount() == 1 && m.getParameterTypes()[0] == userInfo) {
                HookKit.prepare(m);
                mod.hook(m).intercept(chain -> {
                    Object ret = chain.proceed();
                    apply(chain.getArg(0), cfg);
                    return ret;
                });
            }
        }
    }

    /** 把配置写进 MTUserInfo（以及 UserVipConfig）的字段。 */
    public static void apply(Object user, Config cfg) {
        if (user == null) return;

        set(user, "FansCount", cfg.fans);
        set(user, "FollowCount", cfg.follow);
        set(user, "FriendCount", cfg.friend);
        set(user, "TimeLineCount", cfg.timeline);
        if (cfg.timeline != null && !cfg.timeline.trim().isEmpty()) {
            // 个人主页的分栏计数：帖子 = 图文数，视频单独一项；这里把图文数设为同一个值、视频清零，
            // 保证「我的页东友圈数字」和「个人主页帖子数」对得上。
            ReflectUtil.setField(user, "TimeLineImageTextCount", cfg.timeline);
            ReflectUtil.setField(user, "TimeLineVideoCount", 0);
        }

        if (cfg.hideActive) {
            ReflectUtil.setField(user, "ActiveTimeHint", "");
            ReflectUtil.setField(user, "UserLastActiveTime", "");
            ReflectUtil.setField(user, "IpRegion", "");
        }

        Object vipConfig = ReflectUtil.getField(user, "VipConfig");
        if (cfg.vipOn) applyVip(user, vipConfig);
        applyWealth(user, vipConfig, cfg);
    }

    /** VIP：本应用 VIP 只有开通/未开通，没有等级；写等级字段 + 注入「PAID_MEMBER」图标。 */
    private static void applyVip(Object user, Object vipConfig) {
        ReflectUtil.setField(user, "VipLevel", "1");
        ReflectUtil.setField(vipConfig, "VipLevel", "1");

        Class<?> iconClass = sVipIconClass;
        if (vipConfig == null || iconClass == null) return;
        Object raw = ReflectUtil.getField(vipConfig, "VipIconList");
        List<Object> list;
        if (raw instanceof List) {
            @SuppressWarnings("unchecked")
            List<Object> cast = (List<Object>) raw;
            list = cast;
        } else {
            list = new ArrayList<>();
            ReflectUtil.setField(vipConfig, "VipIconList", list);
        }
        for (Object icon : list) {
            if (icon != null && Boolean.TRUE.equals(ReflectUtil.call(icon, "isPaidMember"))) {
                return; // 已经有 VIP 图标
            }
        }
        try {
            Object icon = iconClass.getDeclaredConstructor().newInstance();
            ReflectUtil.setField(icon, "IconType", "PAID_MEMBER");
            ReflectUtil.setField(icon, "Text", "VIP");
            if (sVipBadgeRes != 0) {
                ReflectUtil.setField(icon, "imgRes", sVipBadgeRes);
            }
            list.add(icon);
        } catch (Throwable ignored) {
            // 构造失败就只保留 VipLevel 的修改
        }
    }

    /**
     * 财富等级：设置里输入的是「东东值」（财富值），按图片的等级表反推等级、下一级与进度。
     */
    private static void applyWealth(Object user, Object vipConfig, Config cfg) {
        if (cfg.wealthExp == null || cfg.wealthExp.trim().isEmpty()) return;
        int exp;
        try {
            exp = Integer.parseInt(cfg.wealthExp.trim());
        } catch (NumberFormatException e) {
            return;
        }
        if (exp < 0) return;

        // 找到当前等级：最后一个阈值 <= exp 的等级
        int level = 0;
        for (int i = NOBILITY_EXP.length - 1; i >= 0; i--) {
            if (exp >= NOBILITY_EXP[i]) {
                level = i;
                break;
            }
        }

        ReflectUtil.setField(vipConfig, "NobilityLevel", String.valueOf(level));
        ReflectUtil.setField(vipConfig, "NobilityName", NOBILITY_NAMES[level]);
        ReflectUtil.setField(vipConfig, "NobilityHighestLevel", String.valueOf(level));

        ReflectUtil.setField(user, "CurrentNobilityExp", exp);
        int nextIndex = Math.min(level + 1, NOBILITY_NAMES.length - 1);
        int nextTotal = NOBILITY_EXP[nextIndex];
        int need = Math.max(0, nextTotal - exp);
        int percent;
        if (level >= NOBILITY_NAMES.length - 1) {
            percent = 100;
        } else {
            int span = NOBILITY_EXP[level + 1] - NOBILITY_EXP[level];
            percent = span <= 0 ? 100 : (int) Math.min(100L,
                    Math.max(0L, (long) (exp - NOBILITY_EXP[level]) * 100L / span));
        }

        if (level < NOBILITY_NAMES.length - 1) {
            ReflectUtil.setField(user, "NextLevelName", NOBILITY_NAMES[level + 1]);
        } else {
            ReflectUtil.setField(user, "NextLevelName", "");
        }
        ReflectUtil.setField(user, "NextLevelTotalExp", nextTotal);
        ReflectUtil.setField(user, "NeedExpToNextLevel", need);
        ReflectUtil.setField(user, "ExpToNextLevelPercent", percent);
    }

    private static void set(Object target, String field, String value) {
        if (value == null || value.trim().isEmpty()) return;
        ReflectUtil.setField(target, field, value);
    }

    /** 取应用内 drawable 资源 id，用于给注入的 VIP 图标一个本地图。 */
    private static int drawableId(ClassLoader cl, String name) {
        try {
            Class<?> r = Class.forName("cn.meetalk.baselib.R$drawable", false, cl);
            return r.getField(name).getInt(null);
        } catch (Throwable t) {
            return 0;
        }
    }
}
