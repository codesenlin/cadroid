package com.xero.ca.script.engine

/**
 * 侧载引擎抽象：只接纯 JS 计算，不暴露 scope / Java 反射桥。
 *
 * 与 [JsEngine] 的区别：
 *  - JsEngine 管主脚本、全局作用域、Java 对象和回调
 *  - SidecarEngine 只做 JSON 进 / JSON 出，独立线程，可失败降级
 */
interface SidecarEngine {
    fun isAvailable(): Boolean

    /** 注册一个纯 JS 函数。 */
    fun register(name: String, source: String): Boolean

    /** 调用已注册函数，argsJson 为 JSON 数组，返回 JSON 字符串。 */
    fun call(name: String, argsJson: String, timeoutMs: Long = 10_000): String?

    /** 直接执行一段 JS，返回字符串结果。 */
    fun eval(code: String, timeoutMs: Long = 10_000): String?
}

/** 不支持侧载时使用，所有调用都安全返回 null/false。 */
object NoopSidecar : SidecarEngine {
    override fun isAvailable(): Boolean = false
    override fun register(name: String, source: String): Boolean = false
    override fun call(name: String, argsJson: String, timeoutMs: Long): String? = null
    override fun eval(code: String, timeoutMs: Long): String? = null
}

/** 生产实现：委托给 QuickJsWorker。 */
object QuickJsSidecar : SidecarEngine {
    override fun isAvailable(): Boolean = QuickJsWorker.isAvailable()
    override fun register(name: String, source: String): Boolean = QuickJsWorker.register(name, source)
    override fun call(name: String, argsJson: String, timeoutMs: Long): String? =
        QuickJsWorker.call(name, argsJson, timeoutMs)
    override fun eval(code: String, timeoutMs: Long): String? = QuickJsWorker.eval(code, timeoutMs)
}

/** 侧载引擎入口；测试/未来后端可替换。 */
object SidecarEngines {
    @Volatile
    private var engine: SidecarEngine = QuickJsSidecar

    fun get(): SidecarEngine = engine

    fun set(engine: SidecarEngine) {
        this.engine = engine
    }
}
