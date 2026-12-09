## v1.2 · 拦截「开通会员」整页推广

### 修的是什么

1.1 只挂了 `Dialog#show` 一条总闸，管得住推广弹窗，管不住 26.11.0 里新出现的**整页推广**——
「开通会员」页面（快速开通会员 / 会员权益网格）根本不是 Dialog，而是独立 Activity
`com.eusoft.dict.activity.pref.RegActivity`（生命周期方法全部 dex2c 成 native）。

### 新增

- `ActivityGuard`：hook `Instrumentation#execStartActivity` 的全部 3 个重载，
  Activity / Fragment / Context 三条起跳路径全覆盖，命中推广页直接吞掉启动（窗口不创建，无闪烁）。
- `View#performClick` 打时间戳：**自己点「开通会员」仍然打得开**（日志 `ALLOW(user)`），
  只有程序自动弹的（日志 `BLOCK(start) <类名> | caller=...`）才拦。
- `Instrumentation#callActivityOnResume` 兜底：从 PendingIntent / 外部拉起的推广页 resume 后立刻 `finish()`。
- 拦截日志带上发起跳转的应用内方法名，应用升级后类名漂移时可以一次定位。

### 拦截名单

```
com.eusoft.dict.activity.pref.RegActivity          # 开通会员 / 注册激活页
com.eusoft.dict.activity.pref.PurchaseWebActivity  # VIP 购买 webview
```

### 验证

```
startActivity guard hooked x3
activity resume backstop installed
BLOCK(resume) com.eusoft.dict.activity.pref.RegActivity
```

`adb shell am start -n com.eusoft.frhelper/com.eusoft.dict.activity.pref.RegActivity`
后 3 秒内页面被收掉，前台仍是 `MainTabActivity`。

### 适配

法语助手 26.11.0（versionCode 34759），Android 16/17 实测。
覆盖安装即可，签名与 1.0 / 1.1 相同（`CN=NagFree, O=Freesol916`）。
