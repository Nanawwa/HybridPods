package com.nanawwa.hybridpods.artwork.ui

import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource

@Composable
internal fun rememberArtworkPainter(path: String?, fallback: Int, sampleSize: Int = 1): Painter =
    // fallback is part of the key: the same path with a different bundled image must
    // produce a different painter, otherwise switching models keeps the old placeholder.
    remember(path, sampleSize, fallback) {
        path?.let {
            runCatching {
                val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                BitmapFactory.decodeFile(it, options)?.let { image -> BitmapPainter(image.asImageBitmap()) }
            }.getOrNull()
        }
    } ?: painterResource(fallback)
