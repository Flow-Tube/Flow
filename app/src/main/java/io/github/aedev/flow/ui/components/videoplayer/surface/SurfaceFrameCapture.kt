package io.github.aedev.flow.ui.components.videoplayer.surface

import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

internal const val CAPTURE_OK = 0
internal const val CAPTURE_RETRY = 1
internal const val CAPTURE_UNSUPPORTED = 2

/**
 * Reads the picture on [surface] into [dst], scaled to its size: PixelCopy for a SurfaceView, the
 * texture for a TextureView. [CAPTURE_UNSUPPORTED] means it never will succeed on this surface.
 */
internal suspend fun captureSurface(
    surface: View,
    dst: Bitmap,
    handler: Handler,
): Int =
    suspendCancellableCoroutine { cont ->
        try {
            when {
                surface is TextureView -> {
                    if (surface.isAvailable) {
                        surface.getBitmap(dst)
                        cont.resume(CAPTURE_OK)
                    } else {
                        cont.resume(CAPTURE_RETRY)
                    }
                }

                surface is SurfaceView && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N -> {
                    val holderSurface = surface.holder?.surface
                    if (holderSurface != null && holderSurface.isValid) {
                        PixelCopy.request(
                            surface,
                            dst,
                            { result ->
                                cont.resume(
                                    when (result) {
                                        PixelCopy.SUCCESS -> CAPTURE_OK
                                        PixelCopy.ERROR_SOURCE_INVALID -> CAPTURE_UNSUPPORTED
                                        else -> CAPTURE_RETRY
                                    },
                                )
                            },
                            handler,
                        )
                    } else {
                        cont.resume(CAPTURE_RETRY)
                    }
                }

                else -> {
                    cont.resume(CAPTURE_RETRY)
                }
            }
        } catch (t: Throwable) {
            cont.resume(CAPTURE_RETRY)
        }
    }
