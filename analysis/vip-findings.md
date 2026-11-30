# 法语助手 26.11.0（com.eusoft.frhelper / 34759）VIP 判定静态分析

分析方式：纯静态（smali + assets + lib 清单），未联网、未安装、未改 `module/`。
所有签名均来自 `work/new/sm1..sm7` 的实际 smali 文本，行号可直接复核。

---

## 0. 结论速览（先看这段）

1. **不存在「一个 `UserManager.isVip()` 统一收口」的设计**。VIP 判定分两层：
   - **本地层（可 Hook）**：`Lcom/eusoft/dict/ʻˋ;`（账号/权益静态状态机）+ `Lo00ooOo0/ٴˏ;`（激活卡密模块）。
     全部「本地激活型」门控（导出、词库、离线包、阅读器、听力、背诵）最终都会落到这两者的某个 `Z` 方法上。
   - **服务端层（不可 Hook）**：AI 翻译/写作的真实结果由 `api.frdic.com/api/v2/...` 返回，
     客户端只是把 HTTP `code` 映射成 401/402/412，再把 `needVip()/needPurchase()` 变成弹窗。
     Hook 掉这些只改变「提示」，**拿不到正文**。
2. **单点价值最高**：`Lo00ooOo0/ٴˏ;->public()Z` 与 `Lcom/eusoft/dict/ʻˋ;->for:Z` 一起置真，
   可以同时覆盖「激活卡密」分支和「订阅权益」分支的本地门控（见 §3.4）。
3. **VIP 到期时间没有本地可信表示**：找不到任何「`Long` 时间戳 / `Date` 字段 → 与 `System.currentTimeMillis()` 比较」的 VIP 过期逻辑。
   到期信息只以「权益布尔」和「错误码」的形式从服务端下发。伪造到期时间 = 伪造服务端应答（见 §4）。
4. **`com/eusoft/frhelper/vip/**` 那 2050 个类基本是垃圾/诱饵代码**，不是签名校验（见 §1.3）。别在那浪费时间。
5. 关键「字符串」全部是 `XOR(8 字节密钥)` 的静态数组，可在 smali 里直接解出（§8 给了算法与已验证样本）。

---

## 1. 加固与混淆事实（决定了 Hook 的可行性边界）

### 1.1 娜迦（Nagain）VMP / dex2c

`sm1/androidx/core/app/NativeUtil.smali`：

```
.method static constructor <clinit>()V
    const-string v0, "np"
    invoke-static {v0}, Ljava/lang/System;->loadLibrary(Ljava/lang/String;)V
```

对应 `apk/lib/arm64-v8a/libnp.so`。该类只暴露 6 个入口：

```
public static native void classesIni0(I)V      // classes.dex  的受保护类
public static native void classes2Ini0(I)V
public static native void classes3Ini0(I)V
public static native void classes4Ini0(I)V
public static native void classes5Ini0(I)V
public static native void classes6Ini0(I)V
public static native void verifyApp(Landroid/content/Context;)V
```

- 每个被 dex2c 的类，其 `<clinit>` 第一句就是 `invoke-static {0xNNN}, Landroidx/core/app/NativeUtil;->classesNIni0(I)V`
  （全 dex 共 **2039** 处）。`I` 是该类的原生分派表索引。
- **⚠ 绝对不能 Hook 掉 `classesNIni0`**：它负责给该类的 `native` 方法装 JNI 实现，屏蔽后 `native` 方法直接崩。
- `verifyApp(Context)` 是签名/完整性校验入口（smali 里**没有 Java 调用点**，由 `libnp.so` 在 `classesNIni0` 恢复流程里自调），
  是唯一可以安全置空的原生入口。
- 另有 `apk/lib/arm64-v8a/libtoolChecker.so`（反调试/工具检测），`libucrash*`（友盟），与本议题无关。

**受保护（方法声明为 `native`、无 smali 体）的核心类**：

| 类 | 作用 | 说明 |
|---|---|---|
| `Lcom/eusoft/dict/ʻˋ;` | 账号 / 权益静态状态机 | 只有 2 个静态字段 + 40 余个 native 方法 |
| `Lcom/eusoft/dict/ˊ;` | 全部 HTTP API 层（单例，`j()`） | 全局 native，URL/JSON 键在 so 内 |
| `Lo00ooOo0/ٴˏ;` | 激活卡密模块 | 47 个成员，绝大多数 native |
| `Lcom/eusoft/dict/model/AiTransModel;` | AI 翻译引擎模型 | 字段普通、getter native |
| `Lcom/eusoft/dict/model/LoginResponse;` | 登录应答 | 字段普通、getter native |

> **Hook 可行性**：LibXposed/LSPlant 的 `hook(method)` 替换的是 ART 方法入口，`native` 方法一样可以拦截。
> 但要注意：如果 `libnp.so` 在 **native 内部直接调用另一段 native 实现**（不走 JNI 桥），该调用不会被 Java 层 Hook 看见。
> 这是本 App 上「Hook 生效但个别路径仍按原逻辑走」的唯一技术原因。

### 1.2 字符串加密（关键，用来定位一切键名）

两种等价实现，都是 **与 8 字节密钥循环异或**：

```
Lo00oOOOo/ˈـ;->for([B[B)Ljava/lang/String;     // key = 第二个参数
Lo00oOo0o/ʻᴵ;->for([B[B)Ljava/lang/String;      // 同上
```

已手工验证解出的字符串（100% 可信，均为本报告后续引用的依据）：

| 密文出处 | 明文 |
|---|---|
| `sm3/o00oOo0o/ʻʻ.smali` V8 | `pref_app_direct_purchase` |
| 同 W8 | `pref_gold_info_share` |
| `sm2/com/eusoft/dict/ʻˋ.smali` `<clinit>` | `pref_color_1`（默认 `"0"`）、`key_user_transvip`（boolean，默认 false） |
| `sm3/o00oOo00/ᴵᴵ.smali` break/class/catch | `_reader_` / `_ting_` / `_recite_` |
| `sm3/com/eusoft/dict/ui/widget/VIPBottomDialog.smali` getLocalVIPInfo | `button` / `button1` / `promo` / `key` |
| `sm4/o00ooOo0/ᐧᵎ.smali` | `visitorid`、`https://api.frdic.com/api/v2/auth/LoginAccountWithOpenId`、`application/json` |
| `sm2/com/eusoft/dict/AiWriterBuilder.smali` | `true`（`ʻˋ.for` 为真时写入请求体） |

### 1.3 `com/eusoft/frhelper/vip/**` 是诱饵，不是授权逻辑

抽检 `sm3/com/eusoft/frhelper/vip/scfyqq16/Urlsci8.smali`（2050 个同类文件之一）：

- 方法名随机（`odksvh7`、`chxprc2`、`tmqetd3`…）；
- 方法体是 `System.out.println("Hello")`、`"Time travelling, woo hoo!"`、`"Time stood still!"`；
- `eojnxb1()/iypfta0()/ztrznf5()` 返回 `new Date()`（**就是任务描述里提到的「Date 返回值方法」**）；
- 全部无外部调用者（整个包没有任何 `invoke-*` 指向真实业务类）。

结论：这批类是 R8 + 噪声生成器的产物，**没有任何校验、授权或到期计算能力**。VIP 逻辑一律在 §2/§3 的类里。

---

## 2. VIP 状态从哪里来

### 2.1 SharedPreferences：只有一个文件

`sm2/o00oOo00/ﾞﾞ.smali`（`Landroid/app/Application;` 的子类，App 的 Application）`onCreate()`：

```
invoke-static {p0}, Landroid/preference/PreferenceManager;->getDefaultSharedPreferences(Landroid/content/Context;)Landroid/content/SharedPreferences;
move-result-object v0
sput-object v0, Lo00oOo00/ﾞﾞ;->f:Landroid/content/SharedPreferences;
```

- **SP 文件名**：`com.eusoft.frhelper_preferences.xml`（`getDefaultSharedPreferences` 默认命名，`/data/data/com.eusoft.frhelper/shared_prefs/`）。
- **全局句柄**：`Lo00oOo00/ﾞﾞ;->f:Landroid/content/SharedPreferences;`（全 App 644 处引用都走这个静态字段）。
- 没有 `pref_xxx` 命名的独立 SP 文件；`pref_` 只是**键名前缀**。

### 2.2 与 VIP 直接相关的键（已解出，精确）

| 键 | 类型 | 读取点 | 语义（据调用链推断） |
|---|---|---|---|
| `pref_color_1` | `String`（默认 `"0"`） | `Lcom/eusoft/dict/ʻˋ;-><clinit>` → `static for:Z` | **伪装成主题色的「已购/已激活」权益位**：`for = "1".equals(getString("pref_color_1","0"))` |
| `key_user_transvip` | `boolean`（默认 false） | 同上 → `static new:Z` | **翻译 VIP（trans VIP）本地标记** |
| `pref_app_direct_purchase` | `String`(JSON) | `VIPBottomDialog.getLocalVIPInfo()`、`VIPRecallDialog`、`com/eusoft/dict/ʿ$ˋ` | 直购（IAP）弹窗配置，JSON 形如 `{"button":..,"button1":..,"promo":..,"key":..}`（4 个子键已解出） |
| `pref_gold_info_share` | `String` | `sm3/o00oOo0o/ʻʻ.smali` 内常量 | 金币/分享信息（非权益） |
| `pref_server_utc_time` | `String` | 常量池 `Lo00oOo0o/ʽʽ;->interface` | 服务端 UTC 时间（**明文常量但无引用者，疑似遗留**） |
| `pref_app_cancel_purchase_last_stamp` | `String` | 常量池 `Lo00oOo0o/ʽʽ;->volatile` | 取消购买时间戳（购买流程，非 VIP 到期） |

> 说明：任务里提到的 `is_vip` / `expire` / `level` / `vip_end_time` **不作为 SP 键存在**。
> 这些是服务端 JSON 的字段名（见 2.4），客户端不落盘到期时间。

### 2.3 账号/权益静态状态机：`Lcom/eusoft/dict/ʻˋ;`

（`sm2/com/eusoft/dict/ʻˋ.smali`，481 行，**类体全部是 native 声明**）

```java
public final class com.eusoft.dict.ʻˋ {
    public static boolean for;   // = "1".equals(SP.getString("pref_color_1","0"))   ← 权益位
    public static boolean new;   // = SP.getBoolean("key_user_transvip", false)      ← 翻译 VIP

    // 判定类（返回 Z）
    public static native boolean abstract();     // ★ 全 App 调用最多（≈50 处）—— 已确认是「是否已登录」
    public static native boolean continue();     // 直购通道是否可用（VIPRecallDialog/WebView 用）
    public static native boolean private();      // 阅读器/图片分享分支（PictureShareFragment 等）
    public static native boolean strictfp();     // 是否附带 visitorid（登录请求体）
    public static native boolean package();      // 无调用者
    public static native boolean continue();
    public static native boolean instanceof();   // 另有 import()/goto()/try()/while()… 返回 String

    // 取值类（返回 String / 模型）
    public static native String  import();       // visitorid
    public static native String  goto(); class(); case(); const(); public(); return(); this(); try(); while();
    public static native List    static();
    public static native com.eusoft.dict.model.EuUserSampleInfo switch();

    // 写入类
    public static native void a(boolean);  h(boolean);  e(int);  f(int);  d(String);  b(String);
                              c(String);  g(String);  implements(String);  instanceof(String);
                              synchronized(String);  transient(String);  volatile();  interface();
                              protected();  static();  private();  class();  new();
}
```

要点：
- `abstract()Z` = **登录态**（验证：`AIExplainChatDialog.show()` 里 `if (!abstract())` 直接 `startActivity(LoginActivity)`）。不要把它当成 VIP 位去 Hook，否则会误伤登录流程。
- `for` / `new` 两个**静态布尔**才是权益位；它们在 `<clinit>` 里一次性从 SP 读出后缓存，**运行期改 SP 不生效，必须重启或直接改字段**。

### 2.4 服务端 JSON 字段（模型字段名 = JSON 键名）

这些模型都没有 `@SerializedName`，走 gson/反射按**字段名**映射，因此 JSON 键名就是字段名：

| 类 | 字段 | 类型 | 说明 |
|---|---|---|---|
| `Lcom/eusoft/dict/model/SimulationModel;` | `is_vip:Z` | bool | 模拟考试/口语模块的 VIP 位（**全 dex 无 Java 读写点 → 反射赋值/死字段**） |
| `Lcom/eusoft/dict/model/TransEngineModel;` | `useTransVip:Z` | bool | 该 AI 引擎是否「翻译 VIP 专享」；会被**写进请求体发给服务端**（`AIExplainChatDialog:1323`、`AIAnalyseChatView:5005`） |
| `Lcom/eusoft/dict/model/AiTransModel;` | `support_trans_vip:Z` | bool | 引擎是否支持翻译 VIP（`AITransEngineConfigDialog` 用来打角标） |
| `Lcom/eusoft/dict/model/AiTransModel;` | `isTransVipOnly()Z` | native | 引擎级「只对 trans VIP 开放」判定 |
| `Lcom/eusoft/dict/activity/wordcard/model/AiMakeSentenceModel;` | `needPurchaseOrVip:Z` | bool | 造句功能的服务端提示位 |
| `Lcom/eusoft/dict/model/LoginResponse;` | `userid/token/nickname/email/gender/username/expirein:String` | — | 登录应答；`expirein` 是 **token 有效期字符串**，不是 VIP 到期 |

`TransExtensionClientJsBridgeApi$CompactUserInfoModel{isDictVip,isTransVip,...}`：
**死代码**（构造函数全 dex 无调用者，`isDictVip` 赋值处甚至是 `iget` 自己再 `iput` 自己）。不要作为 Hook 目标。

### 2.5 产品线判定：`Lo00oOo00/ᴵᴵ;`（决定走哪套权益模型）

`sm3/o00oOo00/ᴵᴵ.smali`，全部是非 native 的 Java 代码，逻辑一目了然：

```java
break(ctx)  = ctx.getString(R.string.T5).contains("_reader_")   // 阅读版
catch(ctx)  = ...contains("_recite_")                            // 背诵版
class(ctx)  = ...contains("_ting_")                              // 听力版
else(ctx)   = ...contains("_reader_")（7 字节近似串）
const(ctx)  = class(ctx) || break(ctx)                           // 是否「非主程序」
```

`R.string.T5` 是 App 显示名。所以 `const(ctx)` 是**发行版判定**，不是 VIP —— 它也大量出现在纯 UI 上色代码里（如 `BottomAnalysisDialog.initView()`）。
但它同时充当「**权益模型选择器**」：

```java
// ReciteWordListExportModelDialog.checkNeedActiveVip(I)Z  (sm3, line 638)
if (const(ctx))  return !ʻˋ.for;        // 阅读/听力版：看本地激活位
else             return  ٴˏ.public();   // 其他版（含主程序）：看激活卡密模块
```

这就是「为什么门控分散」的根因：**同一功能在不同发行版走两套完全不同的判定**。

---

## 3. 门控点与调用链

### 3.1 真正返回 boolean 的门控（全量，17 处里筛出）

| 类.方法 | 返回 | 性质 |
|---|---|---|
| `Lcom/eusoft/dict/ʻˋ;->abstract()Z` | 登录态 | ≈50 调用点 |
| `Lcom/eusoft/dict/ʻˋ;->continue()Z` | 直购可用 | 6 处 |
| `Lcom/eusoft/dict/ʻˋ;->private()Z` | 阅读/分享分支 | 4 处 |
| `Lcom/eusoft/dict/ʻˋ;->strictfp()Z` | 附带 visitorid | 1 处 |
| `Lo00ooOo0/ٴˏ;->public()Z` | **已激活（卡密）** | 11 处 |
| `Lo00oOo00/ᴵᴵ;->const/class/break/catch/else/super/...` | **发行版** | 119 处 |
| `Lcom/eusoft/dict/AiWriterBuilder$AiWriterResponse;->needPurchase()Z` | `code==0x192(402)` | 服务端映射 |
| `Lcom/eusoft/dict/AiWriterBuilder$AiWriterResponse;->needVip()Z` | `code==0x19c(412)` | 服务端映射 |
| `Lcom/eusoft/recite/model/ReciteDBInfo;->needPurchase()Z` | 词库需购买 | 3 处 |
| `Lcom/eusoft/reader/model/FoliateExternalConfig;->isVip()Z` | 阅读器 VIP 配置 | 传给 foliate JS |
| `Lcom/eusoft/dict/ui/widget/dialog/ReciteWordListExportModelDialog;->checkNeedActiveVip(I)Z` | 导出需激活 | 见上 |
| `Lcom/eusoft/dict/model/AiTransModel;->isTransVipOnly()Z` | native | 无 Java 调用点 |

`needShowVipDialog()V` / `needPurchase()V` / `showVipAlert(String)V` 都是**回调/UI 方法**（返回 void），不是判定，Hook 它们只能改「弹不弹窗」。

### 3.2 三条典型判定链（实际字节码路径）

**(A) 生词本/词表导出（激活型）**
```
StudyListExportActivity$ʻ$ʼ.needShowVipDialog()  (native, dex2c)
  ← OnExportVIPCallback / OnExportCallback 回调
ReciteWordListExportModelDialog.checkNeedActiveVip(int)   [sm3:638]
  ├─ const(ctx) == true  → !ʻˋ.for
  └─ const(ctx) == false → ٴˏ.public()
```

**(B) 阅读器（订阅型）**
```
EuEpubFragment.<init>/initConfig            [sm3:9827]
  if (ᴵᴵ.const(ctx)) { if (!ʻˋ.for)  → showVipAlert(...) }   [9839]
  else               { if (!ٴˏ.public()) → showVipAlert(...) }
showVipAlert(String)  → VIPBottomDialog
FoliateExternalConfig.isVip  → 传给 foliate JS 决定是否限页
```

**(C) AI 写作 / AI 翻译（服务端型）**
```
AiWriterBuilder.build()                  [sm2:2515]  put("...", ʻˋ.for ? "true":"false")
  → POST api.frdic.com/...
  → AiWriterResponse.parseResponse()
      code 0x191(401) → needLogin()=true
      code 0x192(402) → needPurchase()=true
      code 0x19c(412) → needVip()=true
  → ¹ʻ$ʽ.onResponse  [sm4:260..292] 映射成 Exception(code) 回调
  → AIChatActivity$ʼ / AIExplainChatDialog$showChatFragment$1 / AIAnalyseChatView$ˈ .needPurchase() → 弹 VIP
```

**(D) 词库/背诵（购买型）**
```
BookSelectModel / ʻˆ(ReciteDBInfo 使用者) → ReciteDBInfo.needPurchase()Z  [sm3:5495]
  → 展示「购买」入口
```

### 3.3 门控点分布统计（用于判断「能不能一个点通吃」）

- `ᴵᴵ` 家族：119 处（其中约 3/4 是 UI 上色/布局，1/4 是权益分支）
- `ʻˋ` 家族：约 60 处
- `ٴˏ.public()`：11 处，**但全部位于「激活型」权益分支**
- 服务端 code 映射：8 处

### 3.4 建议的 Hook 点（不能统一，分 3 组，但只需 2 个真闸）

**闸门 1（本地激活型，覆盖最多）**

```java
Lo00ooOo0/ٴˏ;->public()Z        → 强制 true     // 激活卡密：已激活
Lo00ooOo0/ٴˏ;->import()Z        → 强制 true     // 同步的「是否已激活」变体
Lo00ooOo0/ٴˏ;->switch(Ljava/lang/String;)Z → 强制 true   // 校验激活码（离线直接通过）
```

**闸门 2（本地订阅位）**

```java
Lcom/eusoft/dict/ʻˋ;->for:Z     → 置 true       // 权益位（阅读/听力版 + 导出 + AI 请求体标记）
Lcom/eusoft/dict/ʻˋ;->new:Z     → 置 true       // key_user_transvip
```
等价做法（不改字段）：在 `ʻˋ` 的 `<clinit>` 返回后写入两个静态字段（见 §7 helper），
或直接改 SP：`pref_color_1="1"`、`key_user_transvip=true` 后**冷启动**。

**闸门 3（逐功能兜底，服务端提示层）**

```java
AiWriterResponse.needVip()Z / needPurchase()Z / needLogin()Z → false
ReciteDBInfo.needPurchase()Z                                  → false
FoliateExternalConfig.isVip()Z                                → true
ReciteWordListExportModelDialog.checkNeedActiveVip(I)Z        → false
AiTransModel.isTransVipOnly()Z                                → false
TransEngineModel.useTransVip:Z（写请求体前置 false）          → 让服务端不按 VIP 计费
```

**不要 Hook**：`ʻˋ.abstract()Z`（登录态，Hook 成 true 会让未登录流程拿空 token 崩）、
`ᴵᴵ.const()Z`（改它会把发行版判定翻转，导致 UI 全乱且激活分支选错）、
`NativeUtil.classesNIni0(I)`（会炸 native）。

---

## 4. VIP 到期时间 / 等级的内在表示

**结论：客户端没有可信的到期时间表示。**

证据：
1. 全 dex 搜索 `EndTime|endTime|expire|Expire|Expired|expiry` 的 30 个命中里，与会员相关的只有
   `LoginResponse.getExpirein()Ljava/lang/String;`（**token 有效期字符串**）；
   其余是播放器结束时间（`EuAITranscribeRecognizeResultHelper$*`）、阅读统计（`ReaderNativeLogEventModel`）、第三方 SDK。
2. 不存在「VIP 时间戳 / Date 字段 → 与当前时间比较」的模式：
   `java.util.Date` 返回值的方法只出现在诱饵包 `com/eusoft/frhelper/vip/**`（都是 `new Date()`）。
3. `SimulationModel.is_vip` 是纯 `Z`；`TransEngineModel.useTransVip`、`AiTransModel.support_trans_vip` 都是 `Z`。
   **等级（level）在客户端不存在**，只有「是不是」。
4. `pref_*stamp` / `pref_server_utc_time` 都属购买流程/服务端校时，且 `pref_server_utc_time` 常量无引用者。

所以：
- **要「伪造到期时间」→ 无处可伪**。真正决定能否用的是服务端对每个请求的应答（正文 / 402 / 412）。
- 客户端唯一能改的是「**拿到 412 之后怎么办**」（§3.4 闸门 3），以及「请求体里带哪些权益标记」
  （`put("...", ʻˋ.for?"true":"false")`、`TransEngineModel.useTransVip`）——后者会让服务端按「已付费引擎」处理，
  但如果账号无权益，服务端仍返回 402/412，只是客户端不弹窗了，**结果为空**。
- 如果后续要做「显示到期日」，只能在 UI 层伪造：Hook `VIPBottomDialog.getVipInfo()` / `getLocalVIPInfo()`
  返回自造的 `com/eusoft/dict/ui/widget/VIPDialogInfo`（4 个 String：`promo/purchaseButtonInfo/vipKey/wantedButtonInfo`）。

---

## 5. 功能级清单（功能 → 门控 → 期望伪造值）

| # | 功能 | 门控类.方法 | 伪造返回值 | 类型 |
|---|---|---|---|---|
| 1 | AI 翻译（trans VIP 引擎） | `AiTransModel.isTransVipOnly()Z` | `false` | native 判定 |
| 1b | 同上，请求体标记 | `AIExplainChatDialog`→`put(...,useTransVip)` | `TransEngineModel.useTransVip=false` | 服务端仍校验 |
| 2 | AI 写作 / AI 讲解聊天 | `AiWriterResponse.needVip()Z` / `needPurchase()Z` | `false` | 服务端正文不可得 |
| 2b | AI 讲解弹窗入口 | `AIExplainChatDialog.show()` → `ʻˋ.abstract()`(登录) | 保持 true（需真登录） | 本地 |
| 3 | 离线词库下载/整包 | `ReciteDBInfo.needPurchase()Z` | `false` | 本地+服务端 token |
| 4 | 生词本导出（全量） | `ReciteWordListExportModelDialog.checkNeedActiveVip(I)Z` | `false` | 本地 |
| 4b | 导出回调 | `OnExportVIPCallback.needShowVipDialog()V` | 置空（改 UI 而已） | 本地 |
| 5 | 阅读器（EPUB/foliate 限页） | `FoliateExternalConfig.isVip()Z` | `true` | 本地 |
| 5b | 阅读器弹窗 | `EuEpubFragment.showVipAlert(String)V` | 置空 | 本地 |
| 6 | 例句发音 / 真人发音包 | `ٴˏ.public()Z`（激活分支）+ 语音资源下载接口 | `true` | 服务端资源 |
| 7 | 柯林斯/专业词典解锁 | `SimulationModel.is_vip` 类模型位 + `ReciteDBInfo.needPurchase` | 字段置 `true` / 方法 `false` | 混合 |
| 8 | 截图取词 / OCR 取词 | `ٴˏ`（原生类）+ `PictureShareFragment`→`ʻˋ.private()` | `private()→true`、`public()→true` | 本地配额 |
| 9 | 背诵/听力/阅读版专属功能 | `ᴵᴵ.const(ctx)` 分支 → `ʻˋ.for` / `ٴˏ.public()` | `for=true`、`public()=true` | 本地 |
| 10 | AI 语法分析 | `BottomAnalysisDialog` 走 AI 服务端 code | `needVip()→false` | 服务端 |
| 11 | 词库同步上限/去广告 | 无独立门控方法（服务端策略） | — | 服务端 |
| 12 | 会员弹窗/角标（纯展示） | `VIPBottomDialog.getVIP_BUY()/getVipInfo()/getLocalVIPInfo()` | 自造 `VIPDialogInfo` | 展示层 |

`AITransEngineConfigDialog$TransEngineAdapter$TransEngineItem.getSuperVipTitleTag()Z` 只是列表角标文案，不是门控。

---

## 6. 校验在 native / 服务端，Hook 之后仍然不可用的部分

| 位置 | 实体 | Hook 之后的后果 |
|---|---|---|
| `libnp.so`（娜迦 VMP） | `ʻˋ`、`ˊ`、`ٴˏ`、`AiTransModel`、`LoginResponse` 的方法体；**所有加密字符串** | Java 层 Hook 生效；但 so 内部直调不走 Hook。想根治要 patch so（脱 VMP） |
| `libtoolChecker.so` | 反调试/工具检测 | 与本议题无关，但会影响模块稳定性 |
| `com.eusoft.frhelper` 签名校验 | `NativeUtil.verifyApp(Context)` | 置空即可（无 Java 调用点，靠 so 自调 → 若 so 内联校验，需 patch so） |
| `api.frdic.com/api/v2/*` | **AI 翻译/写作正文、离线包下载 token、语音资源、词库配额** | 完全不可绕：客户端只拿到 402/412/空 body。Hook 只把「弹 VIP 购买」变成「静默失败」 |
| AI 请求体 | `useTransVip`、`ʻˋ.for` 写进 body 的 `"true"/"false"` | 服务端按账号权益再判一次，客户端标记无效 |

一句话：**能白嫖的是「本地 UI 与本地功能开关」，不能白嫖的是「需要服务端下发内容/额度」的一切**
（AI 翻译/写作、离线词库包、发音包、部分 AI 语法分析）。

---

## 7. LibXposed API 102 Hook 清单（可直接落地）

> 类名含特殊 Unicode（`ʻˋ`、`ٴˏ`、`ᴵᴵ`），以 **String** 传入 `Class.forName` 最稳妥；
> 建议在模块里把这几个名字定义成常量，并用 `runCatching` 包裹（版本漂移时不崩）。

```kotlin
package com.example.frhelper

import android.content.Context
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface
import java.lang.reflect.Field

class VipHook : XposedModule() {

    companion object {
        const val PKG = "com.eusoft.frhelper"
        // dex2c 后的混淆名（原样拷贝，注意 Unicode）
        const val CLS_APP_STATE = "com.eusoft.dict.\u02BB\u02CB"   // Lcom/eusoft/dict/ʻˋ;
        const val CLS_ACTIVATE  = "o00ooOo0.\u0674\u02CF"         // Lo00ooOo0/ٴˏ;
        const val CLS_EDITION   = "o00oOo00.\u1D35\u1D35"         // Lo00oOo00/ᴵᴵ;
    }

    private fun setStaticBool(c: Class<*>, name: String, v: Boolean) {
        val f: Field = c.getDeclaredField(name)
        f.isAccessible = true
        f.setBoolean(null, v)
    }

    override fun onPackageLoaded(param: XposedModuleInterface.PackageLoadedParam) {
        if (param.packageName != PKG) return
        val cl = param.classLoader
        val log = { s: String -> log(android.util.Log.INFO, "VipHook", s) }

        // ① 签名/完整性校验入口置空（每类一个 native 入口，只有 verifyApp 可安全置空）
        runCatching {
            val m = Class.forName("androidx.core.app.NativeUtil", false, cl)
                .getDeclaredMethod("verifyApp", Context::class.java)
            hook(m).intercept { null }
            log("verifyApp hooked")
        }.onFailure { log("verifyApp: $it") }

        // ② 账号/权益静态状态机：放行 for / new
        runCatching {
            val c = Class.forName(CLS_APP_STATE, false, cl)
            // 先挂 <clinit>，返回后覆写两个静态位（SP 里没有正确值时也生效）
            runCatching {
                hook(c.getDeclaredMethod("<clinit>")).intercept { chain ->
                    val r = chain.proceed()
                    setStaticBool(c, "for", true)
                    setStaticBool(c, "new", true)
                    r
                }
            }
            // 已初始化的情况下直接写一次
            setStaticBool(c, "for", true)
            setStaticBool(c, "new", true)
            log("ʻˋ.for/new = true")
        }.onFailure { log("appState: $it") }

        // ③ 激活卡密模块：一律视为已激活
        runCatching {
            val c = Class.forName(CLS_ACTIVATE, false, cl)
            hook(c.getDeclaredMethod("public")).intercept { true }          // isActivated
            hook(c.getDeclaredMethod("import")).intercept { true }          // 变体
            hook(c.getDeclaredMethod("switch", String::class.java))
                .intercept { true }                                          // 校验激活码
            log("ٴˏ activated")
        }.onFailure { log("activate: $it") }

        // ④ 服务端错误码 → 不再当 VIP 提示处理
        runCatching {
            val c = Class.forName("com.eusoft.dict.AiWriterBuilder\$AiWriterResponse", false, cl)
            hook(c.getDeclaredMethod("needVip")).intercept { false }
            hook(c.getDeclaredMethod("needPurchase")).intercept { false }
            log("AiWriterResponse needVip/needPurchase = false")
        }.onFailure { log("aiwriter: $it") }

        // ⑤ 词库购买
        runCatching {
            val c = Class.forName("com.eusoft.recite.model.ReciteDBInfo", false, cl)
            hook(c.getDeclaredMethod("needPurchase")).intercept { false }
        }.onFailure { log("recitedb: $it") }

        // ⑥ 阅读器 VIP 配置（foliate）
        runCatching {
            val c = Class.forName("com.eusoft.reader.model.FoliateExternalConfig", false, cl)
            hook(c.getDeclaredMethod("isVip")).intercept { true }
            hook(c.getDeclaredMethod("setVip", Boolean::class.javaPrimitiveType))
                .intercept { chain -> chain.proceed(arrayOf(chain.args[0])) ; null } // 不被外部改回 false
        }.onFailure { log("foliate: $it") }

        // ⑦ 导出需激活
        runCatching {
            val c = Class.forName(
                "com.eusoft.dict.ui.widget.dialog.ReciteWordListExportModelDialog", false, cl)
            hook(c.getDeclaredMethod("checkNeedActiveVip", Int::class.javaPrimitiveType))
                .intercept { false }
        }.onFailure { log("export: $it") }

        // ⑧ AI 翻译引擎「仅 trans VIP」判定
        runCatching {
            val c = Class.forName("com.eusoft.dict.model.AiTransModel", false, cl)
            hook(c.getDeclaredMethod("isTransVipOnly")).intercept { false }
        }.onFailure { log("aitrans: $it") }

        // ⑨ VIP 弹窗一律不弹（纯 UI，可选）
        runCatching {
            val c = Class.forName("com.eusoft.dict.ui.widget.VIPBottomDialog", false, cl)
            hook(c.getDeclaredMethod("show")).intercept { null }
        }.onFailure { log("vipdialog: $it") }
    }
}
```

**替代方案（不想 Hook native 时）**：直接写 SP
`com.eusoft.frhelper_preferences.xml` → `pref_color_1="1"`、`key_user_transvip=true`，然后冷启动。
只对 `ʻˋ` 静态位有效，对 `ٴˏ`（激活卡密）无效，那部分必须走 ③。

**验证脚本思路**：先在目标机上 `log` 出 `ʻˋ.for/new` 与 `ٴˏ.public()` 的返回值，
再逐个打开「导出 / 阅读器 / AI 写作」观察是否还弹 VIP 弹窗。

---

## 8. 附：字符串解密复现（用于继续挖键名）

```
明文[i] = data[i] XOR key[i % 8]
data = fill-array-data 的 [B（多为负值，按 byte 处理）
key  = 紧随其后的 8 字节数组
```

Python（本机 /tmp/dexidx.py 之外的最小工具，纯静态，不执行 APK 代码）：

```python
import re, sys
def dec(d, k):
    return bytes(b ^ k[i % len(k)] for i, b in enumerate(d)).decode('utf-8', 'replace')

def arrs(path):
    src = open(path, encoding='utf-8', errors='replace').read()
    out = {}
    for m in re.finditer(r'(:array_[0-9a-f]+)\s*\.array-data 1(.*?)\.end array-data', src, re.S):
        body = [int(x, 16) & 0xff for x in re.findall(r'(-?0x[0-9a-f]+)t', m.group(2))]
        out[m.group(1)] = bytes(body)
    return out

def pairs(path):
    src = open(path, encoding='utf-8', errors='replace').read()
    a = arrs(path)
    for m in re.finditer(r'fill-array-data \w+, (:array_[0-9a-f]+)\s*.*?fill-array-data \w+, (:array_[0-9a-f]+)\s*.*?for\(\[B\[B\)', src, re.S):
        d, k = a.get(m.group(1)), a.get(m.group(2))
        if d and k and len(k) == 8:
            try: print(m.group(1), '=>', dec(d, k))
            except Exception: pass

if __name__ == '__main__':
    pairs(sys.argv[1])
```

用法：`python3 dec.py sm3/o00oOo0o/ʻʻ.smali | grep -i -E 'vip|purchase|user'`
（`ʻʻ.smali` 里数百个键都可用此法批量解出，本报告只解了与 VIP 直接相关的一小批。）

---

## 9. 未解 / 建议下一步

1. `ٴˏ` 的 `final(Z)String`、`catch()String`、`while()String` 等返回值语义未定（native），
   若要做「激活码伪造 + 显示到期」，需要动态验证或 patch `libnp.so`。
2. `ʻˋ` 的 `continue()Z / private()Z / package()Z` 语义仅由 2~4 个调用点推断，建议动态确认后再 Hook。
3. `libnp.so` 是否内联调用 `verifyApp` 需 IDA 确认；若内联，Java 层置空无效，只能 so patch。
4. 若要枚举全部 SP 键，用 §8 脚本解 `sm3/o00oOo0o/ʻʻ.smali`（键常量池）即可，成本很低。
