package com.aleix.tvfornas.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.random.Random

private val skies = listOf(
    Color(0xFFEA9763), Color(0xFF52C2C0), Color(0xFF7D9CE9),
    Color(0xFFD885AE), Color(0xFFCBB274), Color(0xFF9E92E8)
)

// A deterministic cover while artwork is loading, unavailable or hidden.
// All paths and brushes are cached at the actual display size.
@Composable
fun LibraryArtwork(title: String, modifier: Modifier, wide: Boolean = false, showTitle: Boolean = true) {
    Box(modifier.drawWithCache {
        val seed = title.hashCode()
        val random = Random(seed)
        val tint = skies[seed.mod(skies.size)]
        val night = Color(0xFF0D1525)
        val sky = Brush.verticalGradient(0f to night, 0.57f to tint, 1f to night)
        val sun = Offset(size.width * (if (wide) 0.74f else 0.3f + random.nextFloat() * 0.4f),
            size.height * 0.35f)
        val radius = size.minDimension * 0.19f
        val halo = Brush.radialGradient(listOf(Color(0x80FFF1CB), Color.Transparent), sun, radius * 2.2f)
        val hills = List(3) { layer ->
            Path().apply {
                moveTo(0f, size.height)
                val steps = if (wide) 30 else 7
                for (i in 0..steps) {
                    val y = 0.39f + layer * 0.105f + random.nextFloat() * 0.16f
                    lineTo(size.width * i / steps, size.height * y)
                }
                lineTo(size.width, size.height)
                close()
            }
        }
        onDrawBehind {
            drawRect(sky)
            drawRect(halo)
            drawCircle(Color(0xDEFFF5D8), radius, sun)
            hills.forEachIndexed { i, path -> drawPath(path, night.copy(alpha = 0.4f + i * 0.25f)) }
        }
    }, contentAlignment = Alignment.Center) {
        if (showTitle) Text(
            title.substringBefore(" (").take(40), Modifier.fillMaxWidth().align(Alignment.BottomCenter).padding(start = 6.dp, end = 6.dp, bottom = 32.dp),
            color = Color.White, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center,
            fontSize = 14.sp, lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis
        )
    }
}
