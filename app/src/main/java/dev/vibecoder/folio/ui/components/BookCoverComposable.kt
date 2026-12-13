package dev.vibecoder.folio.ui.components

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.vibecoder.folio.core.domain.FolioCustomSwatches
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

object OfflineBitmapCache {
    private val cache = object : LruCache<String, ImageBitmap>(48) {}
    private val _generation = MutableStateFlow(0)
    val generation: StateFlow<Int> = _generation.asStateFlow()

    fun clear() {
        cache.evictAll()
        _generation.update { it + 1 }
    }

    fun evictBook(bookId: String) {
        val snapshot = cache.snapshot()
        var removed = false
        for (key in snapshot.keys) {
            if (key.contains(bookId)) {
                cache.remove(key)
                removed = true
            }
        }
        if (removed) {
            _generation.update { it + 1 }
        }
    }

    private const val MAX_DECODED_DIMENSION_PX = 2048

    fun getCached(path: String?): ImageBitmap? {
        if (path.isNullOrBlank()) return null
        return cache.get(path)
    }

    suspend fun load(path: String?): ImageBitmap? {
        if (path.isNullOrBlank()) return null
        cache.get(path)?.let { return it }
        return withContext(Dispatchers.IO) {
            cache.get(path)?.let { return@withContext it }
            val file = File(path)
            if (!file.exists()) return@withContext null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            var sampleSize = 1
            if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                var maxDim = maxOf(bounds.outWidth, bounds.outHeight)
                while (maxDim / (sampleSize * 2) >= MAX_DECODED_DIMENSION_PX) {
                    sampleSize *= 2
                }
            }
            val opts = BitmapFactory.Options().apply {
                inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888
                inSampleSize = sampleSize
            }
            val bmp = BitmapFactory.decodeFile(file.absolutePath, opts)?.asImageBitmap()
            if (bmp != null) {
                cache.put(path, bmp)
            }
            bmp
        }
    }
}

@Composable
fun rememberOfflineBitmap(path: String?): ImageBitmap? {
    val generation by OfflineBitmapCache.generation.collectAsState()
    var bitmap by remember(path, generation) {
        mutableStateOf(OfflineBitmapCache.getCached(path))
    }
    LaunchedEffect(path, generation) {
        if (bitmap == null && !path.isNullOrBlank()) {
            bitmap = OfflineBitmapCache.load(path)
        }
    }
    return bitmap
}

@Composable
fun BookCoverImage(
    coverPath: String?,
    title: String,
    author: String,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 8.dp,
    compact: Boolean = false,
) {
    val shape = RoundedCornerShape(cornerRadius)
    val bitmap = rememberOfflineBitmap(coverPath)

    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = title,
            contentScale = ContentScale.Crop,
            modifier = modifier.clip(shape),
        )
    } else {
        val colorIndex = abs(title.hashCode()) % FolioCustomSwatches.placeholderCoverColors.size
        val bgColor = Color(FolioCustomSwatches.placeholderCoverColors[colorIndex])
        val fgColor = if (bgColor.luminance() > 0.55f) Color(0xFF13192E) else Color.White

        Box(
            modifier = modifier
                .clip(shape)
                .background(
                    Brush.verticalGradient(
                        listOf(bgColor, bgColor.copy(alpha = 0.82f)),
                    ),
                )
                .padding(if (compact) 4.dp else 10.dp),
        ) {
            if (compact) {
                Text(
                    text = title.take(2).uppercase(),
                    color = fgColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.Center),
                )
            } else {
                Column(
                    verticalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Text(
                        text = author.ifBlank { "Folio" },
                        color = fgColor.copy(alpha = 0.85f),
                        fontSize = 10.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = title,
                        color = fgColor,
                        fontSize = 12.sp,
                        lineHeight = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
fun BlurredBookBackdrop(
    coverPath: String?,
    title: String,
    modifier: Modifier = Modifier,
) {
    val bitmap = rememberOfflineBitmap(coverPath)
    Box(modifier = modifier) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .blur(40.dp),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x4713192E)),
            )
        } else {
            val colorIndex = abs(title.hashCode()) % FolioCustomSwatches.placeholderCoverColors.size
            val tint = Color(FolioCustomSwatches.placeholderCoverColors[colorIndex])
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color(0xFF1D2646),
                                tint.copy(alpha = 0.65f),
                                Color(0xFF13192E),
                            ),
                        ),
                    ),
            )
        }
    }
}
