package de.robv.android.xposed;

import java.lang.reflect.Member;
import java.util.Set;

/** 编译期桩代码（compileOnly）。 */
public final class XposedBridge {

    private XposedBridge() {
    }

    public static void log(String text) {
    }

    public static void log(Throwable t) {
    }

    public static Set hookAllMethods(Class<?> hookClass, String methodName, XC_MethodHook callback) {
        return null;
    }

    public static Set hookAllConstructors(Class<?> hookClass, XC_MethodHook callback) {
        return null;
    }

    public static Object hookMethod(Member hookMethod, XC_MethodHook callback) {
        return null;
    }
}
