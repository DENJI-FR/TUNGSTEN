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
import com.phonepulse.monitor.data.model.DisplayGpuStats
import kotlin.math.roundToInt

class DisplayGpuCollector(context: Context) {

    private val appContext = context.applicationContext
    private val displayManager =
        appContext.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
    private val powerManager =
        appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager

    @Volatile
    private var cachedGpuInfo: Triple<String, String, String>? = null

    fun collect(): DisplayGpuStats {
        val gpuInfo = cachedGpuInfo ?: synchronized(this) {
            cachedGpuInfo ?: probeGpuInfo().also { cachedGpuInfo = it }
        }
        val (renderer, vendor, version) = gpuInfo

        val display = try {
            displayManager?.getDisplay(Display.DEFAULT_DISPLAY)
        } catch (_: Throwable) {
            null
        }

        val metrics = DisplayMetrics()
        try {
            if (display != null) {
                @Suppress("DEPRECATION")
                display.getRealMetrics(metrics)
            } else {
                metrics.setTo(appContext.resources.displayMetrics)
            }
        } catch (_: Throwable) {
            metrics.setTo(appContext.resources.displayMetrics)
        }

        val widthPx = metrics.widthPixels.coerceAtLeast(0)
        val heightPx = metrics.heightPixels.coerceAtLeast(0)
        val density = metrics.density.takeIf { it > 0f } ?: 1f
        val widthDp = (widthPx / density).roundToInt()
        val heightDp = (heightPx / density).roundToInt()

        val refreshRate = try {
            display?.refreshRate ?: 60f
        } catch (_: Throwable) {
            60f
        }

        val supportedRates = try {
            display?.supportedModes
                ?.map { it.refreshRate }
                ?.distinct()
                ?.sorted()
                ?: listOf(refreshRate)
        } catch (_: Throwable) {
            listOf(refreshRate)
        }

        val hdrTypes = mutableListOf<String>()
        try {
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
        } catch (_: Throwable) {
        }

        val isWideColor = try {
            display?.isWideColorGamut == true
        } catch (_: Throwable) {
            false
        }

        val brightnessPct = try {
            val raw = Settings.System.getInt(
                appContext.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS
            )
            ((raw / 255f) * 100f).roundToInt().coerceIn(0, 100)
        } catch (_: Throwable) {
            null
        }

        val interactive = try {
            powerManager?.isInteractive ?: true
        } catch (_: Throwable) {
            true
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
            isScreenInteractive = interactive,
            gpuRenderer = renderer,
            gpuVendor = vendor,
            gpuVersion = version
        )
    }

    private fun probeGpuInfo(): Triple<String, String, String> {
        var display = EGL14.EGL_NO_DISPLAY
        var context = EGL14.EGL_NO_CONTEXT
        var surface = EGL14.EGL_NO_SURFACE
        return try {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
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
            if (!EGL14.eglChooseConfig(display, configAttribs, 0, configs, 0, 1, numConfigs, 0) ||
                numConfigs[0] <= 0
            ) {
                return Triple("Unavailable", "Unavailable", "Unavailable")
            }
            val config = configs[0] ?: return Triple("Unavailable", "Unavailable", "Unavailable")

            val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
            context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
            if (context == null || context == EGL14.EGL_NO_CONTEXT) {
                return Triple("Unavailable", "Unavailable", "Unavailable")
            }

            val surfAttribs = intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE)
            surface = EGL14.eglCreatePbufferSurface(display, config, surfAttribs, 0)
            if (surface == null || surface == EGL14.EGL_NO_SURFACE) {
                return Triple("Unavailable", "Unavailable", "Unavailable")
            }

            if (!EGL14.eglMakeCurrent(display, surface, surface, context)) {
                return Triple("Unavailable", "Unavailable", "Unavailable")
            }

            val renderer = GLES20.glGetString(GLES20.GL_RENDERER) ?: "Unknown"
            val vendor = GLES20.glGetString(GLES20.GL_VENDOR) ?: "Unknown"
            val glVersion = GLES20.glGetString(GLES20.GL_VERSION) ?: "Unknown"
            Triple(renderer, vendor, glVersion)
        } catch (_: Throwable) {
            Triple("Unavailable", "Unavailable", "Unavailable")
        } finally {
            try {
                if (display != EGL14.EGL_NO_DISPLAY) {
                    EGL14.eglMakeCurrent(
                        display,
                        EGL14.EGL_NO_SURFACE,
                        EGL14.EGL_NO_SURFACE,
                        EGL14.EGL_NO_CONTEXT
                    )
                    if (surface != null && surface != EGL14.EGL_NO_SURFACE) {
                        EGL14.eglDestroySurface(display, surface)
                    }
                    if (context != null && context != EGL14.EGL_NO_CONTEXT) {
                        EGL14.eglDestroyContext(display, context)
                    }
                    EGL14.eglTerminate(display)
                }
            } catch (_: Throwable) {
            }
        }
    }
}
