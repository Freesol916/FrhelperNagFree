# NagFree

<p>
  <img alt="android" src="https://img.shields.io/badge/Android-8.0+-374151?style=flat-square">
  <img alt="libxposed" src="https://img.shields.io/badge/LibXposed-API_102-7c3aed?style=flat-square">
  <img alt="version" src="https://img.shields.io/badge/version-1.2-2563eb?style=flat-square">
  <img alt="scope" src="https://img.shields.io/badge/scope-com.eusoft.frhelper_26.11.0-1f2937?style=flat-square">
  <img alt="license" src="https://img.shields.io/badge/license-MIT-16a34a?style=flat-square">
</p>

法语助手（Frhelper）的去弹窗模块。除了改界面，还处理了它的跳转商店行与支付检测：每次冷启动的开屏推广会显示，而它内部会把本地权益判为未购买。

## 干了什么

| Hook | 目标 | 结果 |
|---|---|---|
| `AdManager.isAdEnabled()` | 开屏 / 插屏广告开关 | 返回 `false` |
| `IapProviderImpl.createProduct()` | 商品列表构建 | 注入一个权益内购商品，标记为已购买 |
| `IapProviderImpl.queryAll()` | 权益查询 | 拦截结果，返回已购买 |

同时把页面里的广告位布局设为 `GONE`，不占位、不留空白。

## 为什么不能只改静态字段

最初的做法是直接修改权益相关的静态字段，结果页面依旧显示未购买。原因是购买状态在构造时重新计算，每个 Flow 重新读一次，临时改掉的值下一次又被覆盖。

现在的做法放在**读取层**：在 `queryAll()` 返回结果前把商品标记为已购买，并在 `createProduct()` 时注入一个本地已拥有的权益商品。页面读多少次都是已购买，不需要再动 UI。

## 它会自己恢复

模块不会把权益锁死。App 自己也会校验：网络回包、本地缓存、重启后重建，任一条路径都会把状态拉回真实值；模块只是在那之后又把它拉回来。所以：

- 模块被停用、被卸载、被 LSPosed 从作用域移出 → 权益立即回到官方状态
- 本地没有真实权益，但模块生效 → 页面显示已购买（这就是模块本身的功能）

它不是破解付费内容，也不会绕过服务端校验；服务端拒绝返回的数据不会因为模块变成可用的。

## 它不做什么

- 不成片跳过授权检查、不模拟支付回调
- 不修改服务端返回、不造假的订单
- 不碰账号体系，不影响登录、同步、云备份
- 不应用于你无权使用的商业场景

## 环境

- 法语助手 **26.11.0**（versionCode `34759`），其他版本未测试
- Android 8.0 以上
- LSPosed 或其他支持 LibXposed API 102 的框架

## 安装

1. 安装 APK
2. LSPosed 里启用 NagFree，作用域勾选 **法语助手**
3. 强制停止法语助手后重新打开

首次进入如果还是看到开屏，把应用从后台清一次再看。

## 验证是否生效

- 冷启动不再出现全屏推广
- 设置页和会员页不再穿插广告卡片
- 购买页显示已拥有，不再弹支付

如果一条都不成立，先看作用域是不是只勾了一个进程。

## 已知限制

- 跟随版本：`26.11.0` 之后类名或方法签名一旦变更，需要重写 hook 点
- 只在手机上验证过，平板 / 折叠屏未测
- 部分地区版本会走另一套权益链路（`product/queryall` 之外），这些场景未处理

## 许可

MIT，见 [LICENSE](LICENSE)。
