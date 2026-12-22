# ITGSA 证据目录

这里放认证自查的可审计证据，不放临时截图。

## 命名

```text
<标准>-<条款>-<设备>-<日期>.<扩展名>
```

示例：

```text
performance-cold-start-PERM10-20261201.txt
security-exported-components-20261201.txt
compatibility-16kb-PERM10-20261201.txt
permission-overlay-PERM10-20261201.png
```

## 每份证据至少包含

```text
应用版本 / versionCode
设备型号 / 系统版本 / API
测试步骤
原始输出或截图
结论（通过 / 失败 / 待复测）
```

## 建议工具

```bash
adb shell am start -W ...
adb shell dumpsys package com.xero.ca.debug
adb shell cmd package compile ...
adb logcat -d -v brief
zipalign -c -P 16 4 app-debug.apk
llvm-readelf -l lib/arm64-v8a/libxxx.so
```

## 当前已有

| 证据 | 位置 | 结论 |
|---|---|---|
| 冷启动脚本编译 | CA/docs/startup-performance.md | 6–7s，性能风险 |
| 16KB zip 对齐 | `compatibility-16kb-PERM10-20261201.txt` | zipalign 通过 |
| 隐私同意 SDK 初始化 | `privacy-consent-PERM10-20261201.txt` | 同意后写入 sdk_consent |
| 全新安装未同意 | `privacy-fresh-consent-PERM10-20261201.txt` | 未同意时 sdk_consent 不存在；同意后写入 |
| 全部 ABI ELF 对齐 | `compatibility-16kb-PERM10-20261201.txt` | LOAD Align 0x4000 |

> 2026-12-01 已在本机执行 zipalign 与 llvm-readelf。
