package com.xero.ca

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.xero.ca.script.engine.JsContext
import com.xero.ca.script.engine.JsEngine
import com.xero.ca.script.engine.JsEngineFactory
import com.xero.ca.script.engine.RhinoEngineFactory
import com.xero.ca.script.engine.JsScope
import com.xero.ca.script.engine.JsScript
import com.xero.ca.script.engine.RhinoEngine
import java.io.File
import java.io.FileInputStream
import java.io.FileReader
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.Reader
import java.lang.ref.WeakReference
import org.json.JSONObject

/**
 * 脚本引擎的管理者：负责加载/编译脚本、在独立线程里跑事件循环。
 *
 * 主引擎固定 Rhino（反射/UI 密集逻辑最快）；引擎细节收在 [JsEngine] /
 * [RhinoEngine] 里。QuickJS 不再是主引擎，只由 [QuickJsWorker] 承担纯计算
 * 侧载加速（JSON 进出）。迁移经过见 docs/js-engine.md。
 */
class ScriptManager private constructor() {

    private var engineFactory: JsEngineFactory = RhinoEngineFactory
    private var engine: JsEngine = engineFactory.create()
    private var cx: JsContext? = null
    private var scope: JsScope? = null
    private var handler: Handler? = null
    private var bindContext: android.content.Context? = null
    @Volatile
    private var scriptInterface: ScriptInterface? = null
    private var debugFile: String? = null
    private var cacheDir: String? = null
    private var hotfix: Hotfix? = null
    private var scriptManifest: ScriptManifest? = null
    /** CA AAR 自带的 Java 启动调度接口；为 null 时走默认 JS 启动路径。 */
    private var aarStartup: CaAarStartupBridge? = null
    /** 已加载的共享 stdlib asset，避免委托/回退两条路径重复求值。 */
    private var stdlibLoadedAsset: String? = null

    @Volatile
    private var running = false
    private var sourceName: String? = null
    private var compiledScript: JsScript? = null

    @Synchronized
    fun prepareScript(ctx: android.content.Context, srcName: String, runAfterPrepared: Boolean) {
        if (running) return
        running = true
        bindContext = ctx
        sourceName = srcName
        scriptManifest = loadManifest(ctx)
        aarStartup = null
        stdlibLoadedAsset = null
        // 主引擎只有 Rhino（反射/UI 密集逻辑最快）；纯 JS 计算走 QuickJsWorker 侧载。
        engine = engineFactory.create()
        // 先创建 ScriptInterface：启动页 onSplashActivityCreate 会检查它是否存在，
        // 晚于启动页创建的话 SplashActivity 会直接 finish，广告回调也就不会触发 startScript。
        scriptInterface = initScriptInterface()
        startPrepareThread(ctx, srcName, runAfterPrepared)
    }

    private fun startPrepareThread(
        ctx: android.content.Context,
        srcName: String,
        runAfterPrepared: Boolean,
    ) {
        val th = Thread(
            Thread.currentThread().threadGroup,
            PrepareCommand(runAfterPrepared),
            "Script_Loader",
            262144,
        )
        th.start()
    }

    @Synchronized
    fun startScript() {
        val h = handler ?: return
        h.post(StartCommand())
    }

    @Synchronized
    fun endScript(callUnload: Boolean) {
        val h = handler ?: return
        if (!running) return
        running = false
        h.post(ExitCommand(callUnload))
    }

    fun endScript() {
        endScript(true)
    }

    fun isRunning(): Boolean = running

    @Synchronized
    fun callScriptHook(name: String, args: Array<Any?>) {
        handler ?: return
        val c = cx ?: return
        engine.callFunction(c, scope, name, args)
    }

    fun setHotfix(coreFile: String, signFile: String, verifyKeys: List<ByteArray>, versionCode: Int) {
        hotfix = Hotfix(coreFile, signFile, verifyKeys, versionCode)
    }

    fun setCacheDir(cacheDir: String) {
        this.cacheDir = cacheDir
    }

    /** 当前使用的脚本引擎（E3 双引擎切换时从这里换）。 */
    fun getEngine(): JsEngine = engine

    /** 仅供测试或未来后端切换；必须在 prepareScript 前调用。 */
    fun setEngineFactory(factory: JsEngineFactory) {
        if (running) throw IllegalStateException("脚本已启动，不能更换引擎工厂")
        engineFactory = factory
        engine = factory.create()
    }

    fun getContext(): JsContext? = cx

    fun getScope(): JsScope? = scope

    fun getBindContext(): android.content.Context? = bindContext

    fun getScriptInterface(): ScriptInterface? = scriptInterface

    fun getHandler(): Handler? = handler

    @Throws(IOException::class)
    fun open(path: String): InputStream? {
        val file = debugFile
        if (file != null) {
            val src = File(file)
            return FileInputStream(File(src.parent, path))
        } else if (bindContext != null) {
            return bindContext!!.assets.open(path)
        }
        return null
    }

    private fun initScriptInterface(): ScriptInterface = ScriptInterface(this)

    @Throws(IOException::class)
    private fun getScriptReader(): Reader {
        val file = debugFile
        if (file != null) {
            try {
                return FileReader(file)
            } catch (e: IOException) {
                Log.e("Script", "Loading debugFile failed", e)
            }
        }
        val hf = hotfix
        if (hf != null) {
            try {
                return InputStreamReader(hf.getInputStream())
            } catch (e: IOException) {
                Log.e("Script", "Loading hotfix failed", e)
            }
        }
        val manifest = scriptManifest
        val coreAsset = manifest?.core ?: "script.cjs"
        return InputStreamReader(ScriptFileStream.fromAsset(bindContext!!, coreAsset))
    }

    private fun loadManifest(ctx: android.content.Context): ScriptManifest? {
        return try {
            val json = ctx.assets.open("script.manifest.json").bufferedReader().use { it.readText() }
            val obj = JSONObject(json)
            val core = obj.optString("core", "script.cjs")
            val stdlib = obj.optString("stdlib", "").ifEmpty { null }
            val lazyArray = obj.optJSONArray("lazy")
            val lazy = ArrayList<String>()
            if (lazyArray != null) {
                for (i in 0 until lazyArray.length()) lazy.add(lazyArray.optString(i))
            }
            Log.i("Script", "script manifest core=$core lazy=$lazy")
            ScriptManifest(core, stdlib, lazy)
        } catch (t: Throwable) {
            null
        }
    }

    private fun loadSharedStdlib(asset: String) {
        // 委托路径与默认回退路径可能都会请求同一个 stdlib：重复求值会覆盖模块对象，
        // 虽然通常无害，但白费一次编译，这里直接幂等处理。
        if (stdlibLoadedAsset == asset) return
        val managerContext = bindContext ?: return
        val source = managerContext.assets.open(asset).bufferedReader().use { it.readText() }
        // Kotlin stdlib 的 UMD 在 CommonJS 分支才导出 $_$；用 fake module/exports 包一层。
        val wrapper = "(function(){var module={exports:{}};var exports=module.exports;" +
                source +
                ";var g=(typeof MapScript!=='undefined'?MapScript.global:globalThis);" +
                "g['kotlin-kotlin-stdlib']=module.exports;})()"
        val script = engine.compile(cx!!, wrapper, asset, null)
        engine.execute(cx!!, script, scope)
        stdlibLoadedAsset = asset
        Log.i("Script", "shared stdlib loaded: $asset")
    }

    @Throws(IOException::class)
    private fun getCompiledScript(): JsScript {
        scriptManifest?.stdlib?.let { loadSharedStdlib(it) }
        val source = getScriptReader().use { it.readText() }
        val cache = cacheDir
        val cacheFile = if (cache != null && debugFile != null) File(cache, "script.obj") else null
        return engine.compile(cx!!, source, sourceName, cacheFile)
    }

    @Throws(IOException::class, ClassNotFoundException::class)
    fun executeScriptCache(cacheFile: String, hash: ByteArray?, scope: Any?): Any? {
        val script = engine.readScriptCache(File(cacheFile), hash) ?: throw IOException("无法读取脚本缓存: $cacheFile")
        return engine.execute(cx!!, script, scope)
    }

    @Throws(IOException::class)
    fun writeScriptCache(source: String, sourceName: String?, cacheFile: String, hash: ByteArray) {
        val script = engine.compile(cx!!, source, sourceName, null)
        engine.writeScriptCache(File(cacheFile), hash, script)
    }

    @Throws(IOException::class, ClassNotFoundException::class)
    fun executeICode(iCode: ByteArray, hash: ByteArray?, scope: Any?): Any? {
        val script = engine.readICode(iCode, hash) ?: throw IOException("无法读取 iCode")
        return engine.execute(cx!!, script, scope)
    }

    @Throws(IOException::class)
    fun compileICode(source: String, sourceName: String?, hash: ByteArray): ByteArray {
        val script = engine.compile(cx!!, source, sourceName, null)
        return engine.writeICode(script, hash)
    }

    /** 把 Java 对象包装成脚本可直接调用的值（引擎相关，交给 [engine]）。 */
    fun wrapAsScriptable(obj: Any?, scope: Any?): Any? = engine.wrapAsScriptable(obj, scope)

    /** 调用脚本函数值；由 ScriptInterface 的 SecurePaste 等桥接使用。 */
    fun callScriptCallback(fn: Any?, args: Array<Any?>): Any? =
        engine.callCallback(fn, args)

    /** 脚本世界的 undefined；引擎无关入口。 */
    fun getUndefined(): Any? {
        val c = cx ?: return null
        return engine.undefined(c, scope)
    }

    @Volatile
    private var lazyLoaded = false

    /** JS 侧 installAll + G.initialize 完成后调用；此时才能安全加载 lazy chunk。 */
    @Synchronized
    fun onModulesReady() {
        if (lazyLoaded) return
        lazyLoaded = true
        // 可选路径：CA AAR 提供 Java 调度接口时，由它按 manifest 逐个调度 lazy。
        val bridge = aarStartup
        if (bridge != null) {
            try {
                val loaded = bridge.loadLazy()
                Log.i("Script", "CA AAR lazy 调度完成: $loaded/${scriptManifest?.lazy?.size ?: 0}")
                return
            } catch (t: Throwable) {
                Log.w("Script", "CA AAR lazy 调度失败，回退默认逐块加载", t)
            }
        }
        // 默认路径（保持原行为）：同步逐块执行 manifest.lazy，单块失败只告警。
        val manifest = scriptManifest ?: return
        manifest.lazy.forEach { asset ->
            try {
                executeAdditionalScript(asset)
                Log.i("Script", "lazy chunk loaded: $asset")
            } catch (t: Throwable) {
                Log.w("Script", "lazy chunk failed: $asset", t)
            }
        }
    }

    /** 委托路径的宿主回调：stdlib / core 由接口按顺序请求，编译/执行时机仍在这里。 */
    private val aarHostCallbacks = object : CaAarStartupBridge.HostCallbacks {
        override fun executeAsset(asset: String) = executeStartupAsset(asset)

        override fun loadLazy(asset: String) {
            // 逐块日志与默认路径同格式，真机脚本可以统一断言 24 条 loaded。
            try {
                executeAdditionalScript(asset)
                Log.i("Script", "lazy chunk loaded: $asset")
            } catch (t: Throwable) {
                Log.w("Script", "lazy chunk failed: $asset", t)
                throw t
            }
        }
    }

    /**
     * 执行接口请求的启动资产：
     *  - stdlib：立即编译执行（与默认 getCompiledScript 的第一步一致）；
     *  - core：只编译到 [compiledScript]，执行仍由 StartCommand 负责，保持原有启动时序。
     */
    private fun executeStartupAsset(asset: String) {
        val manifest = scriptManifest
        if (manifest?.stdlib == asset) {
            loadSharedStdlib(asset)
            return
        }
        compiledScript = compileAsset(asset)
        Log.d("Script", "CA AAR 调度: core 已编译（$asset）")
    }

    /** 编译一个 assets 脚本（不执行）；委托路径的 core 用。 */
    @Throws(IOException::class)
    private fun compileAsset(asset: String): JsScript {
        val managerContext = bindContext ?: throw IOException("脚本上下文已释放")
        val source = managerContext.assets.open(asset).bufferedReader().use { it.readText() }
        return engine.compile(cx!!, source, asset, null)
    }

    /** 在主脚本之后执行额外的 JS asset，复用当前 Engine / Context / Scope。 */
    fun executeAdditionalScript(assetName: String): Any? {
        val context = cx ?: return null
        val managerContext = bindContext ?: return null
        val source = managerContext.assets.open(assetName).bufferedReader().use { it.readText() }
        val script = engine.compile(context, source, assetName, null)
        return engine.execute(context, script, scope)
    }

    private var lastInitError: Throwable? = null

    /** 初始化引擎运行时；失败把异常记到 [lastInitError]，由调用方决定是否回退。 */
    private fun initScriptRuntime(): Boolean = try {
        cx = engine.enterContext()
        scope = engine.initScope(cx!!, scriptInterface!!)
        handler = Handler()
        true
    } catch (t: Throwable) {
        lastInitError = t
        Log.e("Script", "脚本引擎 ${engine.name} 初始化失败", t)
        false
    }

    private fun reportEngineError(t: Throwable?) {
        val ctx = bindContext ?: return
        XApplication.reportError(
            ctx.applicationContext, Thread.currentThread(),
            IllegalStateException("脚本引擎初始化失败（${engine.name} 运行时不可用）", t)
        )
    }

    inner class PrepareCommand(private val runAfterPrepared: Boolean) : Runnable {
        override fun run() {
            Looper.prepare()
            if (!prepareOnCurrentThread(runAfterPrepared)) return
            Looper.loop()
            shutdownRuntime()
        }

        private fun prepareOnCurrentThread(runAfterPrepared: Boolean): Boolean {
            // 引擎初始化放在 try 里：Rhino 1.9 用到的 jdk.dynalink / StackWalker 在
            // Android 上不存在，正常情况下（-1 纯解释）不会加载到它们，但万一触发，
            // 抛的是 ExceptionInInitializerError（Error 不是 Exception），这里必须接住，
            // 否则直接崩在启动阶段。
            if (scriptInterface == null) scriptInterface = initScriptInterface()
            if (!initScriptRuntime()) {
                reportEngineError(lastInitError)
                return false
            }
            // 可选路径：CA AAR 自带的 Java 启动调度接口存在时，把「stdlib → core」的顺序
            // 交给它；不存在或失败则落回下面的默认编译路径。
            if (prepareWithAarStartup()) {
                if (runAfterPrepared) {
                    startScript()
                } else {
                    scriptInterface?.onScriptReady()
                }
                return true
            }
            try {
                val time = SystemClock.uptimeMillis()
                compiledScript = getCompiledScript()
                Log.d("Script", "Script Compiled in " + (SystemClock.uptimeMillis() - time) + "ms")
            } catch (e: Exception) {
                val ctx = bindContext ?: return false
                XApplication.reportError(
                    ctx.applicationContext, Thread.currentThread(),
                    SecurityException("Fail to decode and execute the script.", e)
                )
                return false
            }
            if (runAfterPrepared) {
                startScript()
            } else {
                scriptInterface?.onScriptReady()
            }
            return true
        }

        /**
         * 尝试用 CA AAR 的 Java 接口接管启动调度；成功返回 true。
         *
         * 需要回退的三种情况：AAR 不存在、接口契约不匹配、start() 在宿主执行阶段失败。
         * 调试文件（createDebuggable）与 hotfix 的 core 来源不是 assets，继续走默认路径。
         */
        private fun prepareWithAarStartup(): Boolean {
            if (debugFile != null || hotfix != null) return false
            val ctx = bindContext ?: return false
            val bridge = try {
                CaAarStartupBridge.createOrNull(ctx, aarHostCallbacks) ?: return false
            } catch (t: Throwable) {
                Log.w("Script", "CA AAR 启动接口桥接失败，回退默认 JS 启动", t)
                return false
            }
            return try {
                val time = SystemClock.uptimeMillis()
                bridge.start()
                aarStartup = bridge
                Log.i(
                    "Script",
                    "CA AAR 启动接口接管启动调度（core=${
                        scriptManifest?.core ?: "script.cjs"
                    }, lazy=${scriptManifest?.lazy?.size ?: 0}, ${
                        SystemClock.uptimeMillis() - time
                    }ms）"
                )
                true
            } catch (t: Throwable) {
                // 可能出现「stdlib 已执行、core 编译失败」的半成品状态：清掉已编译的 core，
                // 让默认路径重新走一遍（stdlib 由 loadSharedStdlib 的幂等标记避免重复求值）。
                compiledScript = null
                aarStartup = null
                Log.w("Script", "CA AAR 启动接口 start() 失败，回退默认 JS 启动", t)
                false
            }
        }
    }

    /** 释放运行时（Rhino 在脚本线程 loop 退出后调用）。 */
    private fun shutdownRuntime() {
        try {
            engine.exitContext()
        } catch (_: Throwable) {
        }
        cx = null
        scope = null
        handler = null
        scriptInterface = null
    }

    inner class StartCommand : Runnable {
        override fun run() {
            val script = compiledScript
            if (script != null) {
                val t0 = SystemClock.uptimeMillis()
                engine.execute(cx!!, script, scope)
                Log.i("Script", "脚本执行完毕，用了 " + (SystemClock.uptimeMillis() - t0) + "ms")
                compiledScript = null
            }
        }
    }

    inner class ExitCommand(private val callUnload: Boolean) : Runnable {
        override fun run() {
            if (callUnload) callScriptHook("unload", arrayOf())
            scriptInterface?.clearBridge()
            handler?.looper?.quit()
            debugFile = null
        }
    }

    inner class Hotfix(
        private val coreFile: String,
        private val signFile: String,
        private val verifyKeys: List<ByteArray>,
        private val versionCode: Int,
    ) {
        @Throws(IOException::class)
        fun getInputStream(): InputStream =
            ScriptFileStream.fromFile(bindContext!!, coreFile, signFile, verifyKeys, versionCode)
    }

    private data class ScriptManifest(val core: String, val stdlib: String?, val lazy: List<String>)

    companion object {
        private var instance: WeakReference<ScriptManager?> = WeakReference(null)

        @JvmStatic
        @Synchronized
        fun hasInstance(): Boolean = instance.get() != null

        @JvmStatic
        @Synchronized
        fun getInstance(): ScriptManager {
            var m = instance.get()
            if (m == null) {
                m = ScriptManager()
                instance = WeakReference(m)
            }
            return m
        }

        @JvmStatic
        fun createDebuggable(debugFile: String): ScriptManager? {
            val m = instance.get()
            return if (m == null || !m.isRunning()) {
                val created = ScriptManager()
                created.debugFile = debugFile
                instance = WeakReference(created)
                created
            } else {
                null
            }
        }
    }
}
