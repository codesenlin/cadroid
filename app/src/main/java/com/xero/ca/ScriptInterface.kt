package com.xero.ca

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.core.content.ContextCompat
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.util.Log
import android.view.KeyEvent
import android.view.View

import com.xero.ca.api.NativeCapabilities
import com.xero.ca.gen.Secret
import com.xero.ca.script.AnalyticsPlatform
import com.xero.ca.script.CHelperBridge
import com.xero.ca.script.RhinoFrameLayout
import com.xero.ca.script.RhinoWebSocketClientHelper
import com.xero.ca.script.PewsWebSocketBridge
import com.xero.ca.script.RhinoWebView
import com.xero.ca.script.ScriptObject

import java.io.File
import java.io.IOException
import java.net.URISyntaxException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

import org.mozilla.javascript.Context as RhinoContext
import org.mozilla.javascript.Function
import org.mozilla.javascript.ScriptableObject

/**
 * 暴露给核心脚本的 Java 接口对象。
 *
 * 注意：这个类里的公有方法、字段名都被 AndroidBridge.js 通过反射访问，
 * 迁移到 Kotlin 时必须逐个保持原名（不要改成 Kotlin 属性），
 * 静态成员用 @JvmStatic、常量用 const val。
 */
@ScriptObject
@Suppress("SameReturnValue")
class ScriptInterface(manager: ScriptManager) {
    private val mManager: ScriptManager = manager
    private val mContext = manager.getBindContext()!!
    private var mBindActivity: SplashActivity? = null
    private var mBindLandingActivity: LandingActivity? = null
    private var mBindService: ScriptService? = null
    private val mUiThread: Thread
    private val mUiHandler: Handler
    private val mPreference: Preference
    private var mBridge: Bridge? = null
    private val mCallbackProxy: CallbackProxy
    private var mOnlineMode = false
    private var mOfflineReason: String? = null

    init {
        if (mContext is ScriptService) {
            mBindService = mContext
        }
        mUiHandler = Handler(mContext.mainLooper)
        mUiThread = mContext.mainLooper.thread
        mPreference = Preference.getInstance(mContext)
        mCallbackProxy = CallbackProxy()
    }

    fun reportError(techInfo: String?) {
        mContext.applicationContext.startActivity(
            BugReportActivity.createIntent(mContext, techInfo ?: "", android.os.Process.myPid())
        )
    }

    fun setLoadingTitle(title: String) {
        mBindActivity?.setLoadingTitle(title)
    }

    fun runOnUiThread(action: Runnable) {
        if (Thread.currentThread() != mUiThread) {
            mUiHandler.post(action)
        } else {
            action.run()
        }
    }

    fun setBridge(bridge: Bridge?) {
        mBridge = bridge
        GameBridgeService.setCallback(mCallbackProxy)
        AccessibilitySvc.setLifeCycleListener(mCallbackProxy)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            ScriptTileService.setTileListener(mCallbackProxy)
        }
    }

    fun clearBridge() {
        mBridge = null
        GameBridgeService.removeCallback()
        AccessibilitySvc.setLifeCycleListener(null)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            ScriptTileService.setTileListener(null)
        }
    }

    fun getContext(): Context = mContext

    /** Android SDK 版本统一由壳层提供，CA 脚本不再直接读 Build.VERSION。 */
    fun getAndroidSdk(): Int = Build.VERSION.SDK_INT

    fun isAndroidSdkAtLeast(level: Int): Boolean = Build.VERSION.SDK_INT >= level

    // 常用 Android 能力统一由壳层判断，CA 只消费布尔能力。
    fun isOverlayWindowTypeSupported(): Boolean = Build.VERSION.SDK_INT >= 26
    fun isTileServiceSupported(): Boolean = Build.VERSION.SDK_INT >= 24
    fun isPendingIntentFlagsSupported(): Boolean = Build.VERSION.SDK_INT >= 23
    fun isMutablePendingIntentSupported(): Boolean = Build.VERSION.SDK_INT >= 31
    fun isForegroundServicePendingIntentSupported(): Boolean = Build.VERSION.SDK_INT >= 27
    fun isShortcutSupported(): Boolean = Build.VERSION.SDK_INT >= 26
    fun isDocumentPathSupported(): Boolean = Build.VERSION.SDK_INT >= 26
    fun isScopedStorageSupported(): Boolean = Build.VERSION.SDK_INT >= 29
    fun isManageExternalStorageSupported(): Boolean = Build.VERSION.SDK_INT >= 30
    fun isStorageByPackageSupported(): Boolean = Build.VERSION.SDK_INT >= 33
    fun isImageDecoderSupported(): Boolean = Build.VERSION.SDK_INT >= 28
    fun isNotificationChannelSupported(): Boolean = Build.VERSION.SDK_INT >= 26
    fun isLocaleListSupported(): Boolean = Build.VERSION.SDK_INT >= 24
    fun isHtmlSegmentSupported(): Boolean = Build.VERSION.SDK_INT >= 24
    fun isExtendedColorApiSupported(): Boolean = Build.VERSION.SDK_INT >= 26
    fun isColorLongApiSupported(): Boolean = Build.VERSION.SDK_INT >= 29
    fun isOverlaySettingsSupported(): Boolean = Build.VERSION.SDK_INT >= 23

    fun getBindActivity(): SplashActivity? = mBindActivity

    fun getBindService(): ScriptService? = mBindService

    fun isActivityRunning(): Boolean = mBindActivity != null

    fun isServiceRunning(): Boolean = mBindService != null

    fun getIntent(): Intent? = mBindService?.getLastIntent()

    fun quit() {
        mBindService?.stopSelf()
        mBindActivity?.finishAndRemoveTask()
        mBindLandingActivity?.finishAndRemoveTask()
    }

    fun checkSelfPermission(permission: String): Int =
        mContext.checkPermission(permission, android.os.Process.myPid(), android.os.Process.myUid())

    fun beginPermissionRequest() {
        mContext.startActivity(
            Intent(mContext, PermissionRequestActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    fun startActivityForResult(intent: Intent, requestCode: Int) {
        if (mBridge == null || mBridge!!.applyIntent(intent)) {
            mContext.startActivity(ReturnDataActivity.createIntent(mContext, intent, requestCode))
        }
    }

    fun getPreference(): Preference = mPreference

    fun getAdsEnabled(): Boolean = mPreference.getAdsEnabled()

    fun setAdsEnabled(v: Boolean) {
        mPreference.setAdsEnabled(v)
        if (v) XApplication.initAdsSdk(mContext.applicationContext)
    }

    fun getAnalyticsEnabled(): Boolean = mPreference.getAnalyticsEnabled()

    fun setAnalyticsEnabled(v: Boolean) {
        mPreference.setAnalyticsEnabled(v)
        if (v) XApplication.initAnalyticsSdk(mContext.applicationContext)
    }

    fun isAdSupported(): Boolean = BuildConfig.GDT_ENABLED

    fun isAnalyticsSupported(): Boolean = BuildConfig.TD_ENABLED

    fun getAccessibilitySvc(): AccessibilitySvc? = AccessibilitySvc.getInstance()

    fun goToAccessibilitySetting() {
        AccessibilitySvc.goToAccessibilitySetting(mContext)
    }

    fun getScriptManager(): ScriptManager = mManager

    fun isPewsAvailable(): Boolean = BuildConfig.PEWS_ENABLED

    fun isJavaClassAvailable(name: String): Boolean = try {
        Class.forName(name) != null
    } catch (t: Throwable) {
        false
    }

    fun onSystemUiModeChanged() {
        try {
            ScriptManager.getInstance().callScriptHook("onSystemUiModeChanged", arrayOf())
        } catch (t: Throwable) {
            // 脚本尚未加载或已结束时无需处理
        }
    }

    fun isSystemDarkMode(): Boolean = try {
        NativeCapabilities.isSystemDarkMode(mContext)
    } catch (t: Throwable) {
        false
    }

    fun getPrimaryAbi(): String = try {
        Build.SUPPORTED_ABIS.firstOrNull() ?: ""
    } catch (t: Throwable) {
        ""
    }

    fun createPewsWebSocketBridge(port: Int, listener: PewsWebSocketBridge.Listener?): PewsWebSocketBridge =
        PewsWebSocketBridge(port, listener)

    fun isCHelperAvailable(): Boolean =
        CHelperBridge.isAvailable(mContext.assets)

    fun isCHelperNativeAvailable(): Boolean = CHelperBridge.nativeAvailable()

    fun probeCHelper(pack: String?, command: String): String =
        CHelperBridge.probe(mContext.assets, pack ?: "", command)

    fun chelperStructure(pack: String?, command: String): String =
        CHelperBridge.structure(mContext.assets, pack ?: "", command)

    fun chelperQuery(pack: String?, command: String, cursor: Int): String =
        CHelperBridge.query(mContext.assets, pack ?: "", command, cursor)

    fun chelperApplySuggestion(pack: String?, command: String, cursor: Int, which: Int): Array<String> =
        CHelperBridge.applySuggestion(mContext.assets, pack ?: "", command, cursor, which)

    fun createWSClient(uri: String, delegate: RhinoWebSocketClientHelper.DelegateInterface?): RhinoWebSocketClientHelper =
        try {
            RhinoWebSocketClientHelper(uri, delegate)
        } catch (e: URISyntaxException) {
            throw RuntimeException("Cannot create RhinoWebSocketClientHelper:" + e.message, e)
        }

    fun fileToUri(file: File): Uri = UnsafeFileProvider.getUriForFile(file)

    fun createFrameLayout(callback: RhinoFrameLayout.Callback?): RhinoFrameLayout =
        RhinoFrameLayout(mContext, callback)

    /** 当前脚本引擎名（固定 "Rhino"；保留此 API 给脚本兼容）。 */
    fun getScriptEngine(): String = mManager.getEngine().name

    // ---------- QuickJS 侧载加速 worker（Rhino 主引擎调用，纯 JS 计算） ----------

    /** 壳侧统一判断 QuickJS worker 能力；JS 只读取这个结果。 */
    fun quickWorkerAvailable(): Boolean = com.xero.ca.script.engine.QuickJsWorker.isAvailable()

    /** 在 QuickJS worker 注册一个纯 JS 函数（source: "function name(args){...}"）。 */
    fun quickWorkerRegister(source: String): Boolean {
        // 从 "function name(" 里提取函数名
        val name = Regex("function\\s+([A-Za-z0-9_$]+)\\s*\\(").find(source)?.groupValues?.get(1) ?: return false
        // 多行函数源要转义换行，否则 eval("...") 里的字符串字面量直接断行
        val escaped = source.replace("\\", "\\\\").replace("\"", "\\\"")
            .replace("\n", "\\n").replace("\r", "")
        com.xero.ca.script.engine.QuickJsWorker.eval("eval(\"$escaped\"); true") ?: return false
        return com.xero.ca.script.engine.QuickJsWorker.eval("typeof $name === 'function'") == "true"
    }

    /** 调用 worker 里的函数，argsJson 是 JSON 数组，返回 JSON 字符串。 */
    fun quickWorkerCall(name: String, argsJson: String): String? =
        com.xero.ca.script.engine.QuickJsWorker.call(name, argsJson)

    /** 直接执行 JS（调试/基准用），返回结果字符串。 */
    fun quickWorkerEval(code: String): String? = com.xero.ca.script.engine.QuickJsWorker.eval(code)

    /**
     * 把一个 JSON 值缓存到 worker 的全局变量里（只传一次，后续调用复用）。
     * 用于大块数据（命令库等）避免每次调用都序列化。
     */
    fun quickWorkerSetVar(name: String, json: String): Boolean {
        val safe = name.filter { it.isLetterOrDigit() || it == '_' }
        if (safe.isEmpty()) return false
        val escaped = json.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "")
        val result = com.xero.ca.script.engine.QuickJsWorker.eval(
            "globalThis.$safe = JSON.parse(\"$escaped\"); true"
        )
        if (result != "true") {
            Log.w("Script", "quickWorkerSetVar 失败: " + safe + " len=" + json.length + " => " +
                (result ?: "null").take(500))
        }
        return result == "true"
    }


    fun getShellVersion(): Int = BuildConfig.SHELL_VERSION

    fun getVersionCode(): Int = BuildConfig.VERSION_CODE

    fun getVersion(): String = BuildConfig.VERSION_NAME

    fun getVerifyKey(): ByteArray = Secret.getVerifyKey()

    fun getGiteeFeedbackToken(): String = Secret.getGiteeFeedbackToken()

    fun createWebView(delegee: RhinoWebView.Delegee?): RhinoWebView =
        RhinoWebView(mContext).setDelegee(delegee)

    fun getGiteeClientId(): String = Secret.getGiteeClientId()

    fun getGiteeClientSecret(): String = Secret.getGiteeClientSecret()

    fun getAnalyticsPlatform(): AnalyticsPlatform = AnalyticsPlatform.getInstance()

    fun isOnlineMode(): Boolean = mOnlineMode

    fun areNotificationsEnabled(): Boolean =
        NativeCapabilities.areNotificationsEnabled(mContext)

    fun openNotificationSettings(): Boolean = try {
        mContext.startActivity(
            NativeCapabilities.notificationSettingsIntent(mContext)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        true
    } catch (t: Throwable) {
        false
    }

    fun isDynamicColorSupported(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    fun getSystemAccentColor(): Int = NativeCapabilities.systemAccentColor(mContext)

    fun canDrawOverlays(): Boolean {
        // 优先用前台 Activity 查询；部分 ROM 的 service context 会误报。
        val activity = mBindActivity ?: mBindLandingActivity
        return NativeCapabilities.canDrawOverlays(activity ?: mContext)
    }

    fun isPerAppLanguageSupported(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    fun getApplicationLocales(): String = NativeCapabilities.applicationLocales(mContext)

    fun setApplicationLocales(languageTags: String): Boolean =
        NativeCapabilities.setApplicationLocales(mContext, languageTags)

    fun saveImageToPictures(bitmap: Bitmap, displayName: String): String? =
        NativeCapabilities.saveBitmapToPictures(mContext, bitmap, displayName)

    fun createPhotoPickerIntent(): Intent? = NativeCapabilities.photoPickerIntent()

    fun registerBackInvoked(view: View) {
        NativeCapabilities.registerBackCallback(view) { mBridge?.onOverlayBack() }
    }

    fun finishLanding() {
        mBindLandingActivity?.finish()
        mBindLandingActivity = null
    }

    /** 悬浮模式下主界面打开时把权限页退到后台，返回主界面时只剩悬浮球。 */
    fun hideLanding() {
        mBindLandingActivity?.moveTaskToBack(true)
    }

    fun showLanding() {
        // 首次启动的 Splash 任务不能留在后台，否则返回桌面后再点图标会把它拉回来。
        mBindActivity?.finishAndRemoveTask()
        mContext.startActivity(
            Intent(mContext, LandingActivity::class.java)
                // 独立任务，返回时只退到后台，不销毁页面；再次点图标复用同一任务。
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    fun getOfflineReason(): String? = mOfflineReason

    fun onScriptReady() {
        AdProvider.getInstance().runAfterComplete(mCallbackProxy)
    }

    fun notifyTileUpdate() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            ScriptTileService.getInstance()?.notifyUpdate()
        }
    }

    fun beginForegroundTask(intent: Intent) {
        mContext.startActivity(
            intent.setClass(mContext, ForegroundTaskActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    @Throws(IOException::class, ClassNotFoundException::class)
    fun executeScriptCache(cacheFile: String, hash: ByteArray?, scope: Any?): Any? =
        mManager.executeScriptCache(cacheFile, hash, scope)

    @Throws(IOException::class)
    fun writeScriptCache(source: String, sourceName: String?, cacheFile: String, hash: ByteArray) {
        mManager.writeScriptCache(source, sourceName, cacheFile, hash)
    }

    @Throws(IOException::class, ClassNotFoundException::class)
    fun executeICode(iCode: ByteArray, hash: ByteArray?, scope: Any?): Any? =
        mManager.executeICode(iCode, hash, scope)

    @Throws(IOException::class)
    fun compileICode(source: String, sourceName: String?, hash: ByteArray): ByteArray =
        mManager.compileICode(source, sourceName, hash)

    /**
     * 把 JS 对象包成"静态类型为 Scriptable"的包装对象，脚本用它调内部方法
     * （get/put/delete/has 等）来模拟 Proxy。
     *
     * Rhino 1.9 的 NativeJavaObject 第三个参数换成了 TypeInfo，而且脚本里
     * `Class.forName(...)` 在反射调用下会走引导类加载器、找不到应用类，
     * 所以具体包装放在引擎实现里做（见 RhinoEngine.wrapAsScriptable）。
     */
    fun wrapAsScriptable(obj: Any?, scope: Any?): Any? =
        mManager.wrapAsScriptable(obj, scope)

    fun getUserID(): String = mPreference.getUserId()

    @ScriptObject
    interface Bridge {
        fun applyIntent(intent: Intent): Boolean

        fun onAccessibilitySvcCreate()

        fun onAccessibilitySvcDestroy()

        fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?)

        fun onBeginPermissionRequest(activity: PermissionRequestActivity)

        fun onNewIntent(intent: Intent)

        fun onLandingActivityReady(activity: LandingActivity)

        fun onFairMemory(trim: Boolean)

        fun onExitRequested()

        fun onOverlayBack()

        fun onKeyEvent(event: KeyEvent)

        fun onRemoteEnabled()

        fun onRemoteMessage(msg: Message)

        fun onRemoteDisabled()

        fun onTileReady(config: ScriptTileService.TileConfig)

        fun onTileClick(config: ScriptTileService.TileConfig)

        fun onBeginForegroundTask(activity: ForegroundTaskActivity, intent: Intent?)
    }

    inner class CallbackProxy : AccessibilitySvc.ServiceLifeCycleListener,
        GameBridgeService.Callback, AdProvider.OnCompleteListener, ScriptTileService.TileListener {

        override fun onCreate() {
            mBridge?.onAccessibilitySvcCreate()
        }

        override fun onDestroy() {
            mBridge?.onAccessibilitySvcDestroy()
        }

        override fun onRemoteEnabled() {
            mBridge?.onRemoteEnabled()
        }

        override fun onRemoteMessage(msg: Message) {
            mBridge?.onRemoteMessage(msg)
        }

        override fun onRemoteDisabled() {
            mBridge?.onRemoteDisabled()
        }

        override fun onComplete(provider: AdProvider, success: Boolean, message: String?) {
            if (mOnlineMode) return
            mOnlineMode = success
            mOfflineReason = message
            mManager.startScript()
        }

        override fun onReady(config: ScriptTileService.TileConfig) {
            mBridge?.onTileReady(config)
        }

        override fun onClick(config: ScriptTileService.TileConfig) {
            mBridge?.onTileClick(config)
        }
    }

    companion object {
        const val ACTION_ADD_LIBRARY = "com.xero.ca.ADD_LIBRARY"
        const val ACTION_EDIT_COMMAND = "com.xero.ca.EDIT_COMMAND"
        const val ACTION_START_ON_BOOT = "com.xero.ca.START_ON_BOOT"
        const val ACTION_START_FROM_BACKGROUND = "com.xero.ca.ACTION_START_FROM_BACKGROUND"
        const val ACTION_START_FROM_SHORTCUT = "com.xero.ca.ACTION_START_FROM_SHORTCUT"
        const val ACTION_START_FROM_QS_TILE = "com.xero.ca.ACTION_START_FROM_QS_TILE"
        const val ACTION_SCRIPT_ACTION = "com.xero.ca.ACTION_SCRIPT_ACTION"
        const val ACTION_URI_ACTION = "com.xero.ca.ACTION_URI_ACTION"
        const val ACTION_DEBUG_EXEC = "com.xero.ca.DEBUG_EXEC"

        @JvmStatic
        fun getInstance(): ScriptInterface? =
            if (ScriptManager.hasInstance()) ScriptManager.getInstance().getScriptInterface() else null

        @JvmStatic
        fun hasBridge(): Boolean = getInstance()?.mBridge != null

        @JvmStatic
        fun callIntent(ctx: Context, intent: Intent) {
            val instance = getInstance()
            if (instance != null && instance.mBridge != null) {
                Log.d("CA", "Pass intent to script: $intent")
                instance.mBridge?.onNewIntent(intent)
            } else {
                val showSplash = !Preference.getInstance(ctx).getHideSplash()
                val serviceIntent = Intent(ctx, ScriptService::class.java)
                serviceIntent.putExtra(Intent.EXTRA_INTENT, intent)
                Log.d("CA", "Launch service to process intent: $intent")
                Log.d("CA", "Source context: $ctx")
                if (ctx is Activity && showSplash) {
                    serviceIntent.action = ScriptService.ACTION_PREPARE
                    ctx.startActivity(
                        Intent(ctx, SplashActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                } else {
                    serviceIntent.action = ScriptService.ACTION_RUN
                }
                ContextCompat.startForegroundService(ctx, serviceIntent)
            }
        }

        @JvmStatic
        fun onSplashActivityCreate(activity: SplashActivity): Boolean {
            val instance = getInstance() ?: return false
            instance.mBindActivity = activity
            return true
        }

        @JvmStatic
        fun onSplashActivityDestroy(activity: SplashActivity) {
            getInstance()?.mBindActivity = null
        }

        @JvmStatic
        fun requestExit() {
            val instance = getInstance() ?: return
            instance.mBridge?.onExitRequested()
            // 脚本的 unload/quit 是异步的；兜底保证服务与落地页一定退出。
            Handler(Looper.getMainLooper()).postDelayed({
                instance.quit()
            }, 600)
        }

        @JvmStatic
        fun onLandingActivityCreate(activity: LandingActivity) {
            getInstance()?.mBindLandingActivity = activity
        }

        @JvmStatic
        fun onLandingActivityDestroy(activity: LandingActivity) {
            getInstance()?.mBindLandingActivity = null
        }

        @JvmStatic
        fun onLandingActivityReady(activity: LandingActivity) {
            getInstance()?.mBridge?.onLandingActivityReady(activity)
        }

        /** 公平内存回调：TRIM 清 CA 缓存，KILL 先保存现场；最多等脚本线程 1.5 秒。 */
        /** CA 在用户同意隐私政策后调用；未同意前不初始化采集/广告 SDK。 */
        @JvmStatic
        fun initPrivacySdks() {
            val context = getInstance()?.mContext ?: return
            XApplication.initPrivacySdks(context.applicationContext)
        }

        /** 协议更新或恢复默认数据时调用，清掉原生同意标记。 */
        @JvmStatic
        fun clearPrivacyConsent() {
            val context = getInstance()?.mContext ?: return
            XApplication.clearPrivacyConsent(context.applicationContext)
        }

        @JvmStatic
        fun isSecurePasteSystemAvailable(): Boolean {
            val context = getInstance()?.mContext ?: return false
            return SecurePaste.isSystemSupported(context)
        }

        /** 返回系统安全粘贴控件；系统不支持时返回 null。 */
        @JvmStatic
        fun newSecurePasteView(callback: Function?): android.view.View? {
            val context = getInstance()?.mContext ?: return null
            return SecurePaste.create(context) { text ->
                try {
                    val cx = RhinoContext.enter()
                    try {
                        callback?.call(
                            cx,
                            ScriptableObject.getTopLevelScope(callback),
                            callback,
                            arrayOf<Any>(text)
                        )
                    } finally {
                        RhinoContext.exit()
                    }
                } catch (t: Throwable) {
                    Log.w("SecurePaste", "callback failed", t)
                }
            }
        }

        @JvmStatic
        fun onFairMemory(trim: Boolean): String {
            val instance = getInstance() ?: return "no script"
            val handler = ScriptManager.getInstance().getHandler() ?: return "no loop"
            if (Looper.myLooper() == handler.looper) {
                instance.mBridge?.onFairMemory(trim)
                return if (trim) "trimmed" else "saved"
            }
            val latch = CountDownLatch(1)
            val posted = handler.post {
                try {
                    instance.mBridge?.onFairMemory(trim)
                } catch (t: Throwable) {
                    Log.w("FairMemory", "CA fair-memory hook failed", t)
                } finally {
                    latch.countDown()
                }
            }
            if (!posted) return "no handler"
            return if (latch.await(1500, TimeUnit.MILLISECONDS)) {
                if (trim) "trimmed" else "saved"
            } else {
                "timeout"
            }
        }

        @JvmStatic
        fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
            getInstance()?.mBridge?.onActivityResult(requestCode, resultCode, data)
        }

        @JvmStatic
        fun onBeginPermissionRequest(activity: PermissionRequestActivity) {
            getInstance()?.mBridge?.onBeginPermissionRequest(activity)
        }

        @JvmStatic
        fun onBeginForegroundTask(activity: ForegroundTaskActivity, intent: Intent?) {
            getInstance()?.mBridge?.onBeginForegroundTask(activity, intent)
        }

        @JvmStatic
        fun applyIntent(intent: Intent): Boolean {
            val instance = getInstance() ?: return true
            return instance.mBridge?.applyIntent(intent) ?: true
        }

        @JvmStatic
        fun notifyKeyEvent(event: KeyEvent) {
            getInstance()?.mBridge?.onKeyEvent(event)
        }
    }
}
