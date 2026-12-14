# NagFree

<p align="center">
  <a href="https://github.com/Freesol916/FrhelperNagFree/releases/latest">
    <img alt="Release" src="https://img.shields.io/github/v/release/Freesol916/FrhelperNagFree?style=for-the-badge&labelColor=0d1117&color=00e5ff&logo=github&logoColor=white">
  </a>
  <a href="https://github.com/Freesol916/FrhelperNagFree/releases">
    <img alt="Downloads" src="https://img.shields.io/github/downloads/Freesol916/FrhelperNagFree/total?style=for-the-badge&labelColor=0d1117&color=39ff88&logo=android&logoColor=white">
  </a>
  <a href="https://github.com/Xposed-Modules-Repo/io.github.freesol916.frhelper.nagfree">
    <img alt="LSPosed" src="https://img.shields.io/badge/LSPosed-API%20102-a855f7?style=for-the-badge&labelColor=0d1117">
  </a>
  <img alt="Target" src="https://img.shields.io/badge/%E6%B3%95%E8%AF%AD%E5%8A%A9%E6%89%8B-26.11.0-a78bfa?style=for-the-badge&labelColor=0d1117">
</p>

法语助手（`com.eusoft.frhelper`）的 LSPosed 模块：拦推广弹窗、拦整页推广、拦账号提示 Toast，
并把本地权益判定位置真。作用域仅 `com.eusoft.frhelper`（`staticScope=true`）。

包名 `io.github.freesol916.frhelper.nagfree` · 适配 **26.11.0（versionCode 34759）**，Android 16/17 实测。

## 推广有三个通道，所以要三层钩子

这个 App 的推广不是一种形态，2026 年这一版同时用三种，漏一层就会漏弹：

| 通道 | 形态 | 钩子 |
|---|---|---|
| 弹窗 | `Dialog` / `BottomSheetDialog` / `DialogFragment` | `Dialog#show` 及框架子类的 `show`，命中即不调用原方法——窗口不会创建，无闪烁 |
| 整页推广 | 独立 Activity `com.eusoft.dict.activity.pref.RegActivity`（「开通会员」页） | `Instrumentation#execStartActivity` 全部 3 个重载，命中即 `return null`；`callActivityOnResume` 兜底 `finish` |
| 系统提示 | `Toast`（如「学习账号已在其他设备登录，当前设备将被取消激活」） | `Toast#show`，读私有字段 `mText`，命中即不 show |

判定规则在 `NagFilter`（类名 + 强文案 + 弱文案配合行动号召）与各 Guard 的关键词表里，
文案匹配都带「命不中就跳过并记日志」的兜底，应用升级后类名漂移不会波及其他钩子。

### 用户主动操作会放行

`View#performClick` 会给「用户真的点了」打一个 1.5s 的时间戳：
自己到个人中心点「开通会员」仍然打得开（日志 `ALLOW(user)`），
只有程序自动弹的（日志 `BLOCK(start) … | caller=…`）才拦。

## 本地权益解锁

| 位置 | 处理 |
|---|---|
| `SharedPreferencesImpl#getString("pref_color_1")` | 返回 `"1"`（该键名为主题色下标，实为已购买标志）|
| `SharedPreferencesImpl#getBoolean("key_user_transvip")` | 返回 `true`（翻译权益位）|
| `o00ooOo0.ٴˏ#public() / import() / switch(String)` | 返回 `true`（激活卡密模块：已激活 / 已同步 / 校验通过）|

`com.eusoft.dict.ʻˋ` 是 dex2c（娜迦 VMP）保护的类，`<clinit>` 里直接读上面两个 SP 键算出权益位，
所以**在读取层伪造**比事后改静态字段可靠——后者会触发早期 `<clinit>`，把类打成 `NoClassDefFoundError`。

## 环境检测

26.11.0 把 RootBeer 改了名（`o0O0Ooo0.ʽʼ`，25 个检测方法：su/magisk 包名、`which su`、busybox、
`/proc/mounts` 可写、`ro.debuggable`、Xposed 管理器包名、`libtoolChecker.so`），
模块把汇总判定 `ʽʼ.v()` 强制 `false` 并把缓存字段置 `-1`，避免真机 root 环境触发功能降级。

不动 `androidx.core.app.NativeUtil.classesNIni0(int)`：它是 dex2c 的 native 分派表注册入口，屏蔽后受保护类直接崩。

## 安装

1. 设备已 Root，装好 LSPosed 2.x（本模块 `minApiVersion=102`）；
2. 安装 `NagFree-1.3.apk`；
3. LSPosed 管理器 → 模块 → 勾选「法语助手去弹窗」（作用域已在 APK 内静态声明）；
4. 强行停止法语助手后重新打开；
5. 模块 App 里可分别关闭「拦截推广弹窗」与「解锁 VIP 功能」，改动后需重启法语助手。

## 验证是否生效

LibXposed API 102 的模块日志写在 LSPosed 自己的日志里，不是 `logcat`：

```bash
adb shell su -c 'ls -t /data/adb/lspd/log/modules_*.log | head -1'
# 或 LSPosed 管理器 → 日志 → 按模块名筛选
```

| 日志 | 含义 |
|---|---|
| `v1.3 attached, pkg=com.eusoft.frhelper` | 模块已注入 |
| `dialog hooks installed` | 弹窗总闸已挂 |
| `startActivity guard hooked x3` | Activity 拦截挂上（API 34 上应为 3）|
| `toast guard installed` | Toast 拦截挂上 |
| `BLOCK(show)` / `BLOCK(late)` | 弹窗被拦 |
| `BLOCK(start) <类名> \| caller=...` | 整页推广被吞，`caller` 是发起跳转的应用内方法 |
| `ALLOW(user) <类名>` | 用户自己点的，放行 |
| `BLOCK(resume)` | 兜底：推广页已起来，被立刻 finish |
| `BLOCK(toast) <文案>` | 系统 Toast 被吞，窗口未创建 |

还漏的弹窗，把 `pass` 行的类名与文案发到 Issues，在 `NagFilter.STRONG` 补一条特征即可。

## 已知限制

- 文案类判定依赖关键词；服务端换文案时按日志补词即可；
- 混淆类名（`o00ooOo0.*`、`o0O0O0oO.*`、`o0O0Ooo0.*`）只对 26.11.0 有效，升级后会漂移，漂移时记日志并跳过；
- Toast 拦截只影响显示，账号侧的「多设备登录」判定仍在服务端：要彻底消失得让另一台设备退出登录，或本机退出（退出后云同步、生词本不可用）；
- AI 翻译/写作正文、离线词库包、发音包由 `api.frdic.com` 返回，客户端 Hook 拿不到服务端不给的内容。

## 构建

无 Gradle，依赖 JDK 17+、Android build-tools 34、libxposed `api-102.0.0.aar` 里解出的 `classes.jar`：

```bash
VERSION_CODE=4 VERSION_NAME=1.3 bash build.sh
```

产物 `NagFree-<版本>.apk`，签名用仓库内 `release.keystore`（alias / 口令均为 `nagfree`，
**该密钥公开，不要用于需要保密的场景**）。

## 工程结构

```
├── build.sh                     javac + d8 + aapt2 + apksigner
├── publish-official.sh          往 Xposed-Modules-Repo 发版（该仓库 Actions 被组织策略禁用）
├── module/
│   ├── META-INF/xposed/         module.prop / java_init.list / scope.list
│   └── src/…/nagfree/
│       ├── NagFreeModule.java   入口 + Dialog 总闸
│       ├── NagFilter.java       判定规则
│       ├── ActivityGuard.java   Activity 级推广页拦截
│       ├── ToastGuard.java      Toast 级提示拦截
│       ├── ExtensionHooks.java  广告数据源、权益位、激活模块、检测压制
│       ├── Config.java          目标进程侧开关缓存
│       ├── ConfigProvider.java  只读开关 provider
│       └── MainActivity.java    模块说明页 + 开关
└── analysis/                    逆向脚本与三份分析记录
```

## 许可

MIT。本项目与欧路软件（Eusoft）无任何关联，使用风险自负。
