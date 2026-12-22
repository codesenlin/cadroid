# 兼容性与安全审计

> 状态：静态自查，不是联盟认证结论
> 适用版本：1.2.20 (20769)
> 基线：compileSdk 37 / targetSdk 37 / minSdk 21
> 日期：2026-12-01

## 1. 兼容性

| 项 | 现状 | 证据 | 结论 |
|---|---|---|---|
| targetSdk | 37 | `app/build.gradle.kts` | ✅ |
| 64 位 | APK 含 arm64-v8a / x86_64 | `unzip -l` | ✅ |
| 16KB ELF/zip | 全 ABI 与 GDT 插件库均 0x4000 | `evidence/compatibility-16kb-PERM10-20261201.txt` | ✅ 静态 |
| 16KB 真机 | 未测 | 无 16KB 设备 | ⚪ |
| minSdk | 21 | Gradle | ✅ |
| 安装/覆盖安装 | 常规 adb install -r 通过；未做旧版本→新版本专项 | 日常 | 🟡 |
| 升级安装 | 未做旧版本→新版本专项 | 无 | ⚪ |
| 非 SDK 接口 | 启发式扫描发现 GDT 反射 ActivityThread / VMRuntime；无 veridex，非完整官方扫描 | `evidence/non-sdk-scan-20261202.txt` | 🔴 |
| 大屏/折叠 | 基础适配，未真机 | `ux-evaluation.md` | 🟡 |
| 旋转/分屏 | 本机旋转测试未生效 | 无 | ⚪ |
| Photo Picker | 代码已接，未真机点选 | 无 | 🟡 |
| Edge-to-edge | targetSdk 36+ 已接，API 34 基本正常 | UX 截图 | 🟡 |
| 动态代码加载 | Rhino `FileAndroidClassLoader` 使用 PathClassLoader/DexClassLoader 从缓存目录加载 dex | `evidence/non-sdk-scan-20261202.txt` | 🟡 |
| API 33 返回回调 | `OnBackInvokedCallback` 已隔离到 `BackInvokedCompat`，Activity 字段改为 `Any` | `BackInvokedCompat.kt` | ✅ 静态 |

## 2. 安全

| 项 | 现状 | 风险 | 建议 |
|---|---|---|---|
| 网络明文 | `network_security_config` 全局 `cleartextTrafficPermitted=true`（为 GDT） | 高 | 改为默认 false，只对 GDT 必需域名放行；确认 SDK 是否必须 HTTP |
| GameBridgeService | 已加调用方白名单：同 UID 或已知 Minecraft 系包名；非白名单 bind 返回 null | 中 | 仍无法防同名恶意包；后续可加消息类型/一次性 token |
| UriActionActivity | `exported=true`；`/command/edit`、`/feedback/authorize`、`/user/*` 已加外部调用确认框 | 中 | 敏感路径必须用户点“继续”；仍需后续 token/state 校验 |
| AddLibraryActivity | `exported=true`，可接收 content/file 外部文件 | 中 | 导入前校验来源、MIME、JSON schema；限制大小 |
| AccessibilitySvc | `exported=true` 但受 `BIND_ACCESSIBILITY_SERVICE` 保护 | 低 | 保持 |
| UnsafeFileProvider | `exported=false`，grantUriPermissions | 低 | 保持；检查 path 限制 |
| allowBackup | false | 低 | 保持 |
| 热更新 | 脚本签名 + 版本校验 | 低 | 保持；补充签名失败测试 |
| 导出组件 | MainActivity/AddLibrary/EditCommand/UriAction/GameBridge/Accessibility | 中高 | 逐项写信任边界 |
| 第三方 SDK | GDT / TalkingData / SecurityPasteView；Lint 报 TalkingData `TrustAllX509TrustManager` | 中 | 清单、隐私披露、网络行为审计；核对 SDK 版本 |
| 日志敏感信息 | 错误日志写外部存储 `/com.xero.ca.error.log` | 中 | 检查是否包含命令内容/账号/token；限制权限或改应用私有目录 |
| QUERY_ALL_PACKAGES | 由 SDK 合并 | 中 | 核对必要性；无广告构建时确认移除 |
| MANAGE_EXTERNAL_STORAGE | 全文件访问 | 高 | 核对是否可用 SAF 替代；商店政策风险 |

## 3. 优先处理

```text
P0  GameBridgeService 鉴权（已加包名白名单，待真机适配器回归）
P0  全局明文 HTTP
P1  UriActionActivity 任意来源动作（已加确认框）
P1  错误日志落外部存储（已改私有目录）
P2  AddLibraryActivity 导入校验
P2  动态 dex 加载与 Android 14 DCL
P3  导出组件/第三方 SDK 逐项证据
P1  GDT 非 SDK 接口（移除广告或升级 SDK）
```

## 4. 兼容性待补

```text
1. 旧版本覆盖升级
2. 非 SDK 接口扫描（lint / veridex）
3. 平板/折叠/分屏真机
4. 旋转与键盘遮挡
5. 16KB 真机运行
```

## 5. 自动化检查

```text
./gradlew :app:lintDebug
→ BUILD SUCCESSFUL
→ 0 error，若干 warning

非 SDK 接口扫描：未执行（SDK 无 veridex）
```

## 6. 证据

- [compatibility-16kb-PERM10-20261201.txt](evidence/compatibility-16kb-PERM10-20261201.txt)
- [permissions-audit.md](permissions-audit.md)
- [ux-evaluation.md](ux-evaluation.md)
