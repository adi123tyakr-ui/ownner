package com.jarvisx.ai

fun interface TokenCallback { fun onToken(piece: String): Boolean }

/** JNI bridge to llama.cpp (app/src/main/cpp). All calls are serialised natively. */
object LlamaNative {
    val available: Boolean = try { System.loadLibrary("jarvis_llm"); true } catch (e: UnsatisfiedLinkError) { false }
    external fun load(path: String, ctx: Int, threads: Int, temp: Float, maxTokens: Int): String
    external fun unload()
    external fun describe(): String
    external fun stop()
    external fun chat(roles: Array<String>, contents: Array<String>, cb: TokenCallback): String
}
