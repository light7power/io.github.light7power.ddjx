package com.ddjx.mod;

import android.util.Log;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import io.github.libxposed.api.XposedModule;

/**
 * 功能 2：消息防撤回。
 * <p>
 * 目标应用的处理链（DexSQL + smali 确认）：
 * <pre>
 *  收到撤回通知
 *    IMMessageRevokeManager.revokeObserver$lambda$0(RevokeMsgNotification)   ← 统一入口
 *      → 找到会话 → BaseChatListController$MsgItemEventListener.replaceWithRevokedTip(index)
 *          把该 IMMessage 的 msgType 改成 text、content 改成「你撤回了一条消息」、RemoteExtension 写 ViewType=2
 *  自己撤回成功
 *    BaseChatListController$confirmRevoke$1$1.onSuccess(Void) → 同样调用 replaceWithRevokedTip
 * </pre>
 * 因此拦截点有三处：入口观察者直接不执行（并缓存原文），列表替换方法直接返回原消息对象（并把可能被
 * SDK 清空的内容回填），自己的撤回按开关决定是否一起拦。
 */
public final class RevokeHooks {

    private static final String CLS_REVOKE_MGR = "cn.meetalk.core.im.msg.manager.IMMessageRevokeManager";
    private static final String CLS_LISTENER = "cn.meetalk.core.im.chat.BaseChatListController$MsgItemEventListener";
    private static final String CLS_CONFIRM =
            "cn.meetalk.core.im.chat.BaseChatListController$MsgItemEventListener$confirmRevoke$1$1";

    /** uuid -> [content, msgTypeValue]，仅进程内缓存，用于回填被 SDK 清空的消息。 */
    private static final Map<String, String[]> CACHE = new ConcurrentHashMap<>();

    /** 应用把撤回消息改写成的占位文案，用于判断「这条是否真的已经被改写过」。 */
    private static final String REVOKED_TIP = "你撤回了一条消息";

    private RevokeHooks() {
    }

    public static void install(XposedModule mod, ClassLoader cl, Config cfg) {
        if (!cfg.blockRevoke && !cfg.blockSelfRevoke) {
            return;
        }

        Class<?> mgr = HookKit.load(cl, CLS_REVOKE_MGR);
        Method observer = HookKit.find(mgr, "revokeObserver$lambda$0", 1);
        if (observer != null) {
            mod.hook(observer).intercept(chain -> {
                try {
                    handleNotification(chain.getArg(0), cfg);
                } catch (Throwable t) {
                    mod.log(Log.WARN, ModEntry.TAG, "解析撤回通知失败", t);
                }
                // 不继续执行原逻辑：应用不会把消息改成「撤回提示」
                return null;
            });
        } else {
            mod.log(Log.WARN, ModEntry.TAG, "未找到撤回观察者入口");
        }

        Class<?> listener = HookKit.load(cl, CLS_LISTENER);
        Method replace = HookKit.find(listener, "replaceWithRevokedTip", 1);
        if (replace != null) {
            mod.hook(replace).intercept(chain -> {
                try {
                    Object message = pickMessage(chain);
                    if (message != null && restore(message)) {
                        return message;
                    }
                } catch (Throwable t) {
                    mod.log(Log.WARN, ModEntry.TAG, "取原消息失败，回落原逻辑", t);
                }
                // 拿不到原文时交回应用：宁可显示「撤回提示」，也不要留一条空白消息
                return chain.proceed();
            });
        } else {
            mod.log(Log.WARN, ModEntry.TAG, "未找到 replaceWithRevokedTip");
        }

        if (cfg.blockSelfRevoke) {
            Class<?> confirm = HookKit.load(cl, CLS_CONFIRM);
            // Kotlin 泛型回调同时存在 onSuccess(Void) 与桥接 onSuccess(Object)，两个都拦
            for (Method onSuccess : HookKit.findAllNamed(confirm, "onSuccess", 1)) {
                mod.hook(onSuccess).intercept(chain -> null);
            }
        }
    }

    private static void handleNotification(Object notification, Config cfg) {
        Object message = ReflectUtil.call(notification, "getMessage");
        if (message == null) return;
        String uuid = asString(ReflectUtil.call(message, "getUuid"));
        String content = asString(ReflectUtil.call(message, "getContent"));
        int type = readMsgType(message);
        if (uuid != null) {
            if (CACHE.size() > 500) CACHE.clear(); // 简单上限，避免长会话无限增长
            CACHE.put(uuid, new String[]{content == null ? "" : content, String.valueOf(type)});
        }
        if (cfg.toastRevoke && content != null && !content.isEmpty()) {
            ToastKit.show("已拦截撤回：" + preview(content));
        }
    }

    private static Object pickMessage(io.github.libxposed.api.XposedInterface.Chain chain) {
        int index = (Integer) chain.getArg(0);
        Object self = chain.getThisObject();
        Object controller = ReflectUtil.getField(self, "this$0");
        Object items = ReflectUtil.call(controller, "getItems");
        if (items instanceof List) {
            List<?> list = (List<?>) items;
            if (index >= 0 && index < list.size()) {
                return list.get(index);
            }
        }
        return null;
    }

    /**
     * 把消息恢复成撤回前的内容。返回 false 表示没拿到可用原文，调用方应回落到应用原逻辑。
     */
    private static boolean restore(Object message) {
        String uuid = asString(ReflectUtil.call(message, "getUuid"));
        String[] cached = uuid == null ? null : CACHE.get(uuid);
        if (cached == null) {
            // 没有缓存（例如拦截前进程重启过）：只要消息本身内容还在，就保持原样
            String current = asString(ReflectUtil.call(message, "getContent"));
            return current != null && !current.isEmpty() && !REVOKED_TIP.equals(current);
        }
        try {
            ReflectUtil.call(message, "setContent", cached[0]);
            int type = Integer.parseInt(cached[1]);
            if (type >= 0) {
                Method setType = message.getClass().getMethod("setMsgType", int.class);
                setType.setAccessible(true);
                setType.invoke(message, type);
            }
        } catch (Throwable ignored) {
            // 类型回填失败不影响内容展示
        }
        String after = asString(ReflectUtil.call(message, "getContent"));
        return after != null && !after.isEmpty();
    }

    private static int readMsgType(Object message) {
        try {
            Object typeEnum = ReflectUtil.call(message, "getMsgType");
            Object value = ReflectUtil.call(typeEnum, "getValue");
            return value instanceof Integer ? (Integer) value : -1;
        } catch (Throwable t) {
            return -1;
        }
    }

    private static String asString(Object o) {
        return o instanceof String ? (String) o : null;
    }

    private static String preview(String content) {
        if (content == null) return "";
        String s = content.replace('\n', ' ');
        return s.length() > 40 ? s.substring(0, 40) + "…" : s;
    }
}
