package com.xero.ca

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Parcel
import android.os.RemoteException
import android.util.Log
import androidx.core.content.ContextCompat
import java.io.File

/**
 * ITGSA 公平运行内存机制（Fair Memory）客户端适配。
 *
 * 系统通过 itgsa.intent.action.TRIM / KILL 广播通知应用释放内存或保存现场，
 * 应用需要在 3 秒内通过广播里的 Binder 回调返回处理结果。
 */
@Suppress("SameParameterValue")
object FairMemoryAdapter {
    private const val TAG = "FairMemory"
    private const val ACTION_TRIM = "itgsa.intent.action.TRIM"
    private const val ACTION_KILL = "itgsa.intent.action.KILL"
    private const val TRANSACTION_EXCEPTION_REPLY = IBinder.FIRST_CALL_TRANSACTION
    private const val RESULT_OK = 0
    private const val RESULT_FAILED = 1

    interface Listener {
        /** TRIM 时执行；返回给系统的说明。 */
        fun onTrimMemory(): String

        /** KILL 时先保存现场；返回给系统的说明。 */
        fun onKillMemory(): String
    }

    private var initialized = false
    private var listener: Listener? = null
    private var handler: Handler? = null
    private var receiver: BroadcastReceiver? = null
    private var remote: IBinder? = null

    fun setListener(listener: Listener?) {
        this.listener = listener
    }

    fun initialize(context: Context) {
        if (initialized) return
        // XApplication 也会在 :gdt 等子进程创建；只在主进程注册，避免重复接收。
        if (currentProcessName(context) != context.packageName) return
        initialized = true

        val thread = HandlerThread(TAG).apply { start() }
        handler = Handler(thread.looper)
        val appContext = context.applicationContext

        val r = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent == null) return
                Log.d(TAG, "Fair memory broadcast: ${intent.action}")
                when (intent.action) {
                    ACTION_TRIM -> handleNotification(intent, kill = false)
                    ACTION_KILL -> handleNotification(intent, kill = true)
                }
            }
        }
        receiver = r

        val filter = IntentFilter().apply {
            addAction(ACTION_TRIM)
            addAction(ACTION_KILL)
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appContext.registerReceiver(r, filter, null, handler, Context.RECEIVER_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                ContextCompat.registerReceiver(
                    appContext,
                    r,
                    filter,
                    null,
                    handler,
                    ContextCompat.RECEIVER_NOT_EXPORTED
                )
            }
            Log.d(TAG, "Fair memory receiver registered")
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to register fair memory receiver", t)
        }
    }

    private fun currentProcessName(context: Context): String? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                Application.getProcessName()
            } else {
                File("/proc/self/cmdline").readText().trim('\u0000')
            }
        } catch (t: Throwable) {
            context.packageName
        }
    }

    private fun handleNotification(intent: Intent, kill: Boolean) {
        try {
            val data = intent.extras ?: return
            val common = data.getBundle("common") ?: debugCommon(data) ?: return
            val notifyType = common.getInt("notifyType")
            val notifyId = common.getInt("notifyId")
            val reason = common.getString("reason").orEmpty()
            val action = common.getString("action").orEmpty()
            val callback = common.getBinder("callback")
            val extra = data.getBundle("extra")

            val pss = extra?.getInt("pss", -1) ?: -1
            val pssLimit = extra?.getInt("pssLimit", -1) ?: -1
            val heapSize = extra?.getInt("heapSize", -1) ?: -1
            val heapCapacity = extra?.getInt("heapCapacity", -1) ?: -1
            Log.w(
                TAG,
                "notify type=$notifyType id=$notifyId action=$action reason=$reason " +
                    "pss=$pss/$pssLimit heap=$heapSize/$heapCapacity kill=$kill"
            )

            // 真正把 TRIM/KILL 交给 XApplication 注册的 listener；
            // 之前只注册 receiver 没调用 listener，CA 的 onFairMemory 永远收不到。
            val message = try {
                if (kill) {
                    listener?.onKillMemory() ?: "no scene to save"
                } else {
                    listener?.onTrimMemory() ?: run {
                        releaseTransientMemory()
                        "trimmed"
                    }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Fair memory listener failed", t)
                if (kill) "save failed" else "trim failed"
            }

            Log.d(TAG, "Fair memory handled: $message")
            if (callback != null) {
                reply(callback, notifyType, notifyId, RESULT_OK, message)
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Fair memory notification failed", t)
        }
    }

    /** 仅调试包：允许 adb 发扁平 extras 触发链路；正式包不认。 */
    private fun debugCommon(data: Bundle): Bundle? {
        if (!BuildConfig.DEBUG) return null
        if (!data.containsKey("notifyType") && !data.containsKey("notifyId")) return null
        return Bundle().apply {
            putInt("notifyType", data.getInt("notifyType", 0))
            putInt("notifyId", data.getInt("notifyId", 0))
            putString("action", data.getString("action"))
            putString("reason", data.getString("reason"))
        }
    }

    private fun releaseTransientMemory() {
        try {
            // 触发一次显式 GC 只作为厂商内存预警下的最后手段；
            // CA 的图片/WebView 缓存由 CA 自己持有，这里不强行清空。
            System.gc()
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to release transient memory", t)
        }
    }

    private fun reply(binder: IBinder, notifyType: Int, notifyId: Int, result: Int, message: String) {
        synchronized(this) {
            try {
                if (remote == null) {
                    remote = binder
                    remote?.linkToDeath({
                        synchronized(this) { remote = null }
                    }, 0)
                }
            } catch (e: RemoteException) {
                remote = null
                Log.w(TAG, "Unable to link fair memory callback", e)
                return
            }
        }

        val target = remote ?: return
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInt(notifyType)
            data.writeInt(notifyId)
            data.writeInt(result)
            val extra = Bundle().apply { putString("reply", message) }
            data.writeBundle(extra)
            target.transact(TRANSACTION_EXCEPTION_REPLY, data, reply, IBinder.FLAG_ONEWAY)
            reply.readException()
            Log.d(TAG, "Fair memory reply type=$notifyType id=$notifyId result=$result")
        } catch (t: Throwable) {
            Log.w(TAG, "Fair memory reply failed", t)
        } finally {
            reply.recycle()
            data.recycle()
        }
    }
}
