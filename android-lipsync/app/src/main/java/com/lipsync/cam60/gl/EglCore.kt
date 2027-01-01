package com.lipsync.cam60.gl

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.view.Surface

/**
 * Minimal, leak-free EGL14 wrapper requesting OpenGL ES 3.x (Mali-G57 MC2 supports ES 3.2)
 * with clean fallback to ES 2.0 and EGL_RECORDABLE_ANDROID flag for MediaCodec surfaces.
 */
class EglCore {
    var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
        private set
    var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
        private set
    private var eglConfig: EGLConfig? = null
    var glVersionMajor: Int = 2
        private set

    init {
        eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        check(eglDisplay !== EGL14.EGL_NO_DISPLAY) { "EGL display unavailable" }
        val version = IntArray(2)
        check(EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) { "EGL init failed" }

        // Try ES 3 recordable first
        var config = chooseConfig(es3 = true, recordable = true)
            ?: chooseConfig(es3 = true, recordable = false)
        if (config != null) {
            val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE)
            val ctx = EGL14.eglCreateContext(eglDisplay, config, EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
            if (ctx !== EGL14.EGL_NO_CONTEXT) {
                eglContext = ctx
                eglConfig = config
                glVersionMajor = 3
            }
        }

        // Fallback to ES 2
        if (eglContext === EGL14.EGL_NO_CONTEXT) {
            config = chooseConfig(es3 = false, recordable = true)
                ?: chooseConfig(es3 = false, recordable = false)
            checkNotNull(config) { "No suitable EGLConfig found" }
            val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
            eglContext = EGL14.eglCreateContext(eglDisplay, config, EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
            check(eglContext !== EGL14.EGL_NO_CONTEXT) { "EGL context creation failed" }
            eglConfig = config
            glVersionMajor = 2
        }
    }

    private fun chooseConfig(es3: Boolean, recordable: Boolean): EGLConfig? {
        val renderable = if (es3) EGLExt.EGL_OPENGL_ES3_BIT_KHR else EGL14.EGL_OPENGL_ES2_BIT
        val attribsList = mutableListOf(
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, renderable
        )
        if (recordable) {
            attribsList += EGL_RECORDABLE_ANDROID
            attribsList += 1
        }
        attribsList += EGL14.EGL_NONE

        val configs = arrayOfNulls<EGLConfig>(1)
        val numConfigs = IntArray(1)
        return if (EGL14.eglChooseConfig(
                eglDisplay,
                attribsList.toIntArray(),
                0,
                configs,
                0,
                configs.size,
                numConfigs,
                0
            ) && numConfigs[0] > 0
        ) {
            configs[0]
        } else {
            null
        }
    }

    fun createWindowSurface(surface: Surface): EGLSurface {
        val attribs = intArrayOf(EGL14.EGL_NONE)
        val eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, eglConfig, surface, attribs, 0)
        check(eglSurface !== EGL14.EGL_NO_SURFACE) { "Failed to create EGL window surface" }
        return eglSurface
    }

    fun createOffscreenSurface(width: Int = 1, height: Int = 1): EGLSurface {
        val attribs = intArrayOf(
            EGL14.EGL_WIDTH, width,
            EGL14.EGL_HEIGHT, height,
            EGL14.EGL_NONE
        )
        return EGL14.eglCreatePbufferSurface(eglDisplay, eglConfig, attribs, 0)
    }

    fun makeCurrent(surface: EGLSurface) {
        EGL14.eglMakeCurrent(eglDisplay, surface, surface, eglContext)
    }

    fun swapBuffers(surface: EGLSurface): Boolean {
        return EGL14.eglSwapBuffers(eglDisplay, surface)
    }

    fun setPresentationTime(surface: EGLSurface, nsecs: Long) {
        EGLExt.eglPresentationTimeANDROID(eglDisplay, surface, nsecs)
    }

    fun querySurfaceSize(surface: EGLSurface): Pair<Int, Int> {
        val w = IntArray(1)
        val h = IntArray(1)
        EGL14.eglQuerySurface(eglDisplay, surface, EGL14.EGL_WIDTH, w, 0)
        EGL14.eglQuerySurface(eglDisplay, surface, EGL14.EGL_HEIGHT, h, 0)
        return w[0] to h[0]
    }

    fun releaseSurface(surface: EGLSurface?) {
        if (surface != null && surface !== EGL14.EGL_NO_SURFACE) {
            EGL14.eglDestroySurface(eglDisplay, surface)
        }
    }

    fun release() {
        if (eglDisplay !== EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (eglContext !== EGL14.EGL_NO_CONTEXT) {
                EGL14.eglDestroyContext(eglDisplay, eglContext)
            }
            EGL14.eglReleaseThread()
            EGL14.eglTerminate(eglDisplay)
        }
        eglDisplay = EGL14.EGL_NO_DISPLAY
        eglContext = EGL14.EGL_NO_CONTEXT
        eglConfig = null
    }

    companion object {
        private const val EGL_RECORDABLE_ANDROID = 0x3142
    }
}
