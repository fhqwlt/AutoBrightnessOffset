# 亮度偏移 (Brightness Offset)

**[下载 APK](https://github.com/fhqwlt/AutoBrightnessOffset/releases/latest)** · 无需 root

[English](README.en.md) | 简体中文

在手机**系统原本的亮度曲线上**整体加/减一个偏移量，一次设定后长期自动生效。不需要 root。

## 安装

把 `AutoBrightnessOffset.apk` 拷到手机安装（允许「未知来源」），或：

```
adb install AutoBrightnessOffset.apk
```

要求 Android 8.0（API 26）及以上。

APK 是自签名的（RSA 2048，有效期至 2056 年），没上任何应用商店，第一次装会撞上几道系统级拦截，包本身没问题：

- **"禁止安装未知来源应用"**：允许浏览器或文件管理器安装，同一来源之后不再问。
- **Play Protect 提示"未识别的应用"**：点"仍要安装"。只是 Google 没见过这个包。
- **小米 / 红米「纯净模式」**：设置 → 应用设置 → 纯净模式 → 关闭。
- **华为 / 荣耀**：需先在 设置 → 系统和更新 → 纯净模式 里关掉，否则会被导去应用市场。
- **微信 / QQ 里下不动 APK**：内置浏览器限制，换系统浏览器打开 Release 页面。
- **覆盖安装签名冲突**：装过用别的密钥签的同名包，先卸载再装。

## 首次配置（三步，之后不用再管）

1. 打开 App →「去授权：修改系统设置」→ 在列表里找到「亮度偏移」→ 允许
2. 返回 →「去开启：无障碍服务」→ 找到「亮度偏移 · 自动接管」→ 打开
3. 拖动「偏移量」滑条设定你要的量（负值更暗，正值更亮）。滑条行程是 ±(settingMax ÷ 4)，在你的机器上是 ±511，不是固定的 ±100

配完退出 App 就行。**不需要常驻通知栏**：无障碍服务由系统在开机后自动绑定，这也是选它做载体的原因。

## 界面上的四行状态怎么读

| 显示 | 含义 |
|---|---|
| 曲线：已读到系统 config，N 个光强断点 | 成功解析到你机型的原始自动亮度曲线 |
| 曲线：未读到系统 config，使用内置兜底曲线 | 你的 ROM 混淆了资源名，走的是通用形态 |
| 亮度区间：1 ~ 255 | 你这台机器的 setting 域范围，不是所有机器都是 255 |
| 环境光 X lux → 基础 A / 目标 B / 已写入 C | 实时工作状态，B = A + 偏移 |

## 已知限制（重要）

- **系统设置里的「自动亮度」会显示为关闭**。这是接管式方案的必然结果，无法规避。
- 系统原版自动亮度还叠加了传感器多路融合、doze 冻结、人脸检测、内容亮度补偿、HDR 策略，第三方应用拿不到这些，稳定性会略逊于原厂。
- 部分 ROM（HyperOS / ColorOS / EMUI）需要先手动关掉「自动亮度」和「极暗模式」，写入才会生效。
- 建议把本应用加入电池优化白名单，避免服务被冻结。
- 想交回系统控制：关掉 App 里的「启用自动接管」开关，再去系统设置重新打开自动亮度。

## 重新编译

需要 JDK 17、Android build-tools 34、Android platform 34。

```
pwsh -File fetch-toolchain.ps1   # 首次：下载解压到 .toolchain（约 300MB）
pwsh -File build.ps1             # 输出 AutoBrightnessOffset.apk
pwsh -File build.ps1 -Clean      # 彻底重编
```

签名信息：`keystore.jks`（本地签名库，不入库，自行用 keytool 生成）
**后续升级覆盖安装必须用同一个 keystore**，否则系统会拒绝安装。

## 实机验证记录（MEIZU 20 Pro / Android 16 / Flyme 12.6）

| 项目 | 结果 |
|---|---|
| 曲线读取 | 成功，18 个光强断点 |
| setting 域 | 8 ~ 2047（不是 255，写死 255 只能用到 12% 亮度） |
| 接管生效 | 手动亮度 494 → 按 8.44 lux 算出的 31 |
| 抗外部篡改 | 外部强改 1500，3 秒内被拉回曲线值 |
| 偏移叠加 | 24.1 lux → 基础 53 + 偏移 78 = 写入 144 |
| 偏移上限 | +511 可达，写入 562 |
| 重启自启 | 重启后服务自动拉起，无障碍设置与偏移量全部保留 |
| 崩溃 | logcat 无异常 |

## 目录结构

```
AndroidManifest.xml                  清单（无障碍服务 + WRITE_SETTINGS）
res/                                 资源（图标、布局、无障碍配置）
src/com/zbright/offset/
  MainActivity.java                  设置界面 + 状态诊断
  BrightnessService.java             无障碍服务，仅作常驻载体
  AutoBrightnessEngine.java          传感器 → 曲线 → 偏移 → 渐变写入
  BrightnessCurve.java               读 framework 曲线并插值
  OffsetStore.java                   偏移量与开关存储
build.ps1                            离线构建脚本
fetch-toolchain.ps1                  工具链下载脚本
```

---

## 赞赏

用得上就好。如果愿意请我喝杯咖啡，扫这个码，金额随意：

<p align="center">
  <img src="assets/reward/wechat.png" width="240" alt="微信收款码">
</p>
