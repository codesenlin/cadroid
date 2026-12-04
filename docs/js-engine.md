# JS 引擎与侧载

> 状态：当前架构说明（2026-12-02）
> 主引擎：Rhino
> 侧载：QuickJS（纯计算 worker）
> 抽象层：`JsEngine` / `SidecarEngine`

## 一、结论

```text
主引擎继续用 Rhino
  Java/UI 反射密集，LiveConnect 调用是微秒级

QuickJS 只做纯计算侧载
  JSON 进 / JSON 出
  不接 Java 反射桥
  不参与主脚本生命周期

不换主引擎
  历史迁移已验证：QuickJS 主引擎的桥成本高于收益
```

## 二、架构

```text
Rhino 主引擎（Script_Loader 后台线程）
  ├─ 全量脚本逻辑
  ├─ Java / Android / UI 反射
  ├─ JsEngine 抽象
  │    ├─ JsContext
  │    ├─ JsScope
  │    ├─ JsScript
  │    └─ RhinoEngine
  │
  └─ quickWorkerCall(...)
       │
       ▼
QuickJS-Worker（独立线程，独占 context）
  ├─ SidecarEngine
  │    ├─ QuickJsSidecar
  │    └─ NoopSidecar
  ├─ JSON 参数 / JSON 结果
  └─ 纯计算、匹配、排序、过滤
```

## 三、JsEngine 抽象层

### 3.1 接口

`JsEngine` 负责主脚本运行时：

```kotlin
interface JsEngine {
    val name: String
    fun enterContext(): JsContext
    fun exitContext()
    fun initScope(context: JsContext, scriptInterface: Any): JsScope
    fun compile(context: JsContext, source: String, sourceName: String?, cacheFile: File?): JsScript
    fun readScriptCache(cacheFile: File, hash: ByteArray?): JsScript?
    fun writeScriptCache(cacheFile: File, hash: ByteArray, script: JsScript)
    fun execute(context: JsContext, script: JsScript, scope: Any?): Any?
    fun callFunction(context: JsContext, scope: Any?, name: String, args: Array<Any?>): Any?
    fun call(context: JsContext, scope: Any?, fn: Any?, thisObj: Any?, args: Array<Any?>): Any?
    fun callCallback(fn: Any?, args: Array<Any?>): Any?
    fun undefined(context: JsContext, scope: Any?): Any?
    fun wrapAsScriptable(obj: Any?, scope: Any?): Any?
    fun readICode(iCode: ByteArray, hash: ByteArray?): JsScript?
    fun writeICode(script: JsScript, hash: ByteArray): ByteArray
}
```

工厂：

```kotlin
fun interface JsEngineFactory {
    fun create(): JsEngine
}

object RhinoEngineFactory : JsEngineFactory {
    override fun create(): JsEngine = RhinoEngine()
}
```

`ScriptManager` 通过 `JsEngineFactory` 创建引擎；测试或未来后端可以替换，但脚本启动后不允许再换。

### 3.2 已完成的迁移

```text
阶段 0  冻结边界                         ✅
阶段 1  WrappedUndefined 收进 JsEngine   ✅
阶段 2  SecurePaste 回调走 JsEngine.call ✅
阶段 3  对象包装统一                     ✅
阶段 4  编译缓存归引擎                   ✅
阶段 5  FakeJsEngine 契约测试            ✅
阶段 6  QuickJS / 预编译新后端           ⚪ 未做
```

当前 `ScriptInterface` / `ScriptManager` 不再直接 `import org.mozilla.javascript.*`。
Rhino 细节集中在：

```text
app/src/main/java/com/xero/ca/script/engine/RhinoEngine.kt
```

契约测试：

```bash
./gradlew :app:testDebugUnitTest --offline
```

### 3.3 边界

引擎层负责：

```text
进入 / 退出上下文
创建全局 scope
编译 / 执行
读写编译缓存
包装 Java 对象
包装 undefined / null
创建 JS 回调
调用 JS 函数
异常转换
```

业务层负责：

```text
脚本加载顺序
缓存文件生命周期
权限、隐私、UI
Intent、Service、通知
CA 业务 API
```

## 四、SidecarEngine 侧载抽象

侧载不是第二种主引擎，接口也不同：

```kotlin
interface SidecarEngine {
    fun isAvailable(): Boolean
    fun register(name: String, source: String): Boolean
    fun call(name: String, argsJson: String, timeoutMs: Long = 10_000): String?
    fun eval(code: String, timeoutMs: Long = 10_000): String?
}
```

实现：

```text
QuickJsSidecar  生产实现，委托 QuickJsWorker
NoopSidecar     不支持时安全返回 false/null
SidecarEngines  唯一入口，测试可替换
```

边界：

```text
没有 scope
没有 Java 反射桥
没有 UI 对象
只有 JSON 进 / JSON 出
独立线程串行执行
失败自动降级，不影响 Rhino
```

暴露给脚本的 4 个 API：

```text
quickWorkerRegister
quickWorkerCall
quickWorkerSetVar
quickWorkerEval
```

## 五、为什么 QuickJS 只做侧载

### 5.1 引擎本身不慢

真机 OPPO PERM10 / Android 14 / arm64：

| 指标 | Rhino | QuickJS | 结论 |
|---|---|---|---|
| 编译 2.7 MB 脚本 | 5–6 s | **645 ms** | QuickJS 快得多 |
| 脚本顶层执行 | 107–110 ms | 307 ms | 都被编译掩盖 |
| 纯 JS 计算（n=50000） | 2400–2471 ms | **49–61 ms** | **快 ~40–47x** |

### 5.2 真正贵的是桥

QuickJS 没有 LiveConnect；每个 `java.*` / `android.*` 都要：

```text
JS 拼 JSON → JNI → Kotlin 解析 → 反射 invoke → 编码 JSON → JS 解析
```

| 项目 | 实测 |
|---|---|
| 单次纯 JSON RPC | 0.3–0.5 ms |
| 单次 raw 方法调用 | 0.7–1.2 ms |
| 单次类代理属性 + 方法调用 | ~2 ms |
| Rhino 同等调用 | 微秒级 |

命令助手一次界面构建约 900–1000 次 Java 调用：

```text
按 0.7–2 ms/次 → 0.6–2 s 通信成本
冷启动单块 4.4–5 s 主线程阻塞
热回调 1.9–2.4 s
```

### 5.3 单线程约束

QuickJS context 单线程，而脚本大量操作 Android View/Handler（只能主线程）。
主引擎放 QuickJS 会把整个 JS 生命周期拖到主线程：

```text
脚本执行与 UI 串行
一次长回调 = 一次界面卡顿
```

Rhino 多线程模型允许脚本在 `Script_Loader` 后台线程跑，长脚本不阻塞 UI。

### 5.4 语义债

脚本有 342 处 `java.*` / `android.*`、`Packages.*`、`instanceof`、`getClass()`。
QuickJS 主引擎需要重写整套 LiveConnect：

```text
命名空间解析
类 / 方法 / 字段包装
重载解析
接口适配器（SAM）
instanceof 语义
异常映射
undefined / null 区分
类加载器
Scriptable 包装
```

任何一项缺失都是真机崩溃。历史主引擎桥最多时：

```text
Kotlin ~1600 行
JS prelude ~497 行
QuickJS 主引擎 ~2246 行（已全部删除）
```

### 5.5 16KB

Android 15+ 16KB page 设备要求 `.so` LOAD 段 16KB 对齐。
最终使用：

```text
io.github.dokar3:quickjs-kt-android:1.0.18
Apache-2.0
四个 ABI 全部 0x4000
```

## 六、侧载收益

| 场景 | 侧载前 | 侧载后 | 收益 |
|---|---|---|---|
| 命令联想匹配（3000 条） | 162–200 ms/次 | **稳态 ~25 ms/次** | **~6–8x** |
| 纯计算基准（n=50000） | 2400–2471 ms | **49–61 ms** | **~40–47x** |

主引擎 QuickJS vs Rhino（历史数据）：

| 指标 | Rhino | QuickJS 主引擎（已删） |
|---|---|---|
| 单次 Java 调用 | 微秒级 | 0.7–2 ms |
| 界面构建 | 后台线程，不阻塞 UI | 主线程阻塞 4.4–5 s |
| 脚本编译 | 5–6 s（后台） | 645 ms（主线程） |
| 热回调 | 通常 <100 ms | 1.9–2.4 s |
| 代码量 | 引擎层 ~300 行 | 桥 + prelude ~2100 行 |

APK 体积：

| 包 | 体积 | native |
|---|---|---|
| debug（R8） | 8.4 MB | `libquickjs.so`×4 + `libturingad.so`×3 |
| release（含广告） | 6.10 MB | 同上 |
| release（`-Pca.withGdt=false`） | 3.39 MB | `libquickjs.so`×4 |

`libquickjs.so` 四个 ABI 合计约 3.3 MB，全部 16KB 对齐。

## 七、适合 / 不适合侧载

| 场景 | 适合 | 原因 |
|---|---|---|
| 匹配 / 过滤 / 排序，数据可缓存 | ✅ | 通信量小、计算重 |
| 解析 / 校验 / 格式化纯 JS 数据 | ✅ | 结果小 |
| 每次传大对象 | ❌ | 序列化吃掉收益 |
| UI 构建 / 反射密集 | ❌ | 留在 Rhino 或搬 Java |
| 需要对象身份 / 回调 / Java 交互 | ❌ | 没有 Java 桥 |

成本模型：

```text
原耗时 T，QuickJS 计算约 T/28，通信成本 C
只有 C < 0.96T 才划算
```

## 八、给后来者的验证清单

如果将来还想评估“换主引擎”，按顺序做，任何一步不划算就停：

1. **用真实脚本 + 真机**统计一次典型 UI 操作有多少次 Java/UI 调用、单次桥成本多少。
2. **不要用纯计算基准代替**：QuickJS 快 40x 的是纯 JS 计算，不是桥调用。
3. 算 **主线程阻塞预算**：单次 UI 构建 >1 s 要分片，>5 s 必然 ANR；引擎是否单线程决定脚本能不能离开主线程。
4. 列出必须支持的 LiveConnect 语义清单，逐项验收。
5. **先问：热点能不能搬 Java？** 实测同一热点：Rhino 28 ms → Java 1.08 ms（26x），QuickJS 0.97 ms（28.7x）——搬 Java 与换 QuickJS 收益基本一样，且没有 native/通信/线程代价。
6. 真要做也优先做 **sidecar**：Rhino 保留 Java 桥，QuickJS 只算纯数据。
7. 涉及 16KB：先查 AAR 的 `.so` LOAD 对齐；目前已知 16KB 可用 `quickjs-kt-android:1.0.18+`。

## 九、附录：历史迁移记录（压缩）

> 完整过程原在 `docs/migration-kotlin-quickjs.md`，现压缩为附录。
> 下面 E0–E2.14 是探索历史，其中 `BuildConfig.JS_ENGINE` / `-Pca.jsEngine` /
> `QuickJsEngine` / `QuickJsBridgeHost` / `quickjs-prelude.js` / `JsEngines` 选择器 /
> `ScriptHealth` / taoweiji 绑定等均已删除；以 E2.15–E2.17 和当前代码为准。

### 9.1 Kotlin 化

迁移开始时 44 个 Java 文件 / 4117 行；现在 `app/src` 下没有 `.java`。

| 阶段 | 内容 | 状态 |
|---|---|---|
| P0 | Kotlin 2.0.21 / jvmTarget 17，首批 5 个无反射风险文件 | ✅ |
| P1 | 12 个低风险 Activity/Service/Receiver/Preference/Provider | ✅ |
| P2 | 6 个中风险 AdProvider / MCAdapter / XApplication / ScriptService / ScriptTileService / RhinoFrameLayout | ✅ |
| P3 | 4 个 JS 桥接面 ScriptInterface / ScriptManager / ScriptFileStream / AnalyticsPlatform | ✅ |
| P4 | 6 个类加载器 `com/faendir/rhino_android/*` | ✅ |
| P5 | 同步到 CA_Reforged / cadroid 并推送 | ✅ |

踩过的语义差：

```text
android.content.Context 与 org.mozilla.javascript.Context 同名
包级私有类型不能出现在 public 返回类型
Java protected 含同包可见，Kotlin 只对子类开放
inner class 不能有 companion object
Java setter 可能被 Kotlin 解析成私有字段
```

必须守住的约定：

```text
JS 可见方法保持 getXxx/setXxx，不要改成 Kotlin 属性
静态成员用 companion object + @JvmStatic
常量用 const val
每次迁移后 assembleDebug + javap 抽查签名
```

### 9.2 引擎迁移时间线

| 阶段 | 内容 | 结果 |
|---|---|---|
| E0 | 抽出 `JsEngine` / `JsContext` / `JsScope` 抽象 | ✅ 保留 |
| E1 | 接入 QuickJS 绑定，跑通最小可用 | ✅ 当时 |
| E2.1–E2.9 | 手写完整 Java 桥：命名空间、反射、重载、instanceof、SAM、异常、prelude | ✅ 真机跑通主界面 |
| E2.10–E2.12 | 双引擎自适应、看门狗、健康回退、同进程切换 | ⚠️ 复杂度过高 |
| E2.13 | 架构转向侧载 | ✅ |
| E2.15–E2.16 | 16KB page 兼容、换 `quickjs-kt` | ✅ 保留 |
| E2.16–E2.17 | 删除 QuickJS 主引擎全部代码 | ✅ 合计 -2246 行 |

### 9.3 主引擎迁移失败的根因

```text
QuickJS 引擎本身快
但 Java 通信桥每次 ms 级
脚本瓶颈是每操作上千次 Java/UI 调用
Rhino 的 LiveConnect 是微秒级
QuickJS 单线程又把脚本拖回主线程
```

最终保留：

```text
Rhino 主引擎
QuickJS 纯计算侧载
JSON 边界
失败降级
```

## 十、代码位置

```text
主引擎抽象
  app/src/main/java/com/xero/ca/script/engine/JsEngine.kt
  app/src/main/java/com/xero/ca/script/engine/RhinoEngine.kt

侧载
  app/src/main/java/com/xero/ca/script/engine/SidecarEngine.kt
  app/src/main/java/com/xero/ca/script/engine/QuickJsWorker.kt
  CA src/core/QuickAccel.kt

调度
  app/src/main/java/com/xero/ca/ScriptManager.kt
  app/src/main/java/com/xero/ca/ScriptInterface.kt

契约测试
  app/src/test/java/com/xero/ca/script/engine/JsEngineContractTest.kt
```

相关文档：

```text
docs/apk-build.md
docs/android-native-features.md
CA docs/data-and-accel.md
```
