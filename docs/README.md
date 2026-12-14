# cadroid 开发文档

根目录 [README.md](../README.md) 负责安装、构建和依赖说明；本目录记录 cadroid 的 Android 壳、JS 引擎、原生能力和合规自查。

## 构建与发布

| 文档 | 内容 |
| --- | --- |
| [apk-build.md](apk-build.md) | APK / AAB / .apks 构建、签名、16KB 与原生库约束 |
| [../gradle/libs.versions.toml](../gradle/libs.versions.toml) | AGP、Kotlin、AndroidX、Rhino、QuickJS 等版本唯一来源 |

## 运行时

| 文档 | 内容 |
| --- | --- |
| [js-engine.md](js-engine.md) | Rhino / QuickJS / SidecarEngine 抽象与迁移记录 |
| [ui-entry-lifecycle.md](ui-entry-lifecycle.md) | 启动入口、权限页、初始化页、悬浮/页面模式行为规范 |
| [fair-memory.md](fair-memory.md) | ITGSA 公平运行内存机制客户端适配 |

## Android 能力

| 文档 | 内容 |
| --- | --- |
| [android-native-features.md](android-native-features.md) | 原生能力清单：预测性返回、照片选择器、16KB、targetSdk |
| [native-api.md](native-api.md) | `NativeCapabilities` API 与低版本回退 |

## 合规自查

| 文档 | 内容 |
| --- | --- |
| [itgsa/README.md](itgsa/README.md) | ITGSA 金标自查入口 |
| [itgsa/compliance-matrix.md](itgsa/compliance-matrix.md) | 认证矩阵 |
| [itgsa/permissions-audit.md](itgsa/permissions-audit.md) | 权限自查 |
| [itgsa/open-capabilities.md](itgsa/open-capabilities.md) | 开放能力接入 |
| [itgsa/compatibility-security-audit.md](itgsa/compatibility-security-audit.md) | 兼容性与安全审计 |
| [itgsa/ux-evaluation.md](itgsa/ux-evaluation.md) | UX 体验评估检查表 |

## 相关仓库

CA（脚本核心）位于同级 `../CA`，其文档入口在 [CA/docs/README.md](../../CA/docs/README.md)。
