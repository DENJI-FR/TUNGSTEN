package com.phonepulse.monitor.data.collector

import android.content.Context
import android.hardware.display.DisplayManager
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.Display
import android.view.WindowManager
import com.phonepulse.monitor.data.model.DisplayGpuStats
import kotlin.math.roundToInt

class DisplayGpuCollector(context: Context) {

    private val appContext = context.applicationContext
    private val displayManager =
        appContext.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
    private val windowManager =
        appContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val powerManager =
        appContext.getSystemService(Context.POWER_SERVICE) as PowerManager

    private var cachedGpuInfo: Triple<String, String, String>? = null

    fun collect(): DisplayGpuStats {
        if (cachedGpuInfo == null) {
            cachedGpuInfo = probeGpuInfo()
        }
        val (renderer, vendor, version) = cachedGpuInfo!!

        val display = displayManager.getDisplay(Display.DEFAULT_DISPLAY)
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        display?.getRealMetrics(metrics)

        val widthPx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            windowManager.maximumWindowMetrics.bounds.width()
        } else {
            metrics.widthPixels
        }
        val heightPx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            windowManager.maximumWindowMetrics.bounds.height()
        } else {
            metrics.heightPixels
        }

        val density = metrics.density.takeIf { it > 0f } ?: 1f
        val widthDp = (widthPx / density).roundToInt()
        val heightDp = (heightPx / density).roundToInt()

        val refreshRate = display?.refreshRate ?: 60f
        val supportedRates = display?.supportedModes
            ?.map { it.refreshRate }
            ?.distinct()
            ?.sorted()
            ?: listOf(refreshRate)

        val hdrTypes = mutableListOf<String>()
        if (display != null) {
            val caps = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                display.mode?.supportedHdrTypes?.toList().orEmpty()
            } else {
                @Suppress("DEPRECATION")
                display.hdrCapabilities?.supportedHdrTypes?.toList().orEmpty()
            }
            caps.forEach { type ->
                hdrTypes += when (type) {
                    Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION -> "Dolby Vision"
                    Display.HdrCapabilities.HDR_TYPE_HDR10 -> "HDR10"
                    Display.HdrCapabilities.HDR_TYPE_HLG -> "HLG"
                    Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS -> "HDR10+"
                    else -> "HDR ($type)"
                }
            }
        }

        val isWideColor = display?.isWideColorGamut == true

        val brightnessPct = try {
            val raw = Settings.System.getInt(
                appContext.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS
            )
            ((raw / 255f) * 100f).roundToInt().coerceIn(0, 100)
        } catch (_: Throwable) {
            null
        }

        return DisplayGpuStats(
            widthPx = widthPx,
            heightPx = heightPx,
            widthDp = widthDp,
            heightDp = heightDp,
            densityDpi = metrics.densityDpi,
            densityScale = density,
            refreshRateHz = refreshRate,
            supportedRefreshRatesHz = supportedRates,
            isHdrSupported = hdrTypes.isNotEmpty(),
            hdrTypes = hdrTypes.distinct(),
            isWideColorGamut = isWideColor,
            brightnessPercent = brightnessPct,
            isScreenInteractive = powerManager.isInteractive,
            gpuRenderer = renderer,
            gpuVendor = vendor,
            gpuVersion = version
        )
    }

    private fun probeGpuInfo(): Triple<String, String, String> {
        return try {
            val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (display == EGL14.EGL_NO_DISPLAY) {
                return Triple("Unavailable", "Unavailable", "Unavailable")
            }
            val version = IntArray(2)
            if (!EGL14.eglInitialize(display, version, 0, version, 1)) {
                return Triple("Unavailable", "Unavailable", "Unavailable")
            }
            val configAttribs = intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            EGL14.eglChooseConfig(display, configAttribs, 0, configs, 0, 1, numConfigs, 0)
            val config = configs[0] ?: run {
                EGL14.eglTerminate(display)
                return Triple("Unavailable", "Unavailable", "Unavailable")
            }

            val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
            val context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
            val surfAttribs = intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE)
            val surface = EGL14.eglCreatePbufferSurface(display, config, surfAttribs, 0)

            EGL14.eglMakeCurrent(display, surface, surface, context)
            val renderer = GLES20.glGetString(GLES20.GL_RENDERER) ?: "Unknown"
            val vendor = GLES20.glGetString(GLES20.GL_VENDOR) ?: "Unknown"
            val glVersion = GLES20.glGetString(GLES20.GL_VERSION) ?: "Unknown"

            EGL14.eglMakeCurrent(
                display,
                EGL14.EGL_NO_SURFACE,
                EGL14.EGL_NO_SURFACE,
                EGL14.EGL_NO_CONTEXT
            )
            EGL14.eglDestroySurface(display, surface)
            EGL14.eglDestroyContext(display, context)
            EGL14.eglTerminate(display)

            Triple(renderer, vendor, glVersion)
        } catch (_: Throwable) {
            Triple("Unavailable", "Unavailable", "Unavailable")
        }
    }
}
