package com.xero.ca

import android.content.Context
import android.util.Log
import java.lang.reflect.InvocationHandler
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Proxy

/**
 * CA AAR 可选 Java 启动接口（`com.xero.ca.aar.CaAarStartup`）的反射桥。
 *
 * CA 的 AAR 是**可选**依赖：cadroid 不在编译期引用它，所以这里只用反射 +
 * 动态代理。接口契约（与 CA 的 aar/src/main/java/com/xero/ca/aar/CaAarStartup.java 对应）：
 *
 * ```
 * static CaAarStartup create(Context, Host)
 * void start() throws Exception      // 依次请求 Host 执行 stdlib（若有）与 core
 * int  loadLazy()                    // 按 manifest 顺序逐块请求 Host 加载，返回成功块数
 * interface Host {
 *     void executeAsset(String asset) throws Exception
 *     void loadLazy(String asset) throws Exception
 *     void onDone(int lazyLoaded)
 *     void onError(String stage, Throwable error)
 * }
 * ```
 *
 * 找不到类 / 方法签名不匹配 / 调用抛异常时，由 [ScriptManager] 回退到默认的
 * 「直接读 assets/script.cjs，onModulesReady 同步逐块加载」路径。AAR 自带的
 * proguard.txt 负责在消费方开 R8 时保留这两个反射入口。
 */
internal class CaAarStartupBridge private constructor(
    private val startup: Any,
    private val startMethod: Method,
    private val loadLazyMethod: Method,
) {
    /** 委托接口决定启动顺序：stdlib → core。core 的编译/执行时机仍由宿主决定。 */
    fun start() {
        invoke(startMethod)
    }

    /** 委托接口按 manifest 顺序逐块加载 lazy，返回成功块数。 */
    fun loadLazy(): Int = (invoke(loadLazyMethod) as? Number)?.toInt() ?: 0

    private fun invoke(method: Method): Any? {
        try {
            return method.invoke(startup)
        } catch (e: InvocationTargetException) {
            // 接口把宿主异常原样抛出；拆掉反射包装，让 ScriptManager 的 catch 拿到根因。
            throw e.targetException ?: e
        } catch (e: ReflectiveOperationException) {
            throw IllegalStateException("CA AAR 启动接口调用失败: " + method.name, e)
        }
    }

    /** 接口层需要的两个宿主原语；实现由 ScriptManager 提供。 */
    interface HostCallbacks {
        /** 执行 stdlib 或 core（ScriptManager 决定编译/执行时机）。 */
        fun executeAsset(asset: String)

        /** 执行单个 lazy chunk（抛异常表示该块失败，由接口转成 onError 后继续）。 */
        fun loadLazy(asset: String)
    }

    private class HostHandler(private val callbacks: HostCallbacks) : InvocationHandler {
        override fun invoke(proxy: Any, method: Method, args: Array<out Any?>?): Any? {
            val values = args ?: emptyArray()
            when (method.name) {
                "executeAsset" -> {
                    callbacks.executeAsset(values.getOrNull(0) as String)
                    return null
                }
                "loadLazy" -> {
                    callbacks.loadLazy(values.getOrNull(0) as String)
                    return null
                }
                "onDone" -> {
                    Log.i(TAG, "CA AAR 启动调度完成：lazy 成功 " + values.getOrNull(0) + " 块")
                    return null
                }
                "onError" -> {
                    Log.w(
                        TAG,
                        "CA AAR 启动调度失败: " + values.getOrNull(0),
                        values.getOrNull(1) as? Throwable
                    )
                    return null
                }
                "equals" -> return proxy === values.getOrNull(0)
                "hashCode" -> return System.identityHashCode(proxy)
                "toString" -> return "CaAarHostProxy"
            }
            // 接口演进时可能出现未知回调：不崩，交给调用方看 onError/日志。
            Log.w(TAG, "CA AAR 启动接口未知回调: " + method.name)
            return null
        }
    }

    companion object {
        private const val TAG = "Script"

        /** 反射入口类名；必须与 AAR 里 CaAarStartup.CLASS_NAME 一致。 */
        private const val STARTUP_CLASS = "com.xero.ca.aar.CaAarStartup"

        /** Host 是 CaAarStartup 的嵌套接口，字节码名带 $。 */
        private const val HOST_CLASS = STARTUP_CLASS + "\$Host"

        /**
         * 查找并创建 AAR 调度器；AAR 不存在或契约不匹配时返回 null（调用方走默认路径）。
         */
        fun createOrNull(context: Context, callbacks: HostCallbacks): CaAarStartupBridge? {
            val startupClass = try {
                Class.forName(STARTUP_CLASS, false, CaAarStartupBridge::class.java.classLoader)
            } catch (t: Throwable) {
                Log.i(TAG, "CA AAR 启动接口未提供（$STARTUP_CLASS），使用默认 JS 启动")
                return null
            }
            return try {
                val hostClass = Class.forName(HOST_CLASS, false, startupClass.classLoader)
                val host = Proxy.newProxyInstance(
                    hostClass.classLoader,
                    arrayOf(hostClass),
                    HostHandler(callbacks)
                )
                val create = startupClass.getMethod("create", Context::class.java, hostClass)
                val startup = create.invoke(null, context, host)
                    ?: throw IllegalStateException("CaAarStartup.create() 返回 null")
                val start = startupClass.getMethod("start")
                val loadLazy = startupClass.getMethod("loadLazy")
                CaAarStartupBridge(startup, start, loadLazy).also {
                    Log.i(TAG, "CA AAR 启动接口可用（" + startupClass.name + "），委托调度")
                }
            } catch (t: Throwable) {
                Log.w(TAG, "CA AAR 启动接口契约不匹配，回退默认 JS 启动", t)
                null
            }
        }
    }
}
