# ITGSA 金标能力与开放能力接入

> 只记录能力接入本身，不代替认证标准自查。
> 标准条款见 [compliance-matrix.md](compliance-matrix.md)。
>
> 注意：**公平运行内存既是金标标准的「内存管理技术要求」，也是金标系统能力**。
> 它不能只当普通开放能力处理；实现与证据见 [../fair-memory.md](../fair-memory.md)，
> 标准条款见 [compliance-matrix.md](compliance-matrix.md) 第 11 节。

## 1. 公平运行内存（标准能力）

状态：✅ 已接入

实现：

```text
FairMemoryAdapter
TRIM → CA.Library.clearCache() + GC
KILL → CA.trySave()
```

证据：

- [../fair-memory.md](../fair-memory.md)
- XApplication 中注册 `FairMemoryAdapter.Listener`

剩余：

- 需要按内存管理标准补后台亮屏/灭屏占用数据
- 需要厂商真机复测 TRIM/KILL 回调时机

## 2. 安全粘贴控件

状态：🟡 已接入，待厂商真机点亮

实现：

```text
API 21/22：不创建
API 23–35：普通“粘贴”回退按钮
API 36+：securityWidgetAvailable() 为 true 时使用 SecurityPasteView
设置 → 性能与兼容性 → 启用安全粘贴控件：可关闭
```

已处理：

- AAR 为本地 `app/libs/SecurityPasteView.aar`
- 36+ 非厂商系统不显示回退按钮，避免伪装安全控件
- 安全控件外加固定宽度容器，避免挤掉 CA / 复制 / ×
- 输入框为空时才显示

剩余：

- ColorOS 16 / HyperOS 3 / OriginOS 6 / MagicOS 10 真机点亮
- 记录 `securityWidgetAvailable()` 结果和 `onRestrict` 场景
- 确认关闭开关后不再创建控件

## 3. 预测性返回手势

状态：✅ 已接入

实现：

```text
API 33+ 注册 OnBackInvokedCallback
Splash 返回受广告完成状态约束
```

证据：

- `app/src/main/AndroidManifest.xml` 的 `enableOnBackInvokedCallback`
- SplashActivity 的 `OnBackInvokedCallback`

## 4. 4D 震感

状态：⚪ 未接入（当前决定不做）

说明：

- 之前评估过复制/粘贴/开合主界面的触感反馈
- 产品侧明确“振动没必要”，暂不排期
- 如果认证强制要求，再按预定义 `VibrationEffect` 做低频、克制的反馈

## 5. 大屏 / 折叠屏

状态：🟡 基础适配，待真机

已做：

- 不强制横竖屏
- 页面模式重建时先收起旧主界面
- 切换 Activity 后更新 `G.screenWidth` / `G.screenHeight`
- 旧窗口 token 不带到新 Activity

待测：

- 平板宽屏页面模式不拉伸
- 键盘弹出不遮挡输入栏
- 折叠展开不出现两套状态
- 分屏/小窗 inset 正常

## 6. 碰一碰分享

状态：⚪ 可选，未排期

适合场景：

```text
分享命令库
分享拓展包
分享配置
```

没有明确需求前不单独接入。

## 7. 一镜到底 / 无缝动画

状态：➖ 不适用

原因：

- 主界面是 PopupPage 悬浮层，不是 Activity
- 没有“列表 → 详情”的 Activity 转场
- 强行接只能做 Splash → 权限页，收益低

## 8. 明确不接

```text
VoIP Service Kit
K 歌耳返
ROI 编码
手写笔增强 SDK
```

没有对应业务场景。
