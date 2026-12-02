package com.xero.ca

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle

class UriActionActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val intent = intent
        if (intent == null) {
            finish()
            return
        }
        val path = intent.data?.path.orEmpty()
        if (!isSensitive(path)) {
            forward(intent)
            finish()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("外部调用")
            .setMessage("有应用请求命令助手执行：\n$path\n\n确认继续？")
            .setCancelable(false)
            .setPositiveButton("继续") { _, _ ->
                forward(intent)
                finish()
            }
            .setNegativeButton("取消") { _, _ -> finish() }
            .setOnCancelListener { finish() }
            .show()
    }

    /** 这些路径会改变登录/授权/命令输入状态，外部来源必须二次确认。 */
    private fun isSensitive(path: String): Boolean =
        path == "/command/edit" ||
            path == "/feedback/authorize" ||
            path.startsWith("/user/")

    private fun forward(intent: Intent) {
        val target = Intent(ScriptInterface.ACTION_URI_ACTION)
        target.setDataAndType(intent.data, intent.type)
        target.putExtras(intent)
        ScriptInterface.callIntent(this, target)
    }
}
