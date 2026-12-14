## v1.3 · 拦截「账号在其他设备登录」的系统 Toast

### 修的是什么

还有一类提示既不是 Dialog 也不是 Activity，而是**系统 Toast**（窗口类型 `u0 Toast`）：

> 您的学习账号已经在其他设备上登录，当前设备将被取消激活。

文案由服务端下发（APK 全部 smali + 资源里 0 命中），`Dialog#show` 与
`execStartActivity` 两层钩子都碰不到它。

### 新增

- `ToastGuard`：hook `android.widget.Toast#show()`，从私有字段 `mText` 取文案
  （自定义 view 的 Toast 退化为遍历 view 树），命中片段即不调用原方法——
  Toast 窗口不会创建，而不是「弹出来再关掉」。
- 命中词：`其他设备上登录 / 已在其他设备 / 取消激活 / 将被取消 / 账号已在别处 / 账号异常`
- 日志：`toast guard installed`、`BLOCK(toast) <文案>`

### 注意

这一层只影响**显示**。账号仍在登录态（`tool_auth_AccessToken` 未被清除），
本地权益判定照旧由本模块维持。要真正让这条提示消失，得从账号侧解决：
把另一台设备上的同一个学习账号退出登录，或者本机退出登录
（退出后云同步、生词本等依赖账号的功能会不可用）。

### 实测

```
toast guard installed
BLOCK(toast) 您的学习账号已经在其他设备上登录，当前设备将被取消激活。
```

v1.3 装好后重启法语助手，该提示不再出现，应用无崩溃，`AccessToken` 保持不变。

### 适配

法语助手 26.11.0（versionCode 34759），Android 17 实测。
覆盖安装即可，签名与 1.0–1.2 相同（`CN=NagFree, O=Freesol916`）。
