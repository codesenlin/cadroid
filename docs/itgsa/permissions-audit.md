# ITGSA 权限自查

> 状态：自查基线，不是联盟认证结论
> 适用版本：1.2.20 (20769)
> 设备：OPPO PERM10 / Android 14 (API 34)
> 更新时间：2026-12-01

## 1. 权限清单

| 权限 | 用途 | 运行时申请 | 当前状态 | 风险 | 处理建议 |
|---|---|---|---|---|---|
| `SYSTEM_ALERT_WINDOW` | 悬浮球/悬浮主界面 | 特殊权限，跳设置 | appops allow | 高 | 保留；必须有引导与拒绝路径 |
| 无障碍服务 | 粘贴、监听非打印按键 | 特殊权限，跳设置 | 未启用 | 高 | 保留；说明用途，不默认强开 |
| `POST_NOTIFICATIONS` | 前台服务通知 | API 33+ 运行时 | 未授予 | 中 | 前台服务启动前申请；拒绝时功能降级 |
| `MANAGE_EXTERNAL_STORAGE` | 文件/脚本/拓展包访问 | 特殊权限，跳设置 | 未授予 | 高 | 保留但需最小化；优先 SAF 的场景不申请 |
| `REQUEST_INSTALL_PACKAGES` | 安装包/广告落地页 | 不显式声明，由 AAR 合并 | AAR 合并 | 高 | CA 不主动申请；用户可在系统设置开启 |
| `READ_PHONE_STATE` | 错误反馈唯一标识 / SDK | 不显式声明，由 AAR 合并 | AAR 合并，默认未授予 | 高 | CA 首次启动只给建议，不弹权限框 |
| `WAKE_LOCK` | 前台服务/脚本运行 | 普通权限 | 已授予 | 中 | 确认使用点，避免常驻持锁 |
| `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_SPECIAL_USE` | 脚本前台服务 | 普通权限 | 已授予 | 中 | 保留；通知类型与用途说明 |
| `RECEIVE_BOOT_COMPLETED` | 开机自启 | 普通权限 | 已声明 | 中 | 仅用户开启自启时注册 |
| `READ/WRITE_EXTERNAL_STORAGE` | 旧系统文件访问 | maxSdk 32 | 旧系统 | 中 | 新系统走 SAF/MediaStore |
| `INTERNET` / `ACCESS_NETWORK_STATE` / `ACCESS_WIFI_STATE` | 网络/反馈/更新/SDK | 普通权限 | 已授予 | 低 | 保留 |
| `READ_CLIPBOARD` | 旧回退粘贴 | **已移除** | - | - | `ClipboardManager` 前台读取不需要该声明 |

## 2. 当前设备状态

```text
SYSTEM_ALERT_WINDOW       appops allow
POST_NOTIFICATIONS        granted=false
MANAGE_EXTERNAL_STORAGE   granted=false
REQUEST_INSTALL_PACKAGES  granted=false
READ_PHONE_STATE          granted=true
无障碍服务                 未启用
```

注意：

- `dumpsys package` 里 `SYSTEM_ALERT_WINDOW: granted=false` 是权限模型差异，实际以 `appops` 的 `allow` 为准。
- `QUERY_ALL_PACKAGES` 在 dumpsys 中可见，但不是我们 manifest 直接声明的，可能由 SDK 合并，需要单独审计。

## 3. 运行时申请流程

代码链路：

```text
CA 权限组
→ AndroidBridge.requestPermissionsByGroup
→ PermissionRequestActivity
→ 系统权限弹窗
→ onRequestPermissionsResult
→ 失败/拒绝回调
```

当前 app manifest 不显式声明 `READ_PHONE_STATE` / `REQUEST_INSTALL_PACKAGES`；
由 AAR 清单合并带入。CA 不主动申请，首次启动只提示一次“可在系统设置开启”。

特殊权限（悬浮窗、无障碍、全文件、安装未知应用）走设置页引导，不弹系统运行时框。

## 4. 必测用例

| ID | 场景 | 步骤 | 预期 |
|---|---|---|---|
| PERM-01 | 首次启动权限页 | 清数据后启动 | 权限说明完整，可跳过 |
| PERM-02 | 悬浮窗拒绝 | 拒绝悬浮窗 | 页面模式仍可用，提示如何开启 |
| PERM-03 | 悬浮窗允许 | 授权后返回 | 悬浮球/主界面正常 |
| PERM-04 | 无障碍拒绝 | 不开启无障碍 | 手动粘贴仍可用 |
| PERM-05 | 无障碍允许 | 开启服务 | 粘贴/按键功能正常 |
| PERM-06 | 通知拒绝 | API 33+ 拒绝通知 | 前台服务不崩，功能可用 |
| PERM-07 | 全文件拒绝 | 拒绝所有文件访问 | 文件选择/脚本导入有降级提示 |
| PERM-08 | 安装未知应用拒绝 | 拒绝 | 不影响核心命令功能 |
| PERM-09 | 运行时权限拒绝 | 拒绝 READ_PHONE_STATE | 错误反馈降级，不阻断启动 |
| PERM-10 | 权限被系统回收 | 运行中撤销 | 下次使用有提示，不崩溃 |

## 5. 当前结论

```text
已清理：READ_CLIPBOARD
READ_PHONE_STATE / REQUEST_INSTALL_PACKAGES：由 AAR 合并，应用不显式声明
CA：首次启动只给建议，不主动申请
剩余高风险：MANAGE_EXTERNAL_STORAGE、QUERY_ALL_PACKAGES
证据：APK/安装包已确认两项由 AAR 带入；核心启动正常
```

## 6. 优先处理

```text
1. REQUEST_INSTALL_PACKAGES 是否只服务于广告，能否移除
2. READ_PHONE_STATE 是否必须，能否改为 Android ID / App Set ID
3. 全文件管理能否在 Android 11+ 改用 SAF，减少特殊权限
4. 补 PERM-01 ~ PERM-10 的真机截图
```
