package com.ddjx.mod;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

/**
 * 钩子安装的公共工具：按类名/方法名/参数个数定位，找不到只记日志，不影响其它钩子。
 * <p>
 * 两个必须在反射层面处理好的细节：
 * 1. 目标方法多为 private / synthetic（Kotlin lambda、内部类），hook 前统一 setAccessible；
 * 2. 接口里的 abstract 方法、native 方法无法被 hook（没有方法体），必须过滤掉，
 *    否则 {@code mod.hook(m)} 会抛异常并连带中断后面的钩子安装。
 */
public final class HookKit {

    private HookKit() {
    }

    public static Class<?> load(ClassLoader cl, String className) {
        try {
            return Class.forName(className, false, cl);
        } catch (Throwable t) {
            return null;
        }
    }

    public static Method find(Class<?> cls, String methodName, int paramCount) {
        if (cls == null) return null;
        for (Method m : cls.getDeclaredMethods()) {
            if (m.getName().equals(methodName) && m.getParameterCount() == paramCount && isHookable(m)) {
                return prepare(m);
            }
        }
        return null;
    }

    /** 同名同参个数的所有重载（例如 Kotlin 泛型桥接方法 onSuccess(Void) / onSuccess(Object)）。 */
    public static List<Method> findAllNamed(Class<?> cls, String methodName, int paramCount) {
        List<Method> list = new ArrayList<>();
        if (cls == null) return list;
        for (Method m : cls.getDeclaredMethods()) {
            if (m.getName().equals(methodName) && m.getParameterCount() == paramCount && isHookable(m)) {
                list.add(prepare(m));
            }
        }
        return list;
    }

    public static List<Method> findAllReturning(Class<?> cls, Class<?> returnType, int paramCount) {
        List<Method> list = new ArrayList<>();
        if (cls == null || returnType == null) return list;
        for (Method m : cls.getDeclaredMethods()) {
            if (m.getReturnType() == returnType && m.getParameterCount() == paramCount && isHookable(m)) {
                list.add(prepare(m));
            }
        }
        return list;
    }

    public static List<Method> findAllTaking(Class<?> cls, Class<?> paramType) {
        List<Method> list = new ArrayList<>();
        if (cls == null || paramType == null) return list;
        for (Method m : cls.getDeclaredMethods()) {
            if (m.getParameterCount() == 1 && m.getParameterTypes()[0] == paramType && isHookable(m)) {
                list.add(prepare(m));
            }
        }
        return list;
    }

    public static boolean isHookable(Method m) {
        int mod = m.getModifiers();
        return !Modifier.isAbstract(mod) && !Modifier.isNative(mod);
    }

    public static Method prepare(Method m) {
        try {
            m.setAccessible(true);
        } catch (Throwable ignored) {
        }
        return m;
    }
}
