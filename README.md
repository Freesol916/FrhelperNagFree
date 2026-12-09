# NagFree · 法语助手去弹窗 & 功能解锁

针对 **法语助手 Android**（`com.eusoft.frhelper`）的 LSPosed 模块（LibXposed API 102）：

- **去推广弹窗**：拦截查词、启动、退出过程中弹出的会员推广 / 试用到期 / 活动广告窗口；
- **本地权益解锁**：把「已购买 / 已激活」这类**本地判定位**置真，解锁导出、词库、阅读器、听力、背诵、截图取词等本地门控功能；
- 默认实现「只改 UI 与本地判定」，不碰服务端：**需要云端计算的功能（AI 翻译/写作正文、离线词库包下载、发音包）仍以服务端返回为准**。

包名：`io.github.freesol916.frhelper.nagfree`
适配版本：**法语助手 26.11.0（versionCode 34759）**，Android 16/17 实测。
当前模块版本：**1.2**（新增 Activity 级推广页拦截，见 2.2）。

---

## 一、为什么会有这些弹窗

它不是随机出现的 UI 缺陷，而是**有意设计的免费版转化机制**，频次由服务端下发的广告/活动配置节流，所以表现为「时不时跳出来」。

应用资源里直接写着这句话（`string/tool_reg_expire1`）：

> 开通VIP不会有弹窗打扰，还有额外增强功能。
> Become VIP to remove the pop-up window and use advanced features

同一组资源构成完整的「试用到期」弹窗：

| 资源名 | 文案 |
|---|---|
| `tool_reg_expire` | 您已试用一个月 |
| `tool_reg_expire1` | 开通VIP不会有弹窗打扰，还有额外增强功能。 |
| `tool_reg_expire_btn1` | 查看VIP权益 |
| `tool_reg_expire_btn2` | 延长2周 |

### 26.11.0 的现行链路（本版本适配重点）

26.9.0 → 26.11.0 有两处结构性变化：

1. **文案服务端化**：`0x7f110b67..0x7f110b6a` 在代码里已无引用，促销文案改由默认 SharedPreferences 键
   `pref_app_direct_purchase` 里的 JSON（`vipKey / purchaseButtonInfo / promo`）驱动，所以**纯文案匹配不够用**，本版补了数据源 Hook；
2. **新增启动页广告与非 Dialog 通道**：启动页从「弹一个 Dialog」扩到「全屏广告图 + 活动广告列表」，
   由 `o00ooOo0.ᵔٴ`（广告管理器）取数据、`o0O0O0oO.ᵔ.abstract(...)` 创建 VIP 购买 BottomSheet。

26.11.0 里仍然保留的三个弹窗载体：`VIPRecallDialog`（继承 AppCompatDialog）、
`CommonImageDialog`/`ImageDialogBuilder`（图片弹窗）、`CommonBottomSheetDialog`/`VIPBottomDialog`（BottomSheet）。
它们**都没有重写 `show()`**，所以 `Dialog.show()` 这个总闸依然有效。

---

## 二、实现

作用域仅 `com.eusoft.frhelper`（`META-INF/xposed/scope.list` + `staticScope=true`）。

### 2.1 去弹窗

| Hook | 作用 |
|---|---|
| `android.app.Dialog#show` | 按「类名 + 视图树文案」判定，命中即跳过原方法 —— 窗口不会创建，**无闪烁**；80ms 后复查一次，兜住「文案在 `show()` 之后才填充」的弹窗 |
| `AppCompatDialog#show` / `AlertDialog#show` / `BottomSheetDialog#show` | 运行期反射查找，覆盖重写了 `show()` 的框架子类（找不到就跳过） |
| `o00ooOo0.ᵔٴ#else()` → `null` | 启动页广告数据源，直接没有广告可放 |
| `o00ooOo0.ᵔٴ#case()` → 空 List | 活动广告列表，横条广告不再渲染 |
| `o0O0O0oO.ᵔ#abstract(Activity)` | VIP 购买/续费 BottomSheet 的**唯一 Java 创建点**，直接不创建 |

### 2.2 Activity 级推广页拦截（v1.2 新增）

v1.1 只挂了 `Dialog#show` 这一条总闸，对 26.11.0 里**「开通会员」整页推广**无效——
那个页面根本不是 Dialog，而是独立 Activity：

| 事实 | 证据 |
|---|---|
| 类名 `com.eusoft.dict.activity.pref.RegActivity` | `adb shell dumpsys activity` 在弹窗瞬间的 topResumedActivity |
| 生命周期全 native | `RegActivity.onCreate/onResume` 声明为 `native`（基类 `com.eusoft.dict.activity.ʻ` 同）|
| 启动汇聚点 | Activity / Fragment / Context 三条起跳路径最终都走 `Instrumentation#execStartActivity` |

v1.2 增加 `ActivityGuard`，三点布防：

| Hook | 作用 |
|---|---|
| `Instrumentation#execStartActivity`（全部 3 个重载）→ `return null` | 命中推广页就直接吞掉启动，窗口不会创建，**无闪烁**；调用方对返回值做 null 检查，不会 NPE |
| `View#performClick` | 记录「用户真的点了」的时间戳（1.5s 窗口）|
| `Instrumentation#callActivityOnResume` | 兜底：从 PendingIntent / 外部拉起的推广页 resume 后立刻 `finish()` |

**为什么还留「用户点击放行」**：自己到个人中心点「开通会员」仍然打得开（日志 `ALLOW(user)`），
只有程序自己弹的（日志 `BLOCK(start) <类名> | caller=...`）才拦。想彻底静音就在模块页关掉开关。

拦截名单是**精确类名**，不做正则通配，避免误伤正常页面：

```
com.eusoft.dict.activity.pref.RegActivity          # 开通会员 / 注册激活页
com.eusoft.dict.activity.pref.PurchaseWebActivity  # VIP 购买 webview
```

实测（Android 17）：`am start -n com.eusoft.frhelper/com.eusoft.dict.activity.pref.RegActivity`
（绕过应用自身 Instrumentation 的外部拉起）后 3 秒内页面被 `BLOCK(resume)` 收掉，
前台仍是 `MainTabActivity`。

### 2.3 本地权益解锁

| Hook | 作用 |
|---|---|
| `SharedPreferencesImpl#getString("pref_color_1")` → `"1"` | 该键伪装成「主题色下标」，实际是**已购买标志**（`ʻˋ.for`），会被写进 AI 请求体 |
| `SharedPreferencesImpl#getBoolean("key_user_transvip")` → `true` | 翻译权益位（`ʻˋ.new`） |
| `o00ooOo0.ٴˏ#public() / import() / switch(String)` → `true` | 激活卡密模块：已激活 / 已同步 / 校验通过 |

> `ʻˋ` 是 dex2c（娜迦 VMP）的类，`<clinit>` 里直接读上面两个 SP 键算出 `for` / `new`。
> 所以**在读取层伪造**比事后改静态字段可靠得多 —— 后者会触发早期 `<clinit>`，把类打成 `NoClassDefFoundError`。

### 2.4 环境检测压制

法语助手 26.11.0 把 RootBeer 改了名（`o0O0Ooo0.ʽʼ`，25 个检测方法：su/magisk 包名、`which su`、
busybox、`/proc/mounts` RW、`ro.debuggable`、Xposed 管理器包名、`libtoolChecker.so` 原生检测），
汇总进 `ʽʼ.v()Z`。模块把它强制 `false` 并把缓存字段 `throws` 置 `-1`，避免真机 root 环境触发功能降级。

**不动** `androidx.core.app.NativeUtil.classesNIni0(int)`：它是 dex2c 的 native 分派表注册入口，
屏蔽后整个受保护类直接崩。`verifyApp(Context)` 只校验文件完整性，纯 Hook（不改 APK）不会踩到。

---

## 三、安装

1. 设备已 Root 并安装 **LSPosed 2.x**（本模块用 LibXposed API 102，`minApiVersion=102`）；
2. 安装 `NagFree-1.2.apk`；
3. LSPosed 管理器 → **模块** → 勾选「法语助手去弹窗」（作用域已在 APK 内静态声明，无需手动勾）；
4. 强行停止法语助手后重新打开；
5. 打开模块 App 可分别关闭「拦截推广弹窗」与「解锁 VIP 功能」两个开关（改动后需重启法语助手）。

---

## 四、验证

LibXposed API 102 的模块日志写在 **LSPosed 自己的日志**里，不是 `logcat`：

```bash
# 设备侧
adb shell su -c 'ls -t /data/adb/lspd/log/modules_*.log | head -1'
# 或在 LSPosed 管理器 → 日志 里按模块名筛选
```

| 日志 | 含义 |
|---|---|
| `v1.1 attached, pkg=com.eusoft.frhelper, api=102` | 模块已注入 |
| `dialog hooks installed` | 弹窗总闸已挂 |
| `extension hooks done (vip=true, nag=true)` | 扩展 Hook 全部安装成功 |
| `startActivity guard hooked x3` | `execStartActivity` 三个重载全部挂上（API 34 上应为 3）|
| `BLOCK(start) <类名> \| caller=...` | 推广页启动被吞掉；`caller` 是发起跳转的应用内方法，便于下次适配 |
| `ALLOW(user) <类名>` | 用户自己点的，放行 |
| `BLOCK(resume) <类名>` | 兜底生效：推广页已经起来，被立刻 finish |
| `BLOCK(show) <类名> \| <文案>` / `BLOCK(late) ...` | 该弹窗已被拦截 |
| `pass <类名> \| <文案>` | 该弹窗被放行（带完整文案，便于补规则） |

如果仍有弹窗漏过，把对应 `pass` 行的类名与文案提交到 Issues，在 `NagFilter.STRONG` 里补一条特征即可。

---

## 五、构建

依赖 JDK 17+ 与 Android build-tools 34（`aapt2` / `zipalign` / `d8` / `apksigner`），
外加 libxposed `api-102.0.0.aar` 里解出的 `classes.jar`。无 Gradle。

```bash
VERSION_CODE=3 VERSION_NAME=1.2 bash build.sh
```

可用环境变量覆盖：`SDK` / `BUILD_TOOLS` / `ANDROID_JAR` / `LIBXPOSED_JAR` / `AAPT2` / `KS`。
产物为 `NagFree-<版本>.apk`。

签名使用仓库内 `release.keystore`（alias / 口令均为 `nagfree`），与 1.0 同一张证书，可覆盖升级。
**该密钥公开，不要用于任何需要保密的场景。**

---

## 六、工程结构

```
FrhelperNagFree/
├── build.sh                          一键构建（javac + d8 + aapt2 + apksigner）
├── release.keystore                  签名证书（公开）
├── module/
│   ├── AndroidManifest.xml
│   ├── META-INF/xposed/
│   │   ├── module.prop               minApiVersion / targetApiVersion / staticScope
│   │   ├── java_init.list            入口类
│   │   └── scope.list                静态作用域：com.eusoft.frhelper
│   └── src/io/github/freesol916/frhelper/nagfree/
│       ├── NagFreeModule.java        LibXposed API 102 入口 + 弹窗总闸
│       ├── ActivityGuard.java        Activity 级推广页拦截（execStartActivity / resume 兜底）
│       ├── NagFilter.java            判定规则（类名 / 强文案 / 弱文案+CTA）
│       ├── ExtensionHooks.java       广告数据源、权益位、激活模块、检测压制
│       ├── Config.java               目标进程侧开关缓存（ContentResolver.call）
│       ├── ConfigProvider.java       只读开关 provider
│       └── MainActivity.java         模块说明页 + 开关
└── analysis/                         逆向脚本与两份分析报告（vip-findings.md / ad-detect.md）
```

---

## 七、兼容性

- 目标应用：`com.eusoft.frhelper` **26.11.0（versionCode 34759）**，Android 17 / arm64-v8a 实测注入与 Hook 正常；
- 26.9.0 已在 1.0 版本验证过，1.1/1.2 的混淆类名只对 26.11.0 有效——**应用升级后类名可能漂移**，
  漂移时对应 Hook 会记一条日志并跳过，不会影响其他 Hook；
- 与其它同作用域模块（例如同时装了其它 VIP 模块）可以共存，但两者会各自 hook 同一批方法，行为以先加载者为准。

---

## 八、边界

本模块做两件事：**隐藏推广弹窗**、**改动本地权益判定**。

- 不修改账号、订单、支付流程，不伪造服务端返回；
- VIP 到期时间在客户端**没有可信表示**（只有布尔权益 + 服务端错误码 401/402/412），因此不存在「伪造到期时间」这回事；
- AI 翻译/写作的正文、离线词库包、发音包由 `api.frdic.com/api/v2/*` 返回，Hook 只能省掉「弹购买窗」这一步，
  拿不到服务端不给的内容；
- 本项目与欧路软件（Eusoft）无任何关联，使用风险自负。

## 许可

MIT
