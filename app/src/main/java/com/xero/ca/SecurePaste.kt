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

    fun isSystemSupported(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 36) return false
        return try {
            SecurityPasteView(context).securityWidgetAvailable()
        } catch (t: Throwable) {
            Log.w(TAG, "unable to check SecurityPasteView", t)
            false
        }
    }

    fun create(context: Context, onPaste: (String) -> Unit): View? {
        if (Build.VERSION.SDK_INT < 23) return null
        if (Build.VERSION.SDK_INT >= 36) {
            try {
                createSecure(context, onPaste)?.let { return it }
            } catch (t: Throwable) {
                Log.w(TAG, "SecurityPasteView unavailable", t)
            }
            // 36+ 非厂商系统没有安全控件；不要用普通按钮冒充安全粘贴。
            Log.d(TAG, "secure widget unavailable; no fallback on API 36+")
            return null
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
        // 统一成 CA 的绿色粘贴按钮风格，避免 36+ 系统控件与回退样式差异过大。
        try {
            view.setBgColor(0xFF4CAF50.toInt())
            view.setFontColor(0xFFFFFFFF.toInt())
            view.setIconColor(0xFFFFFFFF.toInt())
            view.setBorderRadius(0)
            view.setFontSize(dp(context, 15))
            view.setTextType(0)
            view.setIconTextVisible(false, true)
            view.setFeedback(80)
        } catch (t: Throwable) {
            Log.w(TAG, "unable to style SecurityPasteView", t)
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
            minimumWidth = dp(context, 56)
            setPadding(dp(context, 12), dp(context, 8), dp(context, 12), dp(context, 8))
            val bg = android.graphics.drawable.GradientDrawable()
            bg.setColor(0xFF4CAF50.toInt())
            bg.cornerRadius = 0f
            background = bg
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
