package io.github.freesol916.frhelper.nagfree;

import android.content.ContentResolver;
import android.content.Context;
import android.net.Uri;
import android.os.Bundle;

import java.lang.reflect.Method;

/**
 * 目标进程侧的开关缓存。
 *
 * <p>开关存在模块 App 的 SharedPreferences 里，目标进程通过 ContentResolver.call
 * 向 {@link ConfigProvider} 读取；读不到（未安装模块 App、provider 被系统拦下）时
 * 一律按「全开」处理，保证功能默认可用。</p>
 */
public final class Config {

    private static final Uri URI =
            Uri.parse("content://io.github.freesol916.frhelper.nagfree.config");
    private static final long TTL_MS = 2000L;

    private static volatile boolean nagFree = true;
    private static volatile boolean vipUnlock = true;
    private static volatile long lastLoad = 0L;
    private static volatile Context appContext;

    private Config() {
    }

    static void bind(ClassLoader cl) {
        try {
            Class<?> at = Class.forName("android.app.ActivityThread", false, cl);
            Method m = at.getMethod("currentApplication");
            Object app = m.invoke(null);
            if (app instanceof Context) {
                appContext = (Context) app;
            }
        } catch (Throwable ignored) {
        }
    }

    /** @param force true 时忽略 TTL 立即重读 */
    public static void reload(boolean force) {
        long now = System.currentTimeMillis();
        if (!force && now - lastLoad < TTL_MS) {
            return;
        }
        lastLoad = now;
        Context ctx = appContext;
        if (ctx == null) {
            return;
        }
        try {
            ContentResolver cr = ctx.getContentResolver();
            Bundle b = cr.call(URI.toString(), ConfigProvider.METHOD_GET, null, null);
            if (b != null) {
                if (b.containsKey(ConfigProvider.KEY_NAG_FREE)) {
                    nagFree = b.getBoolean(ConfigProvider.KEY_NAG_FREE, true);
                }
                if (b.containsKey(ConfigProvider.KEY_VIP)) {
                    vipUnlock = b.getBoolean(ConfigProvider.KEY_VIP, true);
                }
            }
        } catch (Throwable ignored) {
            // provider 不可用时保持默认值
        }
    }

    public static boolean nagFree() {
        reload(false);
        return nagFree;
    }

    public static boolean vipUnlock() {
        reload(false);
        return vipUnlock;
    }
}
