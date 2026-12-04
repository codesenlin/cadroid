# ITGSA 金标自查

> 状态：自查基线，不是联盟认证结论
> 适用版本：1.2.20 (20769)
> 基线：compileSdk 37 / targetSdk 37 / minSdk 21
> 更新时间：2026-12-02

## 1. 这份文档是什么

`itgsa-docs` 里包含两类材料，不能混为一谈：

```text
金标认证标准 2.0
  兼容性 / 性能 / 功耗 / 稳定性 / 安全 / 个人信息保护 / 权限 / 大屏 / UX
  公平内存（内存管理技术要求）

金标能力 / 开放能力接入
  公平内存（标准能力，同时受内存管理条款约束）
  安全粘贴 / 预测性返回 / 4D 震感 / 碰一碰 / 一镜到底
```

本目录把两者分开：

```text
docs/itgsa/
  README.md              范围、基线、结论总览
  compliance-matrix.md   认证标准逐条自查
  open-capabilities.md   开放能力接入状态
  evidence/              测试记录、截图、日志索引
```

## 2. 总览

| 模块 | 状态 | 说明 |
|---|---|---|
| 兼容性 | 🔴 风险 | GDT 使用 ActivityThread/VMRuntime 非 SDK 接口；大屏待回归，见 [compatibility-security-audit.md](compatibility-security-audit.md) |
| 性能 | 🔴 风险 | 脚本冷启动 6–7s，明显高于常规应用 |
| 功耗 | 🟡 待测 | 前台服务、WebSocket、广告 SDK 需实测后台功耗 |
| 稳定性 | 🟡 待测 | 缺少 UI 遍历与压力测试记录 |
| 安全 | 🟡 部分 | GameBridge 白名单、敏感 URI 确认、错误日志私有化已完成；明文 HTTP 等仍在，见 [compatibility-security-audit.md](compatibility-security-audit.md) |
| 个人信息保护 | 🟡 部分 | 隐私政策、首次同意、开关、恢复默认已有；全新安装未同意路径已验证，SDK 网络请求未抓包 |
| 权限 | 🟡 部分 | 已清理 READ_CLIPBOARD；READ_PHONE_STATE / REQUEST_INSTALL_PACKAGES 由 AAR 合并、CA 只建议；逐项授权证据待补，见 [permissions-audit.md](permissions-audit.md) |
| 大屏 | 🟡 部分 | 基础适配完成，缺平板/折叠/分屏真机回归 |
| UX | 🟡 部分 | 直板机 L3 部分通过；L2/折叠/外设未测，见 [ux-evaluation.md](ux-evaluation.md) |
| 16KB Page Size | ✅ 静态通过 | zipalign 与所有打包/GDT 插件库 LOAD 对齐 0x4000；待 16KB 真机运行 |
| 内存管理 | 🟡 部分 | 公平内存回调已接入，缺标准要求的量化数据 |

状态图例：

```text
✅ 已落实，有代码或测试证据
🟡 部分落实 / 待真机或量化验证
⚪ 未开始
➖ 不适用
🔴 明确风险
```

## 3. 当前基线

```text
应用:        命令助手 cadroid
版本:        1.2.20 (20769)
compileSdk:  37
targetSdk:   37
minSdk:      21
ABI:         arm64-v8a / armeabi-v7a / armeabi / x86 / x86_64 / riscv64
```

已用的关键能力：

```text
AndroidX SplashScreen
Predictive Back（API 33+）
FairMemoryAdapter
SecurityPasteView（API 36+ 可选）
Rhino + Kotlin/JS 核心
GDT 广告 / TalkingData 统计
```

## 4. 设备矩阵

| 设备 | 系统 | 用途 | 状态 |
|---|---|---|---|
| OPPO PERM10 | Android 14 / API 34 | 日常回归、冷启动、16KB 检查 | 已测 |
| Android 16 厂商机 | ColorOS 16 / HyperOS 3 / OriginOS 6 / MagicOS 10 | 安全粘贴点亮 | 待借测 |
| 平板 / 折叠屏 | Android 15+ | 大屏、分屏、折叠展开 | 待测 |

## 5. 结论口径

- “已接入”只代表代码存在，不等于认证通过。
- 每条结论必须能指向 `evidence/` 里的日志、截图或命令输出。
- 性能、功耗、稳定性必须给数值和测试方法，不能只写“正常”。
- 认证前需要由联盟指定测试环境复测，本目录只是内部自查。

## 6. 相关文档

- [compliance-matrix.md](compliance-matrix.md)：认证标准逐条对照
- [open-capabilities.md](open-capabilities.md)：开放能力接入状态
- [ux-evaluation.md](ux-evaluation.md)：Level 3/2/1 UX 检查表
- [permissions-audit.md](permissions-audit.md)：权限清单、风险与测试用例
- [compatibility-security-audit.md](compatibility-security-audit.md)：兼容性与安全静态审计
- [evidence/README.md](evidence/README.md)：证据命名与记录规则
- [startup-performance.md](https://github.com/codesenlin/CA/blob/canary/docs/startup-performance.md)：冷启动实测
- [../fair-memory.md](../fair-memory.md)：公平内存实现
- [../android-native-features.md](../android-native-features.md)：原生能力与 targetSdk 说明
