package com.xero.ca

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.TextView
import androidx.annotation.RequiresApi
import com.os.widget.SecurityPasteView

/**
 * ITGSA 安全粘贴控件的可选封装。
 *
 * API 36+ 且厂商系统支持时使用 SecurityPasteView；
 * 23～35 使用普通“粘贴”按钮，由 CA 进程读取系统剪贴板后回填输入框。
 */
object SecurePaste {
    private const val TAG = "SecurePaste"

    fun create(context: Context, onPaste: (String) -> Unit): View? {
        if (Build.VERSION.SDK_INT < 23) return null
        if (Build.VERSION.SDK_INT >= 36) {
            try {
                createSecure(context, onPaste)?.let { return it }
            } catch (t: Throwable) {
                Log.w(TAG, "SecurityPasteView unavailable", t)
            }
        }
        return createFallback(context, onPaste)
    }

    @RequiresApi(36)
    private fun createSecure(context: Context, onPaste: (String) -> Unit): View? {
        val view = SecurityPasteView(context)
        if (!view.securityWidgetAvailable()) {
            Log.d(TAG, "secure widget unavailable; using fallback")
            return null
        }
        view.addCallback(object : SecurityPasteView.PasteCallback {
            override fun onPaste(clipData: ClipData?) {
                val text = clipData?.takeIf { it.itemCount > 0 }
                    ?.getItemAt(0)?.text?.toString()
                    ?: return
                Handler(Looper.getMainLooper()).post { onPaste(text) }
            }

            override fun onRestrict(reason: String?) {
                Log.w(TAG, "secure paste restricted: $reason")
            }
        })
        return view
    }

    private fun createFallback(context: Context, onPaste: (String) -> Unit): View {
        val view = TextView(context).apply {
            text = "粘贴"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(0xFFFFFFFF.toInt())
            setBackgroundColor(0xFF4CAF50.toInt())
            setPadding(dp(context, 10), dp(context, 8), dp(context, 10), dp(context, 8))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                val clip = cm?.primaryClip
                val text = clip?.takeIf { it.itemCount > 0 }
                    ?.getItemAt(0)?.coerceToText(context)?.toString()
                if (text.isNullOrEmpty()) {
                    Log.d(TAG, "fallback paste: clipboard empty")
                } else {
                    Log.d(TAG, "fallback paste: ${text.length} chars")
                    onPaste(text)
                }
            }
        }
        Log.d(TAG, "using fallback paste button")
        return view
    }

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density + 0.5f).toInt()
}
