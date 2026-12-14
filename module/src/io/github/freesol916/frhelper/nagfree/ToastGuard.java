package io.github.freesol916.frhelper.nagfree;

import android.widget.Toast;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * Toast 级提示拦截（v1.3 新增）。
 *
 * <p>26.11.0 有若干提示不走 Dialog、也不是 Activity，而是**系统 Toast**：
 * 例如「您的学习账号已经在其他设备上登录，当前设备将被取消激活」——
 * 文案由服务端下发（APK 资源里搜不到），窗口类型是 {@code u0 Toast}。
 * Dialog / Activity 两层钩子都碰不到它，只能在 {@code Toast#show()} 上拦。</p>
 *
 * <p>Toast 文案存在私有字段 {@code mText}；自定义 view 的 Toast（{@code setView}）
 * 该字段可能为空，届时退化为遍历 view 树取文本。</p>
 */
final class ToastGuard {

    /** 命中任意一条即吞掉这条 Toast。文案来自服务端，只能按片段匹配。 */
    private static final String[] BLOCKED = {
            "其他设备上登录", "已在其他设备", "取消激活", "将被取消",
            "账号已在别处", "账号异常",
    };

    private static Field fText;
    private static boolean fieldResolved;

    private ToastGuard() {
    }

    static void install(XposedModule m, ClassLoader cl) {
        try {
            Method show = Toast.class.getMethod("show");
            m.hook(show).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                Toast t = (Toast) chain.getThisObject();
                if (t == null || !Config.nagFree()) {
                    return chain.proceed();
                }
                String text = textOf(t);
                if (text != null && shouldBlock(text)) {
                    m.log(4, NagFreeModule.TAG, "BLOCK(toast) " + NagFreeModule.brief(text));
                    return null; // 不 show：系统不会创建 Toast 窗口
                }
                return chain.proceed();
            });
            m.log(3, NagFreeModule.TAG, "toast guard installed");
        } catch (Throwable t) {
            m.log(4, NagFreeModule.TAG, "hook Toast.show skipped: " + t);
        }
    }

    private static boolean shouldBlock(String text) {
        for (String s : BLOCKED) {
            if (text.contains(s)) {
                return true;
            }
        }
        return false;
    }

    private static String textOf(Toast t) {
        CharSequence cs = null;
        try {
            if (!fieldResolved) {
                fieldResolved = true;
                try {
                    fText = Toast.class.getDeclaredField("mText");
                    fText.setAccessible(true);
                } catch (Throwable ignored) {
                }
            }
            if (fText != null) {
                Object v = fText.get(t);
                if (v instanceof CharSequence) {
                    cs = (CharSequence) v;
                }
            }
        } catch (Throwable ignored) {
        }
        if (cs == null) {
            try {
                Object v = t.getView();
                if (v instanceof android.view.View) {
                    StringBuilder sb = new StringBuilder();
                    int[] budget = {40};
                    NagFreeModule.walk((android.view.View) v, sb, budget);
                    cs = sb;
                }
            } catch (Throwable ignored) {
            }
        }
        return cs == null ? null : cs.toString();
    }
}
