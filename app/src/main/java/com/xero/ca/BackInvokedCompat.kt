package com.xero.ca

import android.app.Activity
import android.os.Build
import android.view.View
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.annotation.RequiresApi

/**
 * API 33 返回回调隔离层。
 *
 * 旧系统没有 android.window.OnBackInvokedCallback；如果 Activity 字段直接
 * 声明这个类型，Rhino 反射 Activity 时会触发 NoClassDefFoundError。
 * 这里把 API 33 类型全部收进独立类，旧系统不加载。
 */
object BackInvokedCompat {
    fun isSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    @RequiresApi(33)
    fun register(activity: Activity, onBack: () -> Unit): Any {
        val callback = OnBackInvokedCallback { onBack() }
        activity.onBackInvokedDispatcher.registerOnBackInvokedCallback(
            OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback
        )
        return callback
    }

    @RequiresApi(33)
    fun unregister(activity: Activity, token: Any?) {
        val callback = token as? OnBackInvokedCallback ?: return
        activity.onBackInvokedDispatcher.unregisterOnBackInvokedCallback(callback)
    }

    @RequiresApi(33)
    fun registerView(view: View, onBack: () -> Unit): Any? {
        val dispatcher = view.findOnBackInvokedDispatcher() ?: return null
        val callback = OnBackInvokedCallback { onBack() }
        dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback)
        return callback
    }
}
