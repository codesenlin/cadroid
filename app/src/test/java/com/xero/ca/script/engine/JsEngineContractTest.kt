package com.xero.ca.script.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class JsEngineContractTest {
    @Test
    fun factoryCreatesFakeEngine() {
        val factory = JsEngineFactory { FakeJsEngine() }
        assertEquals("Fake", factory.create().name)
    }

    @Test
    fun compileAndExecute() {
        val engine = FakeJsEngine()
        val context = engine.enterContext()
        val script = engine.compile(context, "hello()", "test.js", null)
        assertEquals("hello()", engine.execute(context, script, null))
        engine.exitContext()
    }

    @Test
    fun callbackInvocation() {
        val engine = FakeJsEngine()
        val callback: (Array<Any?>) -> Any? = { args -> args.firstOrNull() }
        assertEquals("text", engine.callCallback(callback, arrayOf("text")))
    }

    @Test
    fun undefinedIsEngineOwned() {
        val engine = FakeJsEngine()
        val context = engine.enterContext()
        assertEquals("undefined", engine.undefined(context, null))
        engine.exitContext()
    }

    @Test
    fun wrapAsScriptablePassesValueThrough() {
        val engine = FakeJsEngine()
        val value = Any()
        assertSame(value, engine.wrapAsScriptable(value, null))
    }
}

private class FakeJsEngine : JsEngine {
    override val name: String = "Fake"

    private data class FakeScript(val source: String)

    override fun enterContext(): JsContext = JsContext(Unit)

    override fun exitContext() = Unit

    override fun initScope(context: JsContext, scriptInterface: Any): JsScope =
        JsScope(mutableMapOf("ScriptInterface" to scriptInterface))

    override fun compile(
        context: JsContext,
        source: String,
        sourceName: String?,
        cacheFile: File?,
    ): JsScript = JsScript(FakeScript(source))

    override fun readScriptCache(cacheFile: File, hash: ByteArray?): JsScript? = null

    override fun writeScriptCache(cacheFile: File, hash: ByteArray, script: JsScript) = Unit

    override fun execute(context: JsContext, script: JsScript, scope: Any?): Any =
        (script.impl as FakeScript).source

    override fun callFunction(
        context: JsContext,
        scope: Any?,
        name: String,
        args: Array<Any?>,
    ): Any? = null

    @Suppress("UNCHECKED_CAST")
    override fun call(
        context: JsContext,
        scope: Any?,
        fn: Any?,
        thisObj: Any?,
        args: Array<Any?>,
    ): Any? = (fn as? (Array<Any?>) -> Any?)?.invoke(args)

    @Suppress("UNCHECKED_CAST")
    override fun callCallback(fn: Any?, args: Array<Any?>): Any? =
        (fn as? (Array<Any?>) -> Any?)?.invoke(args)

    override fun undefined(context: JsContext, scope: Any?): Any = "undefined"

    override fun wrapAsScriptable(obj: Any?, scope: Any?): Any? = obj

    override fun readICode(iCode: ByteArray, hash: ByteArray?): JsScript? = null

    override fun writeICode(script: JsScript, hash: ByteArray): ByteArray = ByteArray(0)
}
