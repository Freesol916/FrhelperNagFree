package io.github.freesol916.frhelper.nagfree;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.lang.reflect.Executable;
import java.lang.reflect.Method;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface;

/**
 * LibXposed API 102 入口。
 *
 * <p>META-INF/xposed/java_init.list 指向本类，staticScope 由 module.prop 声明，
 * 因此框架只会把本模块注入 com.eusoft.frhelper。</p>
 */
public class NagFreeModule extends XposedModule {

    public static final String TAG = "NagFree";
    public static final String TARGET = "com.eusoft.frhelper";
    public static final String VERSION = "1.1";

    /** 弹窗文案在 show() 之后才填充时的兜底延迟。 */
    private static final long RECHECK_DELAY_MS = 80L;
    /** decorView 树最多扫描多少个节点。 */
    private static final int MAX_NODES = 160;

    @Override
    public void onPackageReady(PackageReadyParam param) {
        String pkg = param.getPackageName();
        if (!TARGET.equals(pkg)) {
            return;
        }
        ClassLoader cl = param.getClassLoader();
        log(3, TAG, "v" + VERSION + " attached, pkg=" + pkg
                + ", api=" + getApiVersion() + ", framework=" + getFrameworkName()
                + " " + getFrameworkVersion());
        try {
            Config.bind(cl);
            Config.reload(true);
            installDialogHooks(cl);
            ExtensionHooks.install(this, cl);
        } catch (Throwable t) {
            log(6, TAG, "install failed", t);
        }
    }

    // ---------------------------------------------------------------- 弹窗拦截

    private void installDialogHooks(ClassLoader cl) {
        // 1) 基类：所有没重写 show() 的 Dialog 都走这里，命中即跳过原方法，窗口不会创建
        try {
            hookShow(Dialog.class.getMethod("show"), false);
        } catch (Throwable t) {
            log(6, TAG, "hook Dialog.show failed", t);
        }
        // 2) 常见重写了 show() 的框架子类（运行期反射查找，缺哪个都不影响其他）
        hookShowIfPresent(cl, "androidx.appcompat.app.AppCompatDialog");
        hookShowIfPresent(cl, "androidx.appcompat.app.AlertDialog");
        hookShowIfPresent(cl, "com.google.android.material.bottomsheet.BottomSheetDialog");
        // 3) DialogFragment 兜底：onStart 一定被调用
        hookDialogFragmentOnStart(cl);
        // 4) 推广类 Activity 跳转只记录
        try {
            Method m = Activity.class.getMethod("startActivity", Intent.class);
            hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                try {
                    Intent it = (Intent) chain.getArgs().get(0);
                    String cls = it != null && it.getComponent() != null
                            ? it.getComponent().getClassName() : String.valueOf(it);
                    if (NagFilter.isPromoActivity(cls)) {
                        log(4, TAG, "promo-activity -> " + cls);
                    }
                } catch (Throwable ignored) {
                }
                return chain.proceed();
            });
        } catch (Throwable t) {
            log(4, TAG, "hook startActivity skipped: " + t);
        }
        log(3, TAG, "dialog hooks installed");
    }

    private void hookShowIfPresent(ClassLoader cl, String className) {
        try {
            Class<?> c = Class.forName(className, false, cl);
            hookShow(c.getMethod("show"), false);
            log(3, TAG, "hooked " + className + ".show");
        } catch (ClassNotFoundException e) {
            // 目标版本没有这个类，正常
        } catch (Throwable t) {
            log(4, TAG, "hook " + className + ".show failed: " + t);
        }
    }

    private void hookShow(Method show, boolean unused) {
        hook(show).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
            Dialog dialog = (Dialog) chain.getThisObject();
            if (dialog == null) {
                return chain.proceed();
            }
            if (!Config.nagFree()) {
                return chain.proceed();
            }
            String cls = dialog.getClass().getName();
            String text = collectDialogText(dialog);
            if (NagFilter.shouldBlock(cls, text)) {
                log(4, TAG, "BLOCK(show) " + cls + " | " + brief(text));
                return null; // 不调用原方法：窗口不会被创建，无闪烁
            }
            Object r = chain.proceed();
            scheduleRecheck(dialog);
            log(3, TAG, "pass " + cls + " | " + brief(text));
            return r;
        });
    }

    /** show() 之后文案可能才被填充：80ms 后复查，命中则 dismiss。 */
    private void scheduleRecheck(Dialog dialog) {
        try {
            View decor = dialog.getWindow() != null ? dialog.getWindow().getDecorView() : null;
            if (decor == null) {
                return;
            }
            decor.postDelayed(() -> {
                try {
                    if (!dialog.isShowing() || !Config.nagFree()) {
                        return;
                    }
                    String cls = dialog.getClass().getName();
                    String text = collectDialogText(dialog);
                    if (NagFilter.shouldBlock(cls, text)) {
                        log(4, TAG, "BLOCK(late) " + cls + " | " + brief(text));
                        dialog.dismiss();
                    }
                } catch (Throwable t) {
                    log(4, TAG, "recheck failed: " + t);
                }
            }, RECHECK_DELAY_MS);
        } catch (Throwable t) {
            log(4, TAG, "scheduleRecheck failed: " + t);
        }
    }

    private void hookDialogFragmentOnStart(ClassLoader cl) {
        try {
            Class<?> c = Class.forName("androidx.fragment.app.DialogFragment", false, cl);
            for (Method m : c.getDeclaredMethods()) {
                if (!"onStart".equals(m.getName()) || m.getParameterCount() != 0) {
                    continue;
                }
                hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                    Object r = chain.proceed();
                    if (!Config.nagFree()) {
                        return r;
                    }
                    Object self = chain.getThisObject();
                    try {
                        Object d = self.getClass().getMethod("getDialog").invoke(self);
                        if (d instanceof Dialog) {
                            scheduleRecheck((Dialog) d);
                        }
                    } catch (Throwable ignored) {
                    }
                    return r;
                });
                log(3, TAG, "hooked DialogFragment.onStart");
            }
        } catch (Throwable t) {
            log(4, TAG, "hook DialogFragment skipped: " + t);
        }
    }

    // ---------------------------------------------------------------- 文案采集

    static String collectDialogText(Dialog dialog) {
        StringBuilder sb = new StringBuilder();
        try {
            View msg = dialog.findViewById(android.R.id.message);
            if (msg instanceof TextView) {
                CharSequence cs = ((TextView) msg).getText();
                if (cs != null) {
                    sb.append(cs).append('\n');
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            View decor = dialog.getWindow() != null ? dialog.getWindow().getDecorView() : null;
            if (decor != null) {
                int[] budget = {MAX_NODES};
                walk(decor, sb, budget);
            }
        } catch (Throwable ignored) {
        }
        return sb.toString();
    }

    private static void walk(View v, StringBuilder sb, int[] budget) {
        if (v == null || budget[0] <= 0) {
            return;
        }
        budget[0]--;
        if (v instanceof TextView) {
            CharSequence cs = ((TextView) v).getText();
            if (cs != null && cs.length() > 0) {
                sb.append(cs).append('\n');
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            int n = g.getChildCount();
            for (int i = 0; i < n; i++) {
                walk(g.getChildAt(i), sb, budget);
            }
        }
    }

    static String brief(String s) {
        if (s == null) {
            return "<null>";
        }
        String t = s.replace('\n', ' ').replace('\u0000', ' ').trim();
        return t.length() > 120 ? t.substring(0, 120) + "..." : t;
    }
}
