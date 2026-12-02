package com.xero.ca

import android.content.Context
import android.os.Binder
import android.os.Process
import android.util.Log

/**
 * GameBridgeService 的调用方校验。
 *
 * 适配器运行在游戏进程里，不能用签名权限（游戏不会持有命令助手签名），
 * 所以按 UID 解析包名，只允许已知 Minecraft 系包名或同 UID 绑定。
 * 这挡不住“安装了同名包名的恶意应用”，但能挡掉普通第三方 App 的随意绑定。
 */
object GameBridgeAuth {
    private const val TAG = "GameBridge"

    private val EXACT_PACKAGES = setOf(
        "com.mojang.minecraftpe",
        "com.netease.x19",
        "com.netease.mc",
        "com.netease.mctest",
        "com.tencent.tmgp.wdsj666",
        "com.zhekasmirnov.innercore",
        "com.netease.mc.aligames",
        "com.netease.mc.bili",
        "com.netease.mc.baidu",
        "com.netease.mc.m4399",
        "com.netease.mc.wdsj.yyxx.yyh",
        "com.netease.mc.qihoo",
        "com.netease.mc.mi",
        "com.netease.mc.huawei",
        "com.netease.mc.vivo",
        "com.netease.mc.nearme.gamecenter",
        "com.netease.mc.lenovo",
        "com.netease.mc.coolpad",
        "com.netease.mc.am",
        "com.netease.wdsj.yyxx.mzw",
        "com.netease.wdsj.yyxx.downjoy",
        "com.netease.wdsj.yyxx.sougou",
    )

    fun isTrustedCaller(context: Context): Boolean {
        val uid = Binder.getCallingUid()
        if (uid == Process.myUid()) return true
        val packages = try {
            context.packageManager.getPackagesForUid(uid)
        } catch (t: Throwable) {
            Log.w(TAG, "getPackagesForUid failed", t)
            null
        }
        if (packages.isNullOrEmpty()) {
            Log.w(TAG, "rejected bind from unknown uid=$uid")
            return false
        }
        val trusted = packages.any { isTrustedPackage(it) }
        if (!trusted) {
            Log.w(TAG, "rejected bind from uid=$uid packages=${packages.joinToString()}")
        }
        return trusted
    }

    private fun isTrustedPackage(name: String): Boolean =
        name in EXACT_PACKAGES ||
            name.startsWith("com.netease.mc.") ||
            name.startsWith("com.netease.wdsj.")
}
