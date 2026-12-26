package io.github.aedev.flow.utils

import android.graphics.ColorSpace
import coil3.request.ImageRequest
import coil3.request.colorSpace

/**
 * Decodes in sRGB: a colour profile Android can't map leaves a bitmap with no colour space, which Palette
 * can't scale. The extra keeps out a display decode, as Coil's memory cache key ignores the colour space.
 */
fun ImageRequest.Builder.decodeInSrgb(): ImageRequest.Builder =
    colorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
        .memoryCacheKeyExtra(COLOR_SPACE_KEY, SRGB)

private const val COLOR_SPACE_KEY = "colorSpace"
private const val SRGB = "srgb"
