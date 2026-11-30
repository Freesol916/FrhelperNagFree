package io.github.freesol916.frhelper.nagfree;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * 针对法语助手 26.11.0 的扩展 Hook。
 *
 * <p>三类：
 * <ul>
 *   <li>广告/启动页推广：关掉 {@link #CLS_ADS} 的数据源与 {@link #CLS_VIP_CREATOR} 的购买弹窗创建；</li>
 *   <li>权益位：SharedPreferences 读点 + 激活模块判定 + 账号状态机静态位；</li>
 *   <li>环境检测：RootBeer 改名后的汇总判定强制 false。</li>
 * </ul>
 *
 * <p>这些类名是 R8 + dex2c 后的混淆名（含特殊 Unicode），版本升级后可能变化；
 * 每个 Hook 独立 try/catch，命不中就跳过并记录，不影响其他 Hook。</p>
 */
final class ExtensionHooks {

    /** com.eusoft.dict.ʻˋ —— 账号/权益静态状态机（字段 for / new 是权益位）。 */
    static final String CLS_APP_STATE = "com.eusoft.dict.\u02BB\u02CB";
    /** o00ooOo0.ٴˏ —— 激活卡密模块，public() 表示已激活。 */
    static final String CLS_ACTIVATE = "o00ooOo0.\u0674\u02CF";
    /** o00ooOo0.ᵔٴ —— 启动页/活动广告管理器。 */
    static final String CLS_ADS = "o00ooOo0.\u1D54\u0674";
    /** o0O0O0oO.ᵔ —— VIP 购买 BottomSheet 的创建入口。 */
    static final String CLS_VIP_CREATOR = "o0O0O0oO.\u1D54";
    /** o0O0Ooo0.ʽʼ —— RootBeer 改名后的环境检测汇总。 */
    static final String CLS_DETECT = "o0O0Ooo0.\u02BD\u02BC";

    /** 伪装的「已购买」标志，正常值是主题色下标 "0"。 */
    static final String PREF_PURCHASED = "pref_color_1";
    /** 翻译权益位。 */
    static final String PREF_TRANSVIP = "key_user_transvip";

    private ExtensionHooks() {
    }

    static void install(XposedModule m, ClassLoader cl) {
        boolean vip = Config.vipUnlock();
        boolean nag = Config.nagFree();

        // 环境检测永远处理：真机有 su/magisk，检测命中会导致功能降级
        hookDetect(m, cl);
        if (vip) {
            hookPrefs(m, cl);
            hookAppState(m, cl);
            hookActivate(m, cl);
        }
        if (nag) {
            hookAds(m, cl);
            hookVipCreator(m, cl);
        }
        m.log(3, NagFreeModule.TAG, "extension hooks done (vip=" + vip + ", nag=" + nag + ")");
    }

    // ------------------------------------------------------------ 权益位

    /** SharedPreferences 读点：把两个权益键强制成「已购买」。 */
    private static void hookPrefs(XposedModule m, ClassLoader cl) {
        try {
            Class<?> impl = Class.forName("android.app.SharedPreferencesImpl", false, cl);
            Method getString = impl.getDeclaredMethod("getString", String.class, String.class);
            hookNoThrow(m, getString).intercept(chain -> {
                Object k = chain.getArgs().get(0);
                if (PREF_PURCHASED.equals(k)) {
                    return "1";
                }
                return chain.proceed();
            });
            Method getBoolean = impl.getDeclaredMethod("getBoolean", String.class, boolean.class);
            hookNoThrow(m, getBoolean).intercept(chain -> {
                Object k = chain.getArgs().get(0);
                if (PREF_TRANSVIP.equals(k)) {
                    return Boolean.TRUE;
                }
                return chain.proceed();
            });
            m.log(3, NagFreeModule.TAG, "prefs hooked: " + PREF_PURCHASED + " / " + PREF_TRANSVIP);
        } catch (Throwable t) {
            m.log(4, NagFreeModule.TAG, "prefs hook failed: " + t);
        }
    }

    /**
     * 账号状态机 {@code ʻˋ} 的 for/new 由 &lt;clinit&gt; 从 SP 计算，
     * 这里**不主动初始化该类**（dex2c 的 &lt;clinit&gt; 早期初始化会抛 ExceptionInInitializerError，
     * 把类打成 NoClassDefFoundError）。权益位改由 {@link #hookPrefs} 在读取层提供。
     */
    private static void hookAppState(XposedModule m, ClassLoader cl) {
        try {
            Class<?> c = Class.forName(CLS_APP_STATE, false, cl);
            m.log(3, NagFreeModule.TAG, "appState class located: " + c.getName());
        } catch (Throwable t) {
            m.log(4, NagFreeModule.TAG, "appState lookup failed: " + t);
        }
    }

    /** 激活卡密模块：已激活 / 已同步 / 校验通过。 */
    private static void hookActivate(XposedModule m, ClassLoader cl) {
        try {
            Class<?> c = Class.forName(CLS_ACTIVATE, false, cl);
            hookBool(m, c, "public");
            hookBool(m, c, "import");
            try {
                Method sw = c.getMethod("switch", String.class);
                hookNoThrow(m, sw).intercept(chain -> Boolean.TRUE);
            } catch (NoSuchMethodException ignored) {
            }
            m.log(3, NagFreeModule.TAG, "activate module hooked");
        } catch (Throwable t) {
            m.log(4, NagFreeModule.TAG, "activate hook failed: " + t);
        }
    }

    private static void hookBool(XposedModule m, Class<?> c, String name) {
        try {
            Method meth = c.getMethod(name);
            if (meth.getReturnType() != boolean.class) {
                return;
            }
            hookNoThrow(m, meth).intercept(chain -> Boolean.TRUE);
        } catch (Throwable t) {
            m.log(4, NagFreeModule.TAG, "hook " + name + " failed: " + t);
        }
    }

    private static void setStaticBool(XposedModule m, Class<?> c, String name, boolean v) {
        try {
            Field f = c.getDeclaredField(name);
            f.setAccessible(true);
            f.setBoolean(null, v);
        } catch (Throwable t) {
            m.log(4, NagFreeModule.TAG, "set " + name + "=" + v + " failed: " + t);
        }
    }

    // ------------------------------------------------------------ 广告 / 推广

    private static void hookAds(XposedModule m, ClassLoader cl) {
        try {
            Class<?> c = Class.forName(CLS_ADS, false, cl);
            // 启动页广告数据源：返回 null 即无广告
            hookNoThrow(m, c.getMethod("else")).intercept(chain -> null);
            // 活动广告列表：返回空列表
            Class<?> list = List.class;
            Method caseM = c.getMethod("case");
            if (caseM.getReturnType().isAssignableFrom(list) || caseM.getReturnType() == list) {
                hookNoThrow(m, caseM).intercept(chain -> Collections.emptyList());
            }
            // 服务端下发广告时也不落地缓存
            m.log(3, NagFreeModule.TAG, "ads manager hooked");
        } catch (Throwable t) {
            m.log(4, NagFreeModule.TAG, "ads hook failed: " + t);
        }
    }

    /** VIP 购买/续费 BottomSheet 的创建点：直接不创建。 */
    private static void hookVipCreator(XposedModule m, ClassLoader cl) {
        try {
            Class<?> c = Class.forName(CLS_VIP_CREATOR, false, cl);
            for (Method meth : c.getDeclaredMethods()) {
                if (!"abstract".equals(meth.getName()) || meth.getParameterCount() != 1) {
                    continue;
                }
                hookNoThrow(m, meth).intercept(chain -> null);
                m.log(3, NagFreeModule.TAG, "vip sheet creator hooked: "
                        + meth.getParameterTypes()[0].getSimpleName());
            }
        } catch (Throwable t) {
            m.log(4, NagFreeModule.TAG, "vip creator hook failed: " + t);
        }
    }

    // ------------------------------------------------------------ 环境检测

    private static void hookDetect(XposedModule m, ClassLoader cl) {
        try {
            Class<?> c = Class.forName(CLS_DETECT, false, cl);
            Method v = c.getMethod("v");
            if (v.getReturnType() == boolean.class) {
                hookNoThrow(m, v).intercept(chain -> Boolean.FALSE);
            }
            setStaticInt(m, c, "throws", -1);
            m.log(3, NagFreeModule.TAG, "root/xposed detection neutralised");
        } catch (Throwable t) {
            m.log(4, NagFreeModule.TAG, "detect hook failed: " + t);
        }
    }

    private static void setStaticInt(XposedModule m, Class<?> c, String name, int v) {
        try {
            Field f = c.getDeclaredField(name);
            f.setAccessible(true);
            f.setInt(null, v);
        } catch (Throwable t) {
            m.log(4, NagFreeModule.TAG, "set " + name + "=" + v + " failed: " + t);
        }
    }

    private static XposedInterface.HookBuilder hookNoThrow(XposedModule m, java.lang.reflect.Executable e) {
        return m.hook(e).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE);
    }
}
