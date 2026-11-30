# ITGSA 能力评估与接入建议

> 状态：公平内存、安全粘贴已接入；4D 震感、大屏适配等待排期  
> 范围：cadroid / CA 对金标联盟（ITGSA）开放能力的取舍  
> 日期：2026-11-29

## 1. 结论

按照“对命令助手有没有实际价值”排序，不追求把 ITGSA 能力全部接一遍。

优先顺序：

```text
已完成：公平内存、安全粘贴（23 回退 / 36 安全控件）
待排期：4D 震感 → 大屏 / 折叠屏适配 → 碰一碰分享
暂缓：一镜到底 / 无缝动画
```

不建议为了“支持联盟能力”而接入没有业务场景的 VoIP、K 歌耳返、ROI 编码等能力。

## 2. 能力评估

| 能力 | 业务价值 | 接入成本 | 依赖 | 建议 |
|---|---|---|---|---|
| **4D 震感** | 中 | 低 | Android `VibratorManager` / `VibrationEffect` | **待做**。下一轮优先；复制、粘贴、切换主界面、长按菜单都可以给触觉反馈 |
| **安全粘贴控件** | 高 | 中高 | 厂商系统控件 | **已接入**。命令输入栏为空时显示，36+ 走系统安全控件，23～35 普通回退 |
| **大屏 / 折叠屏适配** | 中 | 中 | 标准 Android 多窗口/尺寸适配 | **待做**。页面模式、系统小窗、分屏都能受益 |
| **碰一碰分享** | 中 | 中 | 厂商分享通道 | **可选**。适合分享命令库/拓展包，单独为它做不值 |
| **一镜到底 / 无缝动画** | 低 | 中高 | 系统级转场 | **暂缓**。现有悬浮层 + Activity 混合结构收益不大，容易和返回逻辑冲突 |
| **VoIP Service Kit** | 无 | - | 通话场景 | 不接 |
| **K 歌耳返** | 无 | - | 音频场景 | 不接 |
| **ROI 编码** | 无 | - | 相机/视频编码 | 不接 |
| **手写笔能力** | 低 | 中 | 手写笔设备 | 不接 |

## 3. 逐项说明

### 3.1 4D 震感

建议优先落地，原因：

- 不依赖联盟审核或厂商白名单
- Android 原生 API 即可实现
- 对命令助手的操作反馈是直接增益
- 可以按系统“触感反馈”开关降级

建议触发点：

```text
复制命令
粘贴命令
主界面开 / 收
长按菜单
拓展包导入成功 / 失败
```

实现时注意：

- Android 8+ 用 `VibrationEffect`，低版本回退
- 尊重系统设置中的触感反馈开关
- 不要为每次点击都震动，避免廉价感
- 不同厂商马达强度不同，优先用预定义效果而不是硬编码时长

### 3.2 安全粘贴控件

这是和命令助手最相关的能力，现已做可选接入。

2026-11-29 复核结论：

- 控件不是 AndroidX / Maven 公共依赖，而是厂商安全 SDK
- Demo 仓库：<https://gitee.com/anquanyinsi/secruityclipboarddemo>
- 四份厂商接入手册（接口和适用范围基本一致）：
  - [vivo](https://dev.vivo.com.cn/documentCenter/doc/964)
  - [小米](https://dev.mi.com/xiaomihyperos/documentation/detail?pId=2226)
  - [OPPO](https://open.oppomobile.com/documentation/page/info?id=13713)
  - [荣耀](https://developer.honor.com/cn/doc/guides/101687)（当前页面可能已迁移）
- AAR 中的类名是 `com.os.widget.SecurityPasteView`，不是厂商文档里的
  `com.os.security.sdk.PasteButton`；代码以 AAR 实际类名为准
- AAR 已放入 `app/libs/SecurityPasteView.aar`
- 支持范围：ColorOS 16、HyperOS 3、OriginOS 6、MagicOS 10
  （均为 Android 16 / API 36 及以上）

当前实现：

```text
SecurePaste.create()
→ Android 23+ 才创建
→ 23～35：绿色圆角“粘贴”文字按钮，由 CA 读系统剪贴板
→ 36+ 且 securityWidgetAvailable()：SecurityPasteView 安全控件
→ 21/22：返回 null，不显示按钮
```

CA 侧把按钮放在**主界面命令输入栏**，高度与输入栏对齐，且只在输入框为空时显示：
用于把剪贴板里手写的错误命令导入空输入框；点击后把文本填进 `api.cmd`，
不自动往游戏里粘贴。输入框有内容时隐藏，避免在 `/give` 后继续拼
另一条命令。

注意：

- AAR 的 minSdk 是 23，App 仍保持 minSdk 21，manifest 用
  `tools:overrideLibrary="com.os.widget"` 放行；运行时只在 API 23+ 构造控件
- 23～35 是普通按钮，点击时 CA 处于前台/输入框焦点，读取系统剪贴板
- 36+ 才可能真正免权限读取；还需要厂商系统支持
- 安全控件回调运行在 `SecurityViewThread`，已切回主线程再进 CA
- 还缺一台 Android 16 的 ColorOS / HyperOS / OriginOS / MagicOS 真机做点亮测试

### 3.3 大屏 / 折叠屏适配

已做基础适配，但还需要大屏真机回归：

```text
权限页
页面模式主界面
系统小窗
分屏
```

已处理：

- 不强制横竖屏
- Landing 因旋转/折叠/分屏重建时，先收起旧主界面
- 切换 Activity 后更新 `G.screenWidth` / `G.screenHeight`
- 旧窗口 token 不再带到新 Activity

还需回归：

- 平板宽屏下页面模式主界面不拉伸变形
- 键盘弹出时输入栏不被遮挡
- 折叠展开后不出现两套状态
- 分屏/小窗下系统栏 inset 正常

### 3.4 一镜到底 / 无缝动画

2026-11-29 复核结论：**当前架构不适用**。

SharedView Kit 的实际形态：

- Maven：`gsai.sdk:sharedview-kit`（ITGSA Nexus，当前 HTTP 内测仓库）
- 本地 AAR 也在 Demo 仓库 `app/libs/` 里
- minSdk ≥ 26，能力检测用 `ViewAnimationManager.isViewAnimationSupported()`
- 典型场景是 **Activity 列表页 → Activity 详情页**
- 需要源 `View`、目标 `Activity`、`ActivityOptions`
- 返回时用 `overrideViewAnimationTransition()` 刷新落点

命令助手的问题：

- 主界面是 `PopupPage` 悬浮层，不是 Activity
- 没有“列表 → 详情”的 Activity 转场
- 页面模式只有 `LandingActivity` 承载权限页，主界面仍挂在 `PWM` 上
- 强行接只能做 Splash → 权限页，收益低，且会重新引入生命周期问题

结论：不接。等以后主界面改成 Activity 架构，或者真的做 Splash → 权限页的视觉改版，再重新评估。

### 3.5 碰一碰分享

适合未来的“分享命令库/拓展包”场景，但当前没有明确需求。

如果要做，优先设计成：

```text
分享一个命令库
分享一个拓展包
分享一个配置
```

而不是“为了碰一碰而碰一碰”。

## 4. 不建议接入

| 能力 | 原因 |
|---|---|
| VoIP Service Kit | 命令助手没有通话业务 |
| K 歌耳返 | 没有音频/耳返场景 |
| ROI 编码 | 没有相机、直播、视频通话场景 |
| 手写笔 | 不是核心输入方式 |
| 系统级一镜到底 | 当前页面结构不适合，收益低 |

## 5. 已有基础

公平运行内存机制已经接入：

```text
TRIM → CA.Library.clearCache() + GC
KILL → CA.trySave()
```

详见 [fair-memory.md](fair-memory.md)。

## 6. 建议排期

```text
第一轮：4D 震感
第二轮：大屏 / 折叠屏适配
第三轮：Android 16 厂商真机验证安全粘贴与公平内存
第四轮：按需求决定碰一碰分享
```

## 7. 参考

- [ITGSA 开放能力](https://www.itgsa.com/home/union/openness)
- [ITGSA 标准文档](https://www.itgsa.com/documents/5242001394058240)
- [ITGSA 简介](https://www.itgsa.com/home/about)
