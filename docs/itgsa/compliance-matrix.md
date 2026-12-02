# ITGSA 金标认证自查矩阵

> 状态：内部自查，不是联盟认证结论
> 适用版本：1.2.20 (20769)
> 基线：compileSdk 37 / targetSdk 37 / minSdk 21

状态：

```text
✅ 已落实        🟡 部分/待验证        ⚪ 未开始        ➖ 不适用        🔴 风险
```

## 1. 兼容性标准

| 条款 | 适用 | 当前实现 | 证据 | 状态 |
|---|---|---|---|---|
| 应用安装 / 启动 / 卸载 | 是 | 常规 Activity + Service；API 34 可安装启动 | 日常回归 | ✅ |
| 应用版本升级 | 是 | 覆盖安装验证 | 待补 log | 🟡 |
| 应用崩溃 / ANR | 是 | 自定义 UncaughtExceptionHandler，交还系统处理 | `XApplication.kt` | 🟡 |
| TargetSdkVersion | 是 | targetSdk 37 | `app/build.gradle.kts` | ✅ |
| 应用 64 位支持 | 是 | APK 含 arm64-v8a / x86_64 | `unzip -l` | ✅ |
| 非 SDK 接口 | 是 | Rhino / 反射桥接可能触及非 SDK API | 未做扫描 | 🟡 |
| 全面屏 / 异形屏 | 是 | edge-to-edge + inset；API 34 已跑 | 待补截图 | 🟡 |
| 折叠屏 | 是 | 基础尺寸更新；未真机 | 无 | 🟡 |
| 旋转屏幕 | 是 | 不强制方向；Landing 重建处理 | 代码 | 🟡 |
| 图片 / 文件选择器 | 是 | Photo Picker / SAF 代码已接 | 真机点选待补 | 🟡 |
| 分享 | 是 | 系统分享 Intent | 代码 | ✅ |
| 相机 / 音频 / 定位 / 计步 / 指纹 | 否 | 无对应业务 | - | ➖ |
| 第三方账号登录 | 否 | 无登录 | - | ➖ |

## 2. 性能标准

| 条款 | 适用 | 当前实现 | 证据 | 状态 |
|---|---|---|---|---|
| 应用冷启动时间 | 是 | Splash 1.4s；脚本编译 6.0–7.2s | [startup-performance.md](https://github.com/codesenlin/CA/blob/canary/docs/startup-performance.md) | 🔴 |
| 界面平均帧率 | 是 | 未测 | 无 | ⚪ |
| 内存泄漏 | 是 | 未做长时间测试 | 无 | ⚪ |
| 亮屏后台内存占用 | 是 | 前台服务常驻；未量化 | 无 | ⚪ |
| 灭屏后台内存占用 | 是 | 未量化 | 无 | ⚪ |
| 亮屏后台 CPU 占用 | 是 | WebSocket / 广告 SDK 可能唤醒 | 无 | 🟡 |
| 灭屏后台 CPU 占用 | 是 | 未量化 | 无 | ⚪ |

冷启动是当前最大的认证风险，不是 DEX 优化能解决的，原因见 `CA/docs/startup-performance.md`。

## 3. 功耗标准

| 条款 | 适用 | 当前实现 | 证据 | 状态 |
|---|---|---|---|---|
| 处理器占用 | 是 | 脚本编译、WebSocket、广告 SDK | 待测 | 🟡 |
| Alarm | 是 | 开机自启 / 通知相关 | 待审计 | 🟡 |
| 屏幕 | 是 | 悬浮窗常亮策略 | 待测 | 🟡 |
| 无线网络 | 是 | WebSocket、广告、统计 | 待测 | 🟡 |
| 音频设备 | 否 | 无音频业务 | - | ➖ |
| 摄像头 | 否 | 无相机业务 | - | ➖ |
| 定位传感器 | 否 | 无定位 | - | ➖ |
| 动作传感器 | 否 | 无传感器业务 | - | ➖ |
| Wakelock | 是 | 声明 WAKE_LOCK；需确认使用点 | 待审计 | 🟡 |

## 4. 稳定性标准

| 条款 | 适用 | 当前实现 | 证据 | 状态 |
|---|---|---|---|---|
| UI 遍历测试 | 是 | 未执行 Monkey / 遍历 | 无 | ⚪ |
| 压力测试 | 是 | 未执行 | 无 | ⚪ |
| 崩溃兜底 | 是 | ErrorCatcher 上报后交还系统 | `XApplication.kt` | 🟡 |

## 5. 安全标准

| 条款 | 适用 | 当前实现 | 证据 | 状态 |
|---|---|---|---|---|
| 安装 / 升级安全 | 是 | 标准 APK 安装；无静默安装 | Manifest | 🟡 |
| 启动安全 | 是 | 无恶意自启动；开机自启需用户设置 | 代码 | 🟡 |
| 权限使用 | 是 | 见权限矩阵 | Manifest | 🟡 |
| 敏感操作 | 是 | 悬浮窗、无障碍、安装包、全文件管理 | Manifest | 🟡 |
| 热更新完整性 | 是 | 脚本签名 + 版本校验 | `ScriptFileStream.kt` | ✅ |
| 数据机密性 / 完整性 | 是 | 脚本加密 + 签名；本地缓存待审计 | 代码 | 🟡 |
| 编码安全 / 加固 | 是 | R8；未做专业加固 | 构建配置 | 🟡 |
| 第三方 SDK 规范 | 是 | GDT、TalkingData、SecurityPasteView | 依赖清单 | 🟡 |
| 组件导出 | 是 | 多个 `exported=true` 组件需逐项确认 | Manifest | 🟡 |

## 6. 个人信息保护标准

| 条款 | 适用 | 当前实现 | 证据 | 状态 |
|---|---|---|---|---|
| 收集合法性 / 最小必要 | 是 | 广告、统计、错误上报；SDK 初始化已后移到同意后 | `XApplication.kt` | 🟡 |
| 多项业务自主选择 | 是 | 广告/统计开关存在 | 设置页 | 🟡 |
| 授权同意 | 是 | 首次启动必须勾选许可协议 + 隐私政策才能开始；`readAgreement` 记录时间 | `CA/src/ca/CAAgreement.kt` | 🟡 |
| SDK 初始化时机 | 是 | 全新安装未同意时无 sdk_consent；同意后按开关分别初始化；协议更新/恢复默认清标记 | `XApplication.kt` / `ScriptInterface.kt` / `evidence/privacy-fresh-consent-PERM10-20261201.txt` | ✅ |
| 隐私政策 | 是 | 设置 → 关于命令助手 → 隐私政策；首次启动协议内也有入口 | `CA/src/ca/CASettings.kt` / `CAAgreement.kt` | 🟡 |
| 存储时间最小化 | 是 | 日志、缓存策略待审计 | 无 | 🟡 |
| 去标识化 / 匿名化 | 是 | TalkingData 配置待核对 | 无 | 🟡 |
| 广告 / 统计开关 | 是 | 关闭后 AdProvider 跳过广告请求、AnalyticsPlatform 跳过统计上报；下次启动不初始化对应 SDK，运行时重新打开会补初始化 | `CA/src/ca/CASettings.kt` / `AdProvider.kt` / `AnalyticsPlatform.kt` / `XApplication.kt` | 🟡 |
| 删除 / 撤回 | 是 | 设置 → 恢复默认数据会清本地数据与原生同意标记；广告/统计开关可关闭 | `CA/src/ca/CASettings.kt` / `XApplication.kt` | 🟡 |
| 个性化展示 | 是 | 广告 SDK 可能涉及 | 待核对 | 🟡 |

## 7. 权限标准

详细审计见 [permissions-audit.md](permissions-audit.md)。


| 权限 | 用途 | 当前处理 | 状态 |
|---|---|---|---|
| `POST_NOTIFICATIONS` | 前台服务通知 | 启动流程检查 | 🟡 |
| `SYSTEM_ALERT_WINDOW` | 悬浮窗 | 引导用户授权 | 🟡 |
| 无障碍服务 | 粘贴 / 按键监听 | Manifest 声明 + 引导 | 🟡 |
| `MANAGE_EXTERNAL_STORAGE` | 文件/脚本访问 | 需确认最小必要与商店政策 | 🟡 |
| `REQUEST_INSTALL_PACKAGES` | 安装更新 | 需确认使用场景 | 🟡 |
| `READ_PHONE_STATE` | 设备标识/统计 | 需核对是否必要 | 🟡 |
| `READ_CLIPBOARD` | 已移除 | `ClipboardManager` 前台读取不需要 | ✅ |
| `WAKE_LOCK` | 前台服务/脚本 | 需确认使用点 | 🟡 |
| 应用使用情况访问 | 前台应用判断 | 需核对权限引导 | 🟡 |
| 设备管理器 | 未使用 | - | ➖ |

## 8. 大屏标准

| 条款 | 当前实现 | 证据 | 状态 |
|---|---|---|---|
| 基础可用 | 不强制方向；页面模式重建处理 | 代码 | 🟡 |
| 布局适配 | 宽屏/分屏未回归 | 无 | 🟡 |
| 折叠屏 | 展开/折叠未回归 | 无 | 🟡 |
| 键盘/inset | 未回归 | 无 | 🟡 |

## 9. UX 体验标准

| 级别 | 当前状态 | 说明 |
|---|---|---|
| Level 3 基础适配 | ⚪ | 检查表已建：[ux-evaluation.md](ux-evaluation.md)，待执行 |
| Level 2 完美适配 | ⚪ | 检查表已建，待执行 |
| Level 1 独家体验 | ⚪ | 仅安全粘贴待厂商真机；其余 N/A |

## 10. 16KB Page Size

| 检查 | 结果 | 证据 |
|---|---|---|
| APK zip 16KB 对齐 | 通过 | `zipalign -c -P 16 4 app-debug.apk` 返回 0 |
| arm64 ELF LOAD 对齐 | 通过（0x4000） | `llvm-readelf -l lib/arm64-v8a/*.so` |
| 其他 64 位 ABI | 通过（x86_64 / riscv64） | `llvm-readelf -l lib/x86_64/*.so lib/riscv64/*.so` |
| 32 位 ABI | 通过（armeabi-v7a / armeabi / x86，均为 0x4000） | `llvm-readelf -l lib/armeabi-v7a/*.so lib/x86/*.so` |
| GDT 插件内部 .so | 通过（arm64-v8a / armeabi，均为 0x4000） | `assets/gdt_plugin/gdtadv2.jar` 内库 |

已验证的库：

```text
arm64-v8a / x86_64 / armeabi-v7a / armeabi / x86 / riscv64
libCHelperAndroid.so
libquickjs.so
libturingad.so
```

所有 Load 段 Alignment 均为 0x4000。

## 11. 内存管理技术要求

| 条款 | 当前实现 | 证据 | 状态 |
|---|---|---|---|
| 内存占用提示 | FairMemoryAdapter TRIM/KILL | `fair-memory.md` | 🟡 |
| 内存占用度量 | 未量化 | 无 | ⚪ |
| 后台内存管控 | 前台服务常驻 | 无数据 | 🟡 |

详细静态审计见 [compatibility-security-audit.md](compatibility-security-audit.md)。

## 12. 优先补齐顺序

```text
1. 性能：冷启动脚本 6–7s 的认证风险
2. 个人信息：GDT / TalkingData 披露与同意链路
3. 权限：悬浮窗、无障碍、全文件管理、安装包
4. 16KB：仅剩 16KB 真机运行验证
5. 大屏/折叠：真机回归
6. 安全粘贴：Android 16 厂商真机点亮
7. 稳定性：UI 遍历 + 压力测试
8. 功耗：后台 CPU / 网络 / Wakelock 实测
```
