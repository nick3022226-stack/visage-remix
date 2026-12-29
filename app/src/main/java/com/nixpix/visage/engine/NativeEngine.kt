package com.nixpix.visage.engine

/**
 * JNI surface for the Visage native engine. All inference happens in libvisage_llm.so
 * using llama.cpp + libmtmd on the device CPU. No network calls are made here.
 */
object NativeEngine {
    init {
        System.loadLibrary("visage_llm")
        System.loadLibrary("visage_chatterbox")
    }

    external fun nativeInit(verbose: Boolean): Boolean
    external fun nativeSystemInfo(): String

    external fun nativeLoadText(modelPath: String, nCtx: Int, nThreads: Int): String
    external fun nativeResetChat(systemPrompt: String): String
    external fun nativeStartUser(prompt: String, maxTokens: Int): String
    external fun nativeNextToken(): String?
    external fun nativeCancelText()
    external fun nativeUnloadText()

    external fun nativeLoadVision(modelPath: String, mmprojPath: String, nCtx: Int, nThreads: Int): String
    external fun nativeStartVision(rgb: ByteArray, width: Int, height: Int, prompt: String, maxTokens: Int): String
    external fun nativeNextVisionToken(): String?
    external fun nativeCancelVision()
    external fun nativeUnloadVision()

    external fun nativeLoadTts(codecPath: String, backbonePath: String, nThreads: Int): String
    external fun nativeSynthesizeTts(text: String, referenceAudioPath: String, referenceText: String): FloatArray?
    external fun nativeTtsSampleRate(): Int
    external fun nativeTtsLastError(): String
    external fun nativeUnloadTts()
}
