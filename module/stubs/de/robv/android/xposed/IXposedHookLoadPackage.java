package de.robv.android.xposed;

/**
 * 编译期桩代码（compileOnly）。
 * 运行期由 LSPosed 框架提供真实实现，本文件不会被打包进 APK。
 */
public interface IXposedHookLoadPackage {
    void handleLoadPackage(de.robv.android.xposed.callbacks.XC_LoadPackage.LoadPackageParam lpparam) throws Throwable;
}
