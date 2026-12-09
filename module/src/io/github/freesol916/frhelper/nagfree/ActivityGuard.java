package io.github.freesol916.frhelper.nagfree;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * Activity 级推广页拦截（v1.2 新增）。
 *
 * <p>26.11.0 里「开通会员」不再是 Dialog，而是独立 Activity
 * {@code com.eusoft.dict.activity.pref.RegActivity}（继承 {@code com.eusoft.dict.activity.ʻ}，
 * 生命周期方法全部 dex2c 成 native）。{@code Dialog#show} 那套总闸对它完全无效，
 * 所以必须从「Activity 启动」这一层下手。</p>
 *
 * <p>三个 Hook：</p>
 * <ol>
 *   <li>{@code Instrumentation#execStartActivity} 的全部重载 —— Activity / Fragment / Context
 *       三条起跳路径最终都汇聚到这里，是唯一全覆盖的卡点；命中即 {@code return null}
 *       （调用方做 null 检查，不会 NPE），窗口不会创建，无闪烁。</li>
 *   <li>{@code View#performClick} —— 记录「用户真的点了」的时间戳。用户自己在个人中心点
 *       「开通会员」时放行，程序自己弹的（无点击）拦掉。</li>
 *   <li>{@code Instrumentation#callActivityOnResume} —— 兜底：如果推广页从 PendingIntent /
 *       外部拉起绕过了 execStartActivity，resume 后立刻 finish。</li>
 * </ol>
 */
final class ActivityGuard {

    /** 推广/付费页面的完整类名。只认精确类名，避免误伤正常页面。 */
    private static final String[] PROMO_ACTIVITIES = {
            // 开通会员 / 注册激活页（截图里那个「快速开通会员」页面）
            "com.eusoft.dict.activity.pref.RegActivity",
            // VIP 购买 webview
            "com.eusoft.dict.activity.pref.PurchaseWebActivity",
    };

    /** 用户点击后多久内启动的推广页视为「用户主动」。 */
    private static final long USER_CLICK_GRACE_MS = 1500L;

    private static volatile long lastUserClick = 0L;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Map<String, Long> LAST_LOG = new HashMap<>();
    private static final long LOG_THROTTLE_MS = 2000L;

    private ActivityGuard() {
    }

    static void install(XposedModule m, ClassLoader cl) {
        hookPerformClick(m, cl);
        hookExecStartActivity(m, cl);
        hookCallActivityOnResume(m, cl);
    }

    // ---------------------------------------------------------------- 判定

    static boolean isPromoActivity(String className) {
        if (className == null) {
            return false;
        }
        for (String s : PROMO_ACTIVITIES) {
            if (s.equals(className)) {
                return true;
            }
        }
        return false;
    }

    private static boolean userJustClicked() {
        long d = System.currentTimeMillis() - lastUserClick;
        return d >= 0 && d <= USER_CLICK_GRACE_MS;
    }

    private static String targetClass(Intent it) {
        if (it == null) {
            return null;
        }
        try {
            if (it.getComponent() != null) {
                return it.getComponent().getClassName();
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    // ---------------------------------------------------------------- Hook

    /** 用户点击标记：所有真实点击都会经过 View.performClick。 */
    private static void hookPerformClick(XposedModule m, ClassLoader cl) {
        try {
            Method mth = View.class.getMethod("performClick");
            m.hook(mth).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                try {
                    lastUserClick = System.currentTimeMillis();
                } catch (Throwable ignored) {
                }
                return chain.proceed();
            });
            m.log(3, NagFreeModule.TAG, "user-click marker installed (View.performClick)");
        } catch (Throwable t) {
            m.log(4, NagFreeModule.TAG, "hook performClick skipped: " + t);
        }
    }

    /** 全部 Activity 启动的汇聚点。 */
    private static void hookExecStartActivity(XposedModule m, ClassLoader cl) {
        int n = 0;
        try {
            Class<?> inst = Class.forName("android.app.Instrumentation", false, cl);
            for (Method mth : inst.getDeclaredMethods()) {
                if (!"execStartActivity".equals(mth.getName())) {
                    continue;
                }
                try {
                    m.hook(mth).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                        Intent intent = null;
                        for (Object a : chain.getArgs()) {
                            if (a instanceof Intent) {
                                intent = (Intent) a;
                                break;
                            }
                        }
                        String cls = targetClass(intent);
                        if (cls == null || !isPromoActivity(cls)) {
                            return chain.proceed();
                        }
                        if (!Config.nagFree()) {
                            return chain.proceed();
                        }
                        if (userJustClicked()) {
                            logThrottled(m, 4, "ALLOW(user) " + cls);
                            return chain.proceed();
                        }
                        logThrottled(m, 4, "BLOCK(start) " + cls + " | caller=" + caller());
                        return null; // 启动被吞掉，窗口不会创建
                    });
                    n++;
                } catch (Throwable t) {
                    m.log(4, NagFreeModule.TAG, "hook execStartActivity#" + mth.getParameterCount()
                            + " skipped: " + t);
                }
            }
        } catch (Throwable t) {
            m.log(4, NagFreeModule.TAG, "hook execStartActivity skipped: " + t);
        }
        m.log(n > 0 ? 3 : 4, NagFreeModule.TAG, "startActivity guard hooked x" + n);
    }

    /** 兜底：推广页真的起来了（PendingIntent / 外部拉起）就立刻收掉。 */
    private static void hookCallActivityOnResume(XposedModule m, ClassLoader cl) {
        try {
            Method mth = Instrumentation.class.getMethod("callActivityOnResume", Activity.class);
            m.hook(mth).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                Object r = chain.proceed();
                try {
                    Object a = chain.getArgs().get(0);
                    if (!(a instanceof Activity)) {
                        return r;
                    }
                    Activity act = (Activity) a;
                    String cls = act.getClass().getName();
                    if (!isPromoActivity(cls) || !Config.nagFree() || userJustClicked()) {
                        return r;
                    }
                    logThrottled(m, 4, "BLOCK(resume) " + cls);
                    MAIN.post(() -> {
                        try {
                            if (!act.isFinishing()) {
                                act.finish();
                            }
                        } catch (Throwable ignored) {
                        }
                    });
                } catch (Throwable ignored) {
                }
                return r;
            });
            m.log(3, NagFreeModule.TAG, "activity resume backstop installed");
        } catch (Throwable t) {
            m.log(4, NagFreeModule.TAG, "hook callActivityOnResume skipped: " + t);
        }
    }

    // ---------------------------------------------------------------- 日志辅助

    /** 调用栈里第一帧应用自身代码，用来定位「谁在弹」。 */
    private static String caller() {
        try {
            StackTraceElement[] st = new Throwable().getStackTrace();
            for (StackTraceElement e : st) {
                String c = e.getClassName();
                if (c.startsWith("android.") || c.startsWith("java.")
                        || c.startsWith("com.android.") || c.startsWith("io.github.libxposed.")
                        || c.startsWith("io.github.freesol916.")) {
                    continue;
                }
                return c + "#" + e.getMethodName() + ":" + e.getLineNumber();
            }
        } catch (Throwable ignored) {
        }
        return "?";
    }

    private static void logThrottled(XposedModule m, int prio, String msg) {
        try {
            long now = System.currentTimeMillis();
            Long last = LAST_LOG.get(msg);
            if (last != null && now - last < LOG_THROTTLE_MS) {
                return;
            }
            LAST_LOG.put(msg, now);
        } catch (Throwable ignored) {
        }
        m.log(prio, NagFreeModule.TAG, msg);
    }
}
