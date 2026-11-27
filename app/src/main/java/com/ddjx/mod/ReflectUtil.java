package com.ddjx.mod;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * libxposed 102 不再提供 XposedHelpers，反射工具自己带一份。
 * 只做本模块需要的最小能力：字段读写（带类型转换）、无参/单参方法调用。
 * <p>
 * 类型转换是必需的：MTUserInfo 里「粉丝数」是 String，而「财富等级」相关字段是 int，
 * 设置页统一按文本输入，写字段时按目标字段的真实类型转换。
 */
public final class ReflectUtil {

    private ReflectUtil() {
    }

    public static Object getField(Object target, String name) {
        if (target == null) return null;
        Class<?> c = target.getClass();
        while (c != null) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(target);
            } catch (NoSuchFieldException e) {
                c = c.getSuperclass();
            } catch (Throwable ignored) {
                return null;
            }
        }
        return null;
    }

    public static boolean setField(Object target, String name, Object value) {
        if (target == null) return false;
        Class<?> c = target.getClass();
        while (c != null) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                f.set(target, coerce(f.getType(), value));
                return true;
            } catch (NoSuchFieldException e) {
                c = c.getSuperclass();
            } catch (Throwable ignored) {
                return false;
            }
        }
        return false;
    }

    /** 按目标字段类型转换值；转换失败返回 null，由 Field#set 抛错后吞掉。 */
    private static Object coerce(Class<?> type, Object value) {
        if (type == String.class) {
            return value == null ? null : String.valueOf(value);
        }
        if (value == null) return null;
        String s = String.valueOf(value).trim();
        if (type == int.class || type == Integer.class) {
            try {
                return Integer.parseInt(s);
            } catch (NumberFormatException e) {
                return null;
            }
        }
        if (type == long.class || type == Long.class) {
            try {
                return Long.parseLong(s);
            } catch (NumberFormatException e) {
                return null;
            }
        }
        if (type == boolean.class || type == Boolean.class) {
            if ("true".equalsIgnoreCase(s) || "1".equals(s)) return Boolean.TRUE;
            if ("false".equalsIgnoreCase(s) || "0".equals(s)) return Boolean.FALSE;
            return null;
        }
        return value;
    }

    /** 调用无参方法（沿继承链查找）。 */
    public static Object call(Object target, String methodName) {
        if (target == null) return null;
        Method m = find(target.getClass(), methodName, 0);
        if (m == null) return null;
        try {
            m.setAccessible(true);
            return m.invoke(target);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** 调用单参方法（沿继承链查找，参数按个数匹配）。 */
    public static Object call(Object target, String methodName, Object arg) {
        if (target == null) return null;
        Method m = find(target.getClass(), methodName, 1);
        if (m == null) return null;
        try {
            m.setAccessible(true);
            return m.invoke(target, arg);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Method find(Class<?> c, String name, int paramCount) {
        while (c != null) {
            for (Method m : c.getDeclaredMethods()) {
                if (m.getName().equals(name) && m.getParameterCount() == paramCount) {
                    return m;
                }
            }
            c = c.getSuperclass();
        }
        return null;
    }
}
