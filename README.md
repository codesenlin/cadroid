# 命令助手 Android

[![CI](https://github.com/codesenlin/cadroid/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/codesenlin/cadroid/actions/workflows/ci.yml)
[![CodeQL](https://github.com/codesenlin/cadroid/actions/workflows/codeql.yml/badge.svg?branch=main)](https://github.com/codesenlin/cadroid/actions/workflows/codeql.yml)
[![](https://img.shields.io/badge/powered_by-dsh-4D6BFE?style=flat-square&logo=deepseek&logoColor=white)](https://github.com/deepseek-ai/deepseek-harness)
[![License](https://img.shields.io/github/license/codesenlin/cadroid?style=flat-square&label=license&color=blue)](LICENSE)
[![Version](https://img.shields.io/badge/dynamic/json?url=https%3A%2F%2Fraw.githubusercontent.com%2Fcodesenlin%2Fcadroid%2Fdev%2Fapp%2Fversion.json&query=%24.version&label=version&style=flat-square&color=ff69b4)](https://github.com/codesenlin/cadroid)

## 简介

命令助手 Android 是[命令助手](https://ca.projectxero.top/features.html)的 App 版本，在核心脚本之外
增加了壳子层的能力，如一键粘贴、适配器、从文件管理器加载命令库等。

### 增加特性

* 支持无障碍服务，提供粘贴与监听非打印按键接口
* 支持特殊 Intent 调用
* 支持适配器
* 支持开机自启
* 跟随 Android 系统深色模式
* 支持 Android 13+ 预测性返回手势

### 相关仓库

| 仓库                                   | 说明                                                |
|----------------------------------------|-----------------------------------------------------|
| <https://github.com/codesenlin/CA>     | 本 fork 的核心脚本（构建 APK 前需要先构建它，见下） |
| <https://gitee.com/projectxero/ca>     | 原作者的核心脚本仓库                                |
| <https://github.com/XeroAlpha/cadroid> | 原作者的 Android 壳仓库（本仓库的上游）             |

## 构建

依赖版本集中在：

```text
gradle/libs.versions.toml
```

AGP、Kotlin、AndroidX、Rhino、QuickJS 和 buildscript 的 CVE 修补版本都从这里读取；
本地 `app/libs/` 里的 SDK 仍按文件是否存在决定是否启用。

### 1. 先决条件：准备核心脚本

本仓库只是壳子，核心逻辑用 Kotlin/JS 编写并打包成 JS，源码在 [CA](https://github.com/codesenlin/CA)。构建前先确认
`app/src/main/assets/script.cjs` 存在——推荐直接用 CA 的构建工具生成（它会把下面这套活全干完）：

```bash
cd ../CA
node ./tools/main.mjs shellPrepareDebug     # 调试用：组装核心 → gzip → 加密 → 写入 assets
node ./tools/main.mjs shellBuildRelease     # 正式包：额外做 dex 校验、zipalign、apksigner、导出
```

- 构建工具读 CA 的 `config/shell.json`，SDK / JDK / cadroid 路径会自动探测，无需手填 local 文件
- 正式包会导出到 `CA/build/dist/命令助手(x.y.z).apk`；日常调试也可以直接 `./gradlew :app:assembleDebug`
  （用 `assets/` 里已有的 `script.cjs`）

<details>
<summary>脚本打包方式</summary>

`assets/script.cjs` 现在是**明文 JS**，文件头是 `//CA-PLAIN-1`，不再异或、也不再 GZIP。
APK 本身就是 ZIP，资源会由 APK 压缩；运行时 `ScriptFileStream` 直接读取。

旧版异或/GZIP 热更新没有这个头，会走兼容解密路径；热更新仍由 `core.sign` 验签。
</details>

### 2. 编译 APK

```bash
./gradlew :app:assembleDebug     # 调试包（用 app/signatures/release.keystore 的 testkey 签名）
./gradlew :app:assembleRelease   # 未签名包，交给 CA 的 zipalign + apksigner 签名
```

JDK 不用手动装：字节码级别固定在 Java 17（`compileOptions`），用来跑构建的 JVM 由
`gradle/gradle-daemon-jvm.properties` 固定为 JBR 17，配合 `settings.gradle` 里的
foojay-resolver，缺了会自动下载（Android Studio 用的是它自带的 JBR，一般直接命中）。
从命令行跑 Gradle 时仍需要环境里有一个 Java（或设 `JAVA_HOME`），否则 wrapper 起不来。

`app/signatures/`、`app/libs/`、`assets/script.cjs` 都不入库，缺了也能编译。

## 依赖分类

工程依赖按三类管理：

### 1. 在线依赖

Maven / androidx / Rhino / QuickJS 等版本集中在：

```text
gradle/libs.versions.toml
```

由 Gradle 正常解析，不需要本地文件。

### 2. CA AAR（可选）

CA 仓库执行 `npm run build` 后，把 AAR 复制到：

```text
app/libs/ca.aar
```

也可以显式指定：

```bash
./gradlew ... -Pca.aar=/path/to/ca.aar
```

找不到时只输出 **warning**，跳过 CA 依赖，不影响编译。

### 3. 其他本地依赖（可选）

`app/libs/` 下的统计/广告/加速/扩展包。缺任何一个时输出 **提示**，跳过对应功能，不影响编译。
下面这些组件需要自己准备，放进 `app/libs/`（该目录不入库）。

### TalkingData（统计）

1. 到 <https://www.talkingdata.com/> 按官方流程注册账号并定制专属 SDK，最新版本会发到你指定的邮箱
2. 解压后把 `.jar` 放进 `app/libs/`
3. 改 `app/build.gradle.kts` 里**两处**文件名（`tdAvailable` 的判断、以及 `implementation(files(...))`），
   让它们和你刚放进来的文件名一致
4. Sync / 重新构建

### 腾讯广告转化 SDK（优量汇）

1. 按官方指引 <https://datanexus.qq.com/doc/develop/guider/sdk/android/init> 下载
   [GDT_ActionSDK_Android.zip](https://sr-home-1257214331.file.myqcloud.com/sdk/dmp-sdk-android/GDT_ActionSDK_Android.zip?t=1)
2. 解压后把 `.aar` 放进 `app/libs/`
3. 改 `app/build.gradle.kts` 里**两处**文件名（`gdtAvailable` 的判断、以及 `implementation(files(...))`）
4. Sync / 重新构建

> ⚠️ 这个 aar 带 arm 的 native 库（`armeabi` / `armeabi-v7a` / `arm64-v8a` 的 `libturingad.so`），
> 加了它之后 APK 只支持 arm 架构，x86 设备 / 模拟器装不上。
>
> 补充：优量汇的**广告 SDK 本体**走 Maven（`com.qq.e.union:union`），不用手动放。广告 SDK 与
> 转化 SDK 是**成套加载**的——本地没有这个 aar 时两个都不加载（`BuildConfig.GDT_ENABLED=false`，
> 不请求广告），避免出现「投放广告但缺转化回传」的半套状态。

### PEWS-API（WebSocket 协议，可选）

CA 仓库的扩展构建产物：

```text
CA/build/extensions/PEWS-API/pews-api.jar
```

复制到：

```text
app/libs/pews-api.jar
```

普通 jar 不会自动带依赖，还需要在 `app/build.gradle.kts` 里保留：

```kotlin
if (pewsAvailable) {
    implementation(files("libs/pews-api.jar"))
    implementation(libs.gson)
}
implementation(libs.java.websocket)
```

详细依赖见 CA 的
[extensions/PEWS-API/MANUAL-DEPS.md](https://github.com/codesenlin/CA/blob/canary/extensions/PEWS-API/MANUAL-DEPS.md)。

### CHelper 解析内核（可选）

CA 仓库的扩展构建产物：

```text
CA/extensions/CHelper/Compose/build/outputs/aar/chelper-aar-release.aar
```

复制到：

```text
app/libs/chelper-core.aar
```

AAR 自带 Kotlin 绑定与 arm64-v8a / armeabi-v7a / x86 / x86_64 / riscv64 的
`libCHelperAndroid.so`，存在时自动集成，缺失时使用 `app/src/stub/chelper`。

## 账号/密钥（逐条合并：local > standard > template）

账号信息推荐用模板快速配置：

```bash
cp app/secrets/template.json app/secrets/local.json
```

然后在 `app/secrets/local.json` 里填需要的字符串——**每条都允许为空**，空条目会自动
回退，不影响其它条目。

| 优先级 | 文件                        | 说明                                                                                            |
|--------|-----------------------------|-------------------------------------------------------------------------------------------------|
| 1      | `app/secrets/local.json`    | **本机私人配置**（已 gitignore，可选）                                                          |
| 2      | `app/secrets/standard.json` | **默认配置**：CA 原作者公开的那份值（TalkingData token、优量汇 AppID/广告位、Gitee OAuth 凭据） |
| 3      | `app/secrets/template.json` | **模板**：全部留空，兜底                                                                        |

**合并是按条目（每个 getter）来的，不是整份文件**：例如只填了 TalkingData token、其余留空，
那么广告 AppID / 广告位 / Gitee 那几项会各自回退到默认配置的值；某一条在默认里也是空，
才落回模板的空实现（该功能关闭）。

**实现**：`app/build.gradle.kts` 在构建时解析这三份 JSON、逐条合并，生成 Kotlin
`com/xero/ca/gen/Secret.kt` 参与编译（`app/secrets/` 只当数据源，不参与编译）。
JSON 的值统一是字符串，密钥/公钥也直接填 Base64。
构建日志会列出每一项最终来自哪份：

```
Secret 配置（逐条合并）:
  getTDToken: local（本机） （已配置）
  getGDTAppID: standard（默认） （已配置）
  ...
```

热更新校验公钥是公开信息，默认配置里有**两把**（双 key 兼容）：

- `getVerifyKey()`：我们自己的公钥，配 `app/signatures/privateKey.pem`，由 CA 的
  `shellBuildRelease` 签热更新包；换签名密钥时同步更新这一把
- `getLegacyVerifyKey()`：作者原版正式包里的公钥，用于兼容作者签发的官方热更新

`core.sign` 会用两把 key 依次验签，**任一通过即接受**；两把都不通过才拒绝。

## 致谢

本项目使用或参考了以下开源项目，感谢作者与贡献者：

- [PEWS-API](https://github.com/jocopa3/PEWS-API) — Minecraft WebSocket 协议 SDK，本仓库使用 [Android 兼容 fork](https://github.com/codesenlin/PEWS-API)
- [Java-WebSocket](https://github.com/TooTallNate/Java-WebSocket) — WebSocket 传输层
- [Rhino](https://github.com/mozilla/rhino) — Android 脚本引擎
- [quickjs-kt](https://github.com/dokar3/quickjs-kt) — Android QuickJS 绑定，侧载加速 worker（Apache-2.0）
- [Kotlin](https://github.com/JetBrains/kotlin) — Kotlin Multiplatform / Kotlin/JS
- [CHelper](https://github.com/Yancey2023/CHelper) — 基岩版命令补全内核，cadroid 集成其 Android 绑定与 cpack 资源（GPL-3.0），感谢 Yancey2023 与上游贡献者

## 文档

完整索引：[docs/README.md](docs/README.md)

| 文档                                                                 | 说明                                                          |
|----------------------------------------------------------------------|---------------------------------------------------------------|
| [docs/js-engine.md](docs/js-engine.md)                               | JS 引擎、侧载、抽象层与历史迁移附录                         |
| [docs/apk-build.md](docs/apk-build.md)                               | APK 构建、签名、AAB/16KB 等打包相关说明                       |
| [docs/android-native-features.md](docs/android-native-features.md)       | Android 原生能力清单：预测性返回、照片选择器、16 KB、targetSdk 策略 |
| [docs/fair-memory.md](docs/fair-memory.md)                         | ITGSA 公平运行内存机制客户端适配                            |
| [docs/itgsa/README.md](docs/itgsa/README.md)                       | ITGSA 金标自查：认证矩阵、开放能力与证据                    |
| [docs/native-api.md](docs/native-api.md)                             | cadroid 原生能力 API：预测性返回、悬浮窗权限、照片选择器      |
| [docs/ui-entry-lifecycle.md](docs/ui-entry-lifecycle.md)             | 启动入口、权限页、初始化页与悬浮/页面模式行为规范             |


