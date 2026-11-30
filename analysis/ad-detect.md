# 法语助手 26.11.0（com.eusoft.frhelper, vc 34759）静态分析：推广弹窗链路 + 框架检测

分析方式：纯静态（sm1..sm7 = baksmali 输出，classes.dex..classes7.dex）。
分析环境限制：本机 proot 容器无法执行 shell（无 bubblewrap/Landlock，且不允许提权），因此 **没有运行 /tmp/dexidx.py**，
全部结论来自 smali 文本静态阅读 + 手工还原字符串解密。

---

## 0. 一个必须先知道的前提：新版把大量方法「native 化」了

新版不是普通 R8 混淆，而是「方法体抽取 + native 实现」的壳：

```
Landroidx/core/app/NativeUtil;   (sm1/androidx/core/app/NativeUtil.smali)
  <clinit>  System.loadLibrary("np")            -> lib/arm64-v8a/libnp.so
  public static native void classesIni0(I)
  public static native void classes2Ini0(I)     // 每个受保护类在 <clinit> 里调一次
  public static native void classes3Ini0(I)
  public static native void classes4Ini0(I)
  public static native void classes5Ini0(I)
  public static native void classes6Ini0(I)
  public static native void verifyApp(Landroid/content/Context;)V
```

- 全包共 **2796 处** 调用 `Landroidx/core/app/NativeUtil;->classesNIni0(I)V`（`grep -c` 结果），基本覆盖 `com.eusoft.*` 的所有业务 UI 类。
- 被「保护」的类，其方法在 dex 里只剩 `private/public native xxx(...)` 声明，**没有方法体**，实现在 libnp.so 里动态注册。
- 直接后果：`SplashActivity`、`PurchaseWebActivity`、`Lo00ooOo0/ٴˏ`（VIP/用户态）、`com/eusoft/dict/ʻי`（native 门面）等关键类，**Java 侧逻辑不可静态还原**。
  所以下面给出的 Hook 点全部落在 **Java 边界方法**（prefs 读写、模型 getter、Dialog.show、静态判定函数），这些点在 LSPosed 下稳定可 hook，
  即使调用方是 native 也照样命中（JNI 调 Java 方法同样走 ArtMethod 入口）。

---

## A. 推广/促销弹窗的现行触发链路

### A.1 数据模型与字符串解密方式（还原节流键必需）

`Lcom/eusoft/dict/model/AdResponseModel;`（sm3）——纯 POJO，Gson/Jackson 反序列化：

```
.class public final Lcom/eusoft/dict/model/AdResponseModel;
  .field public classification:Ljava/lang/String;
  .field public display_count:I          // 展示次数上限
  .field public display_time:I            // 展示时长(秒) —— Java 侧未被消费
  .field public hide_time:Ljava/lang/String; // Java 侧根本没人读
  .field public image_url:Ljava/lang/String;
  .field public item_action:Ljava/lang/String;  // 点击动作(数字字符串)
  .field public item_type:I
  .field public source_url:Ljava/lang/String;   // 落地 H5
  .field public title:Ljava/lang/String;
  .field public type:Ljava/lang/String;         // "startpage" / "activity"
  .field public uuid:Ljava/lang/String;         // 同时被用作「已展示次数」的 prefs 键
```

`Lcom/eusoft/dict/model/PromotionInfo;`（sm3）：`name/info/iconurl/openurl`，**只**被
`Lcom/eusoft/dict/ui/widget/PromotionArrayAdapter;` 使用（VIP 购买页里的促销条目列表），
而 `new PromotionArrayAdapter` 在 Java 层**没有**出现 → 由 native 代码构造。

字符串全部 XOR 加密，解密入口（解密算法已还原，可复用）：

```
Lo00oOo0o/ʻᴵ;->for([B[B)Ljava/lang/String;          // 数据, 密钥
 -> Lo00oOOOo/ˈי;->new([B[B)Ljava/lang/String;      // = new String(xor(data,key), UTF-8)
 -> Lo00oOOOo/ˈי;->try([B[B)[B                     // data[i] ^= key[i % key.length]
```
（即：**data 每个字节与 key 循环异或**，key 长 8 字节，data 通常 6..24 字节，
两个数组都在同一 smali 方法的 `.array-data` 里，标号形如 `:array_ce` / `:array_d8`，前者是数据后者是密钥。）

本次已解出的关键常量（可直接用于 hook 判断 / prefs 定位）：

| 位置 | 明文 |
|---|---|
| `Lo00ooOo0/ᵔٴ;->try`（静态 String） | `start_page_item` |
| `Lo00ooOo0/ᵔٴ;->case`（静态 String） | `ads_activities` |
| `Lo00ooOo0/ᵔٴ;-><init>` prefs 文件名 | `startpage` |
| `Lo00ooOo0/ᵔٴ;-><init>` 缓存目录 | `getCacheDir()/picasso-cache` |
| `Lo00ooOo0/ᵔٴ$ʻ;->run` 中 type 判定 | `startpage` / `activity` |
| `Lo00oOo0o/ʻʻ;->V8`（全局 prefs 键） | `pref_app_direct_purchase` |

### A.2 广告管理器：`Lo00ooOo0/ᵔٴ;`（sm4/o00ooOo0/ᵔٴ.smali）

单例 + SharedPreferences("startpage") + 图片缓存目录：

```java
// 全部为 smali 原名签名
static synchronized Lo00ooOo0/ᵔٴ; class(Landroid/content/Context;)   // getInstance()
java.util.List case()                                   // 读 "ads_activities" -> List<AdResponseModel>
void catch(Lcom/eusoft/dict/model/AdResponseModel[] a)  // 落盘（AsyncTask -> ᵔٴ$ʻ.run）
Lo00ooOo0/ᵔٴ$ʽ else()                                   // 取启动页广告（含节流），命中后计次+1
private void break(AdResponseModel m)                   // putString("start_page_item", json)
private AdResponseModel goto()                          // getString("start_page_item") -> x2.case(Class,String)
private java.io.File this()                             // 图片缓存目录
```

`else()` 的节流逻辑（**唯一的客户端展示节流**，逐字对应 smali 行为）：

```java
AdResponseModel m = goto();                       // pref "start_page_item"
if (m == null) return null;
int shown = prefs.getInt(m.uuid, 0);              // 键 = uuid，不是固定键名
if (shown >= m.display_count) return null;        // 次数到顶 -> 不再弹
prefs.edit().putInt(m.uuid, shown + 1).apply();   // 先计次，再返回
return new ᵔٴ$ʽ(m);
```

`ᵔٴ$ʽ`（启动页广告包装）：
```
int    for()                     -> m.display_time
File   new()                     -> new File(cacheDir/picasso-cache, Lo0O0Ooo0/ﾞﾞ;->getHash(image_url))
AdResponseModel try()            -> m
```

`ᵔٴ$ʻ.run()V`（落盘时按 type 分流，**服务端下发内容如何被采用**就在这里）：

```
boolean vip = Lo00ooOo0/ٴˏ;->public()Z;      // native：是否 VIP
for (AdResponseModel m : ads) {
  if ("startpage".equals(m.type) && !vip) {  // 非会员才落启动页广告
      File f = new File(cacheDir, md5(m.image_url));
      if (!f.exists()) { boolean ok = ˊ;->l1(m.image_url, okioSink); if (ok) break(m); }
      else break(m);
      kept = true;
  } else if ("activity".equals(m.type)) {
      list.add(m);                            // 活动广告条数据
  }
}
if (!kept) prefs.edit().remove("start_page_item").apply();
prefs.edit().putString("ads_activities", x2.goto(list)).apply();
```

**结论（A.2）**：客户端只做「按 uuid 计次」这一种节流；`display_time`（停留时长）与 `hide_time`（隐藏截止时间）
在 Java 层无任何读取点 → 时间维度节流完全在 native（libnp.so）或服务端控制。
`ᵔٴ.catch(...)`、`ᵔٴ.else()`、`ᵔٴ.case()` 的**调用方都不在 Java 层**（grep 无外部 invoke），
即触发链路的上游（何时拉广告、何时取启动页广告）在 native 里。

### A.3 三个 Dialog 的构造者 / show 通道（决定 hook Dialog.show 够不够）

| 类 | 继承/形态 | 谁构造 | show 通道 | show 是否被重写 |
|---|---|---|---|---|
| `Lcom/eusoft/dict/ui/widget/VIPRecallDialog;` | `extends Landroidx/appcompat/app/ʼ;`（即 AppCompat **AlertDialog**；该类被 R8 改了名，其父 `LOooOOOo/ᵢ;`=AppCompatDialog —— 由 `setTitle/setMessage/setButton/show` 与 `setContentView` 的分布推断） | 构造函数 `(Landroid/app/Activity;LVIPRecallDialog$VipRecallCallback;)V`，Java 层**无** `new-instance` → 由 native 构造（回调实现者 `PurchaseWebActivity$ʼ`） | `Landroid/app/Dialog;->show()`（继承） | **没有** 覆写 → hook `Dialog.show()` 命中 |
| `Lcom/eusoft/dict/ui/widget/CommonImageDialog;` | 普通工具类（`extends Object`） | `public static showVocabulary(Activity, int, boolean, OnClickListener, OnClickListener)V` → `showVocabularyDialog(...)` | 内部 `new ImageDialogBuilder().…showDialog(Activity)`；`ImageDialogBuilder.showDialog(Activity,Z)` 里 `Landroidx/appcompat/app/ʼ$ʻ;->for()` 建 AlertDialog 后 `Landroid/app/Dialog;->show()` | 未涉及；落到 `Dialog.show()` |
| `Lcom/eusoft/dict/ui/widget/CommonBottomSheetDialog;` | 包装类，字段 `mDialog:Landroidx/appcompat/app/ʼ;`（bottom-sheet 主题 style `H3/I3`） | `public <init>(Landroid/content/Context;)V`（构造时即 `for()` 生成 mDialog） | `public showDialog()V` → `showDialog(Z)V` → `Landroid/app/Dialog;->show()` | 自己不是 Dialog，但**最终仍调 Dialog.show()** |
| `Lcom/eusoft/dict/ui/widget/VIPBottomDialog;` | `extends Lcom/eusoft/dict/ui/widget/dialog/DictBaseBottomDialog;` → `extends Lcom/google/android/material/bottomsheet/ʻ;`（= BottomSheetDialog） | `public <init>(Landroid/app/Activity;I)V`；唯一 Java 构造点：`Lo0O0O0oO/ᵔ;->abstract(Lcom/eusoft/dict/activity/ʻ;)V` | 该方法里直接 `Landroid/app/Dialog;->show()` | **没有** 覆写 |

补充：全包重写了 `show()V` 的类只有 `ActionSheetDialog`、`SpeakEngineBottomDialog`、`LiJuTagFilterDialog`、
`ChatFullScreenInputDialog`、`OauthDialog` 等，**且它们内部都是 `this.mDialog.show()` / `super.show()` 转发**，
所以 hook `android.app.Dialog.show()` 能覆盖 App 内所有 Dialog 型弹窗（含 bottom sheet）。

**对 hook 的结论**：只 hook `android.app.Dialog;->show()V` 对「Dialog 型」促销弹窗**够用**；
建议再补一个 `androidx.appcompat.app.AppCompatDialog;->show()V`（AppCompatDialog.show() 会先 super.show() 再 setContentView，
在这层拦截可以更早拿到 delegate，也方便判断标题/文案），以及 `com.google.android.material.bottomsheet.BottomSheetDialog` 的 `setContentView`。

### A.4 全部可能弹「促销 / 试用到期 / 续费」的入口

| # | 入口 | 类.方法（精确签名） | 建议 Hook 点 |
|---|---|---|---|
| 1 | 启动页全屏广告 | `Lcom/eusoft/dict/activity/SplashActivity;`（`onCreate/onCreate` 起全部 native：`A1()V C1()V D1(I)V x1()V y1()Z z1()V w1(Lo00ooOo0/ᵔٴ$ʽ;Landroid/view/View;)V B1()V doCancelAction()V doConfirmAction(I)V`）；取数据用 `Lo00ooOo0/ᵔٴ;->else()Lo00ooOo0/ᵔٴ$ʽ;` | **Hook `Lo00ooOo0/ᵔٴ;->else()` 返回 null**（推荐，Java 层唯一入口，native 调用也会命中）；次选 hook `Lo00ooOo0/ᵔٴ;->goto()` 返回 null |
| 2 | 活动广告条（列表/结果页横幅） | `Lcom/eusoft/dict/adapter/ActivityAdsAdapter;`：`<init>(ILjava/util/List;Landroid/app/Activity;)V`、`volatile(BaseViewHolder, AdResponseModel)V`、点击 → `Lo00ooOo0/ⁱـ;->q4(Landroid/app/Activity;Lcom/eusoft/dict/model/AdResponseModel;)V` | Hook `Lo00ooOo0/ᵔٴ;->case()Ljava/util/List;` 返回空 List（数据源），或 hook `ActivityAdsAdapter;->volatile(...)` 直接 return（不渲染）。Adapter 由 native 构造，hook 构造器也可 |
| 3 | VIP 购买/续费 BottomSheet | `Lo0O0O0oO/ᵔ;->abstract(Lcom/eusoft/dict/activity/ʻ;)V`（内部 `new VIPBottomDialog(activity,0)` → `getLocalVIPInfo()` → `Dialog.show()`）；文案来源 `VIPBottomDialog;->getLocalVIPInfo()Lcom/eusoft/dict/ui/widget/VIPDialogInfo;`，读默认 prefs 键 **`pref_app_direct_purchase`** 的 JSON：`vipKey / wantedButtonInfo / purchaseButtonInfo / promo` | Hook `Lo0O0O0oO/ᵔ;->abstract(...)` 直接 return（最干脆）；或 hook `VIPDialogInfo;->getPromo()` 返回 `""` 只去促销文案；或 hook `VIPBottomDialog;->setPromo()V`（私有，需 hook 方法对象） |
| 4 | 「试用到期 / 延长 2 周」召回弹窗（老版 tool_reg_expire 那套） | `Lcom/eusoft/dict/ui/widget/VIPRecallDialog;`：`<init>(Landroid/app/Activity;Lcom/eusoft/dict/ui/widget/VIPRecallDialog$VipRecallCallback;)V`、`onCreate(Bundle)V`、`openDirectPurchase(String)V`、`VipRecallCallback{cancel(); buy();}` | 构造点在 native → **hook 构造函数**（`XC_MethodHook` on `<init>` 后 `param.thisObject` 直接不 show / 或 hook `Dialog.show()` 按 `instanceof VIPRecallDialog` 跳过）。文案已改为从 `pref_app_direct_purchase` JSON + `R$id N7/Po` 取，硬编码「您已试用一个月」在 Java 层已消失 |
| 5 | 图片弹窗（活动图/工具推广图） | `Lcom/eusoft/dict/ui/widget/CommonImageDialog;->showVocabulary(Landroid/app/Activity;IZLandroid/view/View$OnClickListener;Landroid/view/View$OnClickListener;)V` → `showVocabularyDialog(...)` → `ImageDialogBuilder;->showDialog(Landroid/app/Activity;Z)Landroid/app/Dialog;` | Hook `ImageDialogBuilder;->showDialog(Activity,Z)` 返回 null（阻断所有图片弹窗）；需要精准时按 `setTitle` 文案过滤 |
| 6 | 通用底部弹窗（含各类运营引导） | `Lcom/eusoft/dict/ui/widget/CommonBottomSheetDialog;->showDialog()V` / `showDialog(Z)V` | 同上，hook 后 return |
| 7 | 通用双按钮 AlertDialog（老式弹窗工厂，`ⁱـ.q3` 是新版最可能的「试用到期」载体） | `Lo00ooOo0/ⁱـ;->q3(Landroid/app/Activity;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Lo00ooOo0/יᵔ;)V`（title, message, 按钮1, 按钮2, callback） | Hook `ⁱـ;->q3` 或 hook `Dialog.show()` 按 `getWindow().getDecorView()` 里文案匹配「试用/VIP/续费/到期」过滤 |
| 8 | 购买/活动 H5 全屏页 | `Lcom/eusoft/dict/activity/pref/PurchaseWebActivity;`（`onCreate` 等全 native；`public static native G1(Landroid/app/Activity;)V` 被 `ReciteWordListExportModelDialog$showVipAlert$1;->doConfirmAction(I)V` 调用 = 打开购买页） | Hook `PurchaseWebActivity;->onCreate(Bundle)`（native 方法 hook 仍生效）或 hook `G1(Activity)` |
| 9 | 签到/活动弹窗（服务端 payload） | `Lcom/eusoft/dict/model/CheckInResponse$TipActivity$PopupInfo;`（含 `tip/share/next/items`）+ `CheckInResponse$TipActivity;->popup_info` | 消费方在 native；hook `CheckInResponse$TipActivity;-><init>` 或整体 `Dialog.show()` 兜底 |

### A.5 新版是否改成 Compose / WebView / 全屏 Activity？

- **没有 Compose**：`VIPBottomDialog` 仍是 `onCreate` + `R$layout` + `findViewById` + `ViewPager2` 的传统 View 体系；
  `CommonBottomSheetDialog` 是 AlertDialog + bottom-sheet style；`CommonImageDialog` 是 AlertDialog+`setView`。
- **促销文案已服务端化**：老版硬编码的 `tool_reg_expire*`（0x7f110b67..0x7f110b6a，现在只存在于 `R$string` 字段
  `RJ/SJ/TJ/UJ`（`com/eusoft/dict/R$string`）与 `pN/qN/rN/sN`（`com/eusoft/frhelper/R$string`）里，代码中**没有引用点**）
  被替换为：`pref_app_direct_purchase` 里的 JSON（vipKey/wantedButtonInfo/purchaseButtonInfo/promo）与广告接口 `ads[]` 的 `title/classification`。
- **确实存在「非 Dialog」通道**：启动页广告 = 全屏 `SplashActivity`；活动落地/购买 = 全屏 WebView `PurchaseWebActivity`。
  这两条 **`Dialog.show()` hook 覆盖不到**，必须补：
  - `Lcom/eusoft/dict/activity/SplashActivity;->onCreate(Landroid/os/Bundle;)V`（native，hook 后 `return` 或改跳转）
  - `Lcom/eusoft/dict/activity/pref/PurchaseWebActivity;->onCreate(Landroid/os/Bundle;)V` / `;->G1(Landroid/app/Activity;)V`
  - 若弹窗内容跑在 H5 里，还需 `WebView.loadUrl` / `WebViewClient.shouldOverrideUrlLoading` 层过滤（本包未发现专用 promo WebView 类，`ⁱـ;->E4/x4/b4` 是通用 WebView 工具方法）。

---

## B. 框架检测

### B.1 xposed / magisk / substrate 字符串的宿主类

宿主：`Lo0oOooo0/ˆי;`（sm6/o0oOooo0/ˆי.smali）与 `Lo0oOooo0/ˆٴ;`（同目录，2193 行）——
**就是 RootBeer 库被 R8 改名后的形态**（`com.scottyab.rootbeer.RootBeer` 本身已不存在，
只剩 `com/scottyab/rootbeer/RootBeerNative.smali` 与 `Lo0oOooo0/ˆי` 常量表）。

`Lo0oOooo0/ˆי` 常量表（`<clinit>`，全是明文 const-string）：

```
try[]  = 需检查的「root 管理类」包名：
   com.noshufou.android.su, ...su.elite, eu.chainfire.supersu, com.koushikdutta.superuser,
   com.thirdparty.superuser, com.yellowes.su, com.topjohnwu.magisk, com.kingroot.kinguser,
   com.kingo.root, com.smedialink.oneclickroot, com.zhiqupk.root.global, com.alephzain.framaroot
else[] = 「危险工具」包名：com.koushikdutta.rommanager(.license), com.dimonvideo.luckypatcher,
   com.chelpus.lackypatch, com.ramdroid.appquarantine(pro),
   com.android.vending.billing.InAppBillingService.COIN / ...LUCK, com.chelpus.luckypatcher,
   com.blackmartalpha, org.blackmart.market, com.allinone.free, com.charles.lpoqasert,
   catch_.me_.if_.you_.can_,
   >>> org.meowcat.edxposed.manager, de.robv.android.xposed.installer, com.saurik.substrate <<<
goto[] = su 搜索路径：/system/bin, /system/xbin, /sbin, /vendor/bin, /data/local, /data/local/bin,
   /data/local/xbin, /system/sd/xbin, /system/bin/failsafe, /data/local/tmp, /system/xbin/, /cache/ ...
this[] = /system,/system/bin,/system/sbin,/system/xbin,/vendor/bin,/sbin,/etc
```
`Lo0oOooo0/ˆי;->for()[Ljava/lang/String;` = `goto[]` + `System.getenv("PATH")` 分割拼接（去重）。

检测实现（`Lo0oOooo0/ˆٴ;`，方法名全被 R8 改成保留字，映射如下）：

| 方法 | 语义（对应 RootBeer API） | 技术手段 |
|---|---|---|
| `while()Z` | `detectRootManagementApps()` | `PackageManager.getPackageInfo` 遍历 `ˆי.try[]` |
| `const()Z` | `detectPotentiallyDangerousApps()` | `final(null)` → 遍历 `ˆי.else[]`（含 xposed/substrate/撸号工具） |
| `import([Ljava/lang/String;)Z` | 上述两个的实际实现 | `getPackageInfo` + `NameNotFoundException` 判存在 |
| `final([Ljava/lang/String;)Z` | 同上（危险工具） | 同上 |
| `catch()Z` | `checkForSuBinary()` | `new("su")` → 遍历 PATH 目录 `File.exists()` |
| `class()Z` | `checkSuExists()` | `Runtime.exec(new String[]{"which","su"})` + `readLine()!=null` |
| `else()Z` | 自定义 `checkForMagisk` | 同上，查 `"magisk"` |
| `try()Z` | `checkForBusyBoxBinary()` | 查 `"busybox"` |
| `this()Z` | `checkForRWPaths()` | 读 `/proc/mounts`（`throws()`）找可写系统分区 |
| `case()Z` | `checkForDangerousProps()` | `getprop` 后比对 `ro.debuggable=1`、`ro.secure=0` |
| `super()Z` / `throw([Ljava/lang/String;)Z` | `checkForRootNative()` | JNI：`getprop`/path 列表交给 `libtoolChecker.so` |
| `break()Z` | `checkForRoot()` | 构造 `path+"su"` 数组 → `RootBeerNative.checkForRoot([Ljava/lang/Object;)I > 0` |
| `for()Z` / `goto()Z` | `isRootBeerNativeAvailable` / `setLogDebugMessages` | 加载 `System.loadLibrary("toolChecker")` 是否成功 |
| `extends(Z)V` | `setLogDebugMessages(boolean)` | — |

`RootBeerNative`（`sm5/com/scottyab/rootbeer/RootBeerNative.smali`）：`const-string "toolChecker"` → `loadLibrary`，
`checkForRoot([Ljava/lang/Object;)I`、`for()Z`、`setLogDebugMessages(Z)I` 均为 native（实现在 `libtoolChecker.so`）。

**判定汇总点（唯一 Java 侧消费者）**：`Lo0O0Ooo0/ʽʼ;->v()Z`（sm4/o0O0Ooo0/ʽʼ.smali:13937）

```java
public static boolean v() {
    if (throws > 0) return throws == 1;        // static int throws: 0=未判定 1=rooted -1=clean（缓存）
    try {
        RootBeer rb = new Lo0oOooo0/ˆٴ(JniApi.getAppContext());
        if (rb.while() || rb.const() || rb.super() || rb.native() || rb.catch() || rb.class() || rb.else())
            throws = 1; else throws = -1;
    } catch (Exception e) { throws = -1; }
    return throws == 1;
}
```
（`rb.native()` = `Lo0oOooo0/ˆٴ;->native()Z`，即 `checkForRWPaths`；`rb.super()` = native 校验。）

**检测到之后做什么**：Java 层**什么都不做**——`v()` 只写了静态缓存 `throws`，
全包 `grep -rn "ʽʼ;->v()Z"` **零调用者**，说明消费方在 native（`libnp.so` / `com/eusoft/dict/ʻי` 的 native 方法群：`i..z`）。
没有发现「检测到 root 就上报/退出」的 Java 代码；上报接口（`Lcom/eusoft/dict/ˊ;` 的 HTTP 封装）也没有 root 相关字段被注入。
合理推断：native 侧用 `v()` 结果做**功能降级/灰度（例如关闭某些校验、限制某些离线功能）**，但这一点无法从 dex 证实。

### B.2 `androidx/core/app/NativeUtil` 到底做了什么

`sm1/androidx/core/app/NativeUtil.smali`（全文 43 行，无任何方法体）：

```
<clinit>: System.loadLibrary("np")            // lib/arm64-v8a/libnp.so
native void classesIni0(I)     native void classes2Ini0(I)   native void classes3Ini0(I)
native void classes4Ini0(I)    native void classes5Ini0(I)   native void classes6Ini0(I)
native void verifyApp(Landroid/content/Context;)V
```

- `classesNIni0(int key)`：**不是**签名校验，而是「壳的按类解密/注册」。每个受保护类的 `<clinit>` 第一件事就是
  `const v0, <key>` + `invoke-static {v0}, Landroidx/core/app/NativeUtil;->classes2Ini0(I)V`（key 是该类的 16 位句柄）。
  调用后 libnp.so 用 key 定位并在 ART 里 `RegisterNatives` 注册该类那批 `native` 方法的实现（方法体并不在 dex 里）。
  证据：`SplashActivity.<clinit>` 是 `classes2Ini0(0x3cd)`，其 `onCreate/A1/w1/...` 全是 `native` 空体。
- `verifyApp(Context)`：**int 完整性校验**（签名/文件摘要/DEX 校验，具体算法在 libnp.so，静态不可见）。
  全包 `grep "NativeUtil;->verifyApp"` **零调用** → 只能由 native 层自己调（Application/attachBaseContext 的 native 实现里）。

### B.3 LSPosed「不改文件」会不会被抓？

分三层回答：

1. **文件/签名完整性（verifyApp）**：只做 hook 不改 APK → 文件字节与签名都不变，这一层**不会**因 hook 失败。
   （若用 magisk 模块替换 dex/so 或重打包则会被抓——这就是它做 verifyApp 的目的。）
2. **Root 检测**：**会**被抓。真机上 `su` 二进制、`which su`、`magisk` 二进制、`/proc/mounts` 可写系统分区、
   已安装的 `com.topjohnwu.magisk` / Xposed 管理器包名，都会被 `Lo0oOooo0/ˆٴ` 里那 7 个方法命中 →
   `ʽʼ.v()` 返回 true。**这是本包对 hook 框架最实际的威胁，且它在 Java 层完全可见、可无痛绕过。**
3. **Xposed/LSPosed 特征**：本包**没有**检测 `XposedBridge` 类、`/proc/self/maps` 里的 `libxposed`、
   线程名 `Xposed`、`StackTraceElement` 里 `de.robv` 之类；只做了「Xposed 管理器包名」这一条（属于 RootBeer 的 rootApp 列表）。
   → 若设备上装了 Magisk + LSPosed 且管理器包名可见，包名检测会命中；若隐藏包名但不隐藏 su，仍会命中 su 检测。

**绕过建议（LSPosed，按性价比排序）**

```java
// 1) 最省事：直接掐掉判定结果（同时覆盖 Java 与 native 调用方）
XposedHelpers.findAndHookMethod("Lo0O0Ooo0/ʽʼ;", lpparam.classLoader, "v", new XC_MethodReplacement() {
    protected Object replaceHookedMethod(MethodHookParam p) { return false; }
});

// 2) 兜底：把缓存字段也压成「干净」，防止别处直接读 static
XposedHelpers.setStaticIntField(XposedHelpers.findClass("Lo0O0Ooo0/ʽʼ;", cl), "throws", -1);

// 3) 逐个检测方法置否（不想动汇总函数时）
String rb = "Lo0oOooo0/ˆٴ;";
for (String m : new String[]{"while","const","super","native","catch","class","else","try","this","case","break"})
    XposedHelpers.findAndHookMethod(rb, cl, m, new XC_MethodReplacement() {
        protected Object replaceHookedMethod(MethodHookParam p) { return false; }
    });

// 4) 最底层：JNI 结果（若 native 侧绕过 Java 直接 JNI 调 RootBeerNative）
XposedHelpers.findAndHookMethod("Lcom/scottyab/rootbeer/RootBeerNative;", cl, "checkForRoot",
        Object[].class, new XC_MethodReplacement() {
    protected Object replaceHookedMethod(MethodHookParam p) { return 0; } });
XposedHelpers.findAndHookMethod("Lcom/scottyab/rootbeer/RootBeerNative;", cl, "for",
        new XC_MethodReplacement() { protected Object replaceHookedMethod(MethodHookParam p) { return true; } });
```

注意事项：
- `ʽʼ.v()` 有静态缓存（`throws`），**必须在第一次调用前**完成 hook；建议在 `handleLoadPackage` 早期即 hook（`lpparam.classLoader` 加载该类时）。
- `Lo0oOooo0/ˆٴ` 的 `native()`（`checkForRWPaths`）与 `super()`/`break()` 会走 `libtoolChecker.so`；hook Java 方法能拦住，
  但如果 libnp.so **自己**解析 `/proc`、`/proc/self/maps`、扫描 `libxposed*.so`（本包没在 dex 里看到，native 侧无法排除），
  Java hook 无能为力 —— 那种情况下需要 Zygisk 侧 `so` inline hook（如 hook `fopen/open/stat` 或 `verifyApp` 的 native 实现）。
- 不建议改 `verifyApp`：它没有 Java 调用点，hook 不到；只能靠「不改文件」自然通过。

---

## C. 附：本次分析中值得记录的负面结论（避免重复劳动）

1. `com/eusoft/frhelper/vip/<随机名>/`（约 **2074** 个类，如 `Adoaza0`、`Fpcvfc2Activity`）是**垃圾填充类**：
   方法体只有 `System.out.println("Hello")` / `throw new RuntimeException("Failed")` / `System.currentTimeMillis()` 比较，
   与本 App 业务无关，纯为膨胀 dex / 干扰分析。**不要在里面找促销逻辑。**
2. 促销相关代码在 `sm2/sm3/sm4`，不在 sm5..sm7（sm5 是支付宝/友盟/rootbeer，sm6 是 RootBeer+xiaomi push，sm7 是三方 SDK）。
3. 广告点击分发：`Lo00ooOo0/ⁱـ;->q4(Activity, AdResponseModel)V` → `r4(Activity, DictBaseModel, Uri)V`，
   按 `DictBaseModel.item_action` 分发（4/5/0x59/0x5c/0x5e 等分支，0x5e 走 `ˊ;->B0(String, callback)` 服务端换取落地 URL）。
4. 广告图片缓存目录名解出来是 `picasso-cache`（Picasso），文件名 = `Lo0O0Ooo0/ﾞﾞ;->getHash(image_url)`（哈希串，未进一步展开其算法）。
