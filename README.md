# NagFree · 法语助手去弹窗

针对 **法语助手 Android**（`com.eusoft.frhelper`）的 LSPosed 模块：拦截查词、启动过程中不时弹出的会员推广弹窗。

- 只干预「弹窗展示」这一层 UI 行为
- 不修改账号、授权、订阅状态，不伪造会员身份
- 不拦截用户主动点击「开通会员」后的正常购买流程

包名：`io.github.freesol916.frhelper.nagfree`

---

## 一、为什么会有这个弹窗

它不是随机出现的 UI 缺陷，而是**有意设计的免费版转化机制**，频次由服务端下发的广告/活动配置控制，所以表现为「时不时跳出来」。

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

### 触发链路

```
启动 / 查词累计  →  拉取广告活动配置(AdResponseModel)  →  按 display_count / hide_time 节流
      →  统一弹窗构造方法  →  自定义 AlertDialog.show()
```

`AdResponseModel` 的字段包含 `display_count`（展示次数）、`display_time`（展示时机）、`hide_time`（隐藏时长），即频次控制项；本地还有 `pref_dict_total_searchcount`、`pref_launch_count` 这类累计计数参与节流判断。

因此拦截点选在 `Dialog.show()`：无论上游是启动计时、查词计数还是服务端投放，最终都要经过这里。

---

## 二、实现

- **作用域**：仅 `com.eusoft.frhelper`，通过 `IXposedHookLoadPackage` 按包名过滤，不注入其他进程。
- **拦截点 1**：`android.app.Dialog#show()`
  - `beforeHookedMethod`：读取弹窗类名 + 视图树文案，命中规则则 `setResult(null)` —— 窗口不会被创建，**无闪烁**；
  - `afterHookedMethod`：延迟 80ms 复查，兜底处理「文案在 `show()` 之后才填充」的自定义弹窗。
- **拦截点 2**：`Activity#startActivity` —— 仅记录推广类页面跳转，便于后续扩展，默认不拦截。
- **判定规则**（`NagFilter`）
  - 类名命中 `promo|advert|interstitial|activityads|splashad` → 拦截；
  - 文案命中强特征（`开通VIP`、`开通会员`、`查看VIP权益`、`您已试用`、`不会有弹窗打扰`、`延长2周` 等）→ 拦截；
  - 弱特征（`会员`/`VIP`/`订阅`/`续费`/`特惠`/`限时`）**且**同时出现行动号召词（`开通`/`购买`/`立即`/`延长` 等）→ 拦截；
  - 其余一律放行，并在日志中记录，便于补充规则。

判定以文案特征为主，不按类名拦 `VIPBottomDialog`，避免误伤正常购买页。

---

## 三、安装

1. 设备已 Root 并安装 **LSPosed**（本模块使用传统 Xposed API，`xposedminversion=93`）；
2. 安装 `NagFree-1.0.apk`；
3. LSPosed 管理器 → **模块** → 勾选「法语助手去弹窗」；
4. 点进模块 → **作用域** → 勾选「法语助手」；
5. 强行停止法语助手后重新打开。

---

## 四、验证

```bash
adb logcat -c
adb logcat -s NagFree
```

| 日志 | 含义 |
|---|---|
| `v1.0 attached, process=com.eusoft.frhelper` | 模块已注入 |
| `BLOCK(show) ...` / `BLOCK(late) ...` | 该弹窗已被拦截 |
| `pass <类名> \| <文案>` | 该弹窗被放行（带完整文案，便于补规则） |

如果仍有弹窗漏过，把对应 `pass` 行的类名与文案提交到 Issues，在 `NagFilter.STRONG` 中补一条特征即可。

---

## 五、构建

依赖 JDK 21 与 Android build-tools 34（`aapt2` / `zipalign` / `d8` / `apksigner`）。

```bash
VERSION_CODE=1 VERSION_NAME=1.0 bash build.sh
```

默认在 `tools/jdk-21.0.12.1+1`、`tools/sdk/build-tools/34.0.0`、`tools/sdk/platforms/android-34` 查找工具链，可用 `JAVA_HOME` / `BUILD_TOOLS` / `ANDROID_JAR` / `PYTHON` 覆盖。

签名使用仓库内 `release.keystore`（alias / 口令均为 `nagfree`），保证升级可覆盖安装。**该密钥公开，不要用于任何需要保密的场景。**

---

## 六、工程结构

```
NagFree/
├── build.sh                          一键构建（javac + d8 + aapt2 + apksigner）
├── release.keystore                  签名证书（公开）
├── module/
│   ├── AndroidManifest.xml           含 xposedmodule / xposedminversion 元数据
│   ├── assets/xposed_init            入口类声明
│   ├── src/io/github/freesol916/frhelper/nagfree/
│   │   ├── NagFreeModule.java        Hook 主体
│   │   ├── NagFilter.java            判定规则
│   │   └── MainActivity.java         模块说明页
│   └── stubs/de/robv/android/xposed/ Xposed API 编译期桩（不打包）
└── analysis/                         逆向分析脚本（dex 字符串、资源表、R 映射）
```

---

## 七、兼容性

- 目标应用：`com.eusoft.frhelper` v26.9.0（versionCode 34292），Android 16 / arm64-v8a 实测注入正常；
- 其他版本未逐一验证。若新版改动了弹窗构造方式，可能需要在 `NagFilter` 中补充特征。

---

## 八、边界与免责

本模块属于用户对自身设备界面的控制，仅隐藏推广弹窗。

它**不**解除任何付费功能限制、**不**伪造会员身份、**不**影响服务端授权校验 —— 需要 VIP 才能使用的功能仍然需要 VIP。

请自行确认所在地区的法律法规与软件许可协议，使用风险自负。本项目与欧路软件（Eusoft）无任何关联。

## 许可

MIT
