package com.example.iconstudio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

data class AdaptiveIconArtifacts(
    val foreground432Png: ByteArray,
    val background432Png: ByteArray,
    val monochrome432Png: ByteArray,
    val legacyDensityPngs: Map<String, ByteArray>,
    val roundDensityPngs: Map<String, ByteArray>
) {
    val primaryPreviewPng: ByteArray
        get() = legacyDensityPngs["xxxhdpi"] ?: legacyDensityPngs.values.first()
}

object IconStudioEngine {

    private val densitySizes = linkedMapOf(
        "mdpi" to 48,
        "hdpi" to 72,
        "xhdpi" to 96,
        "xxhdpi" to 144,
        "xxxhdpi" to 192
    )

    fun decodeSampledBitmap(file: File?, maxDim: Int = 512): Bitmap? {
        if (file == null || !file.exists() || !file.isFile) return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / sample > maxDim * 2 || bounds.outHeight / sample > maxDim * 2) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val raw = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
            scaleDownIfNeeded(raw, maxDim)
        }.getOrNull()
    }

    fun decodeSampledBitmapFromUri(context: Context, uri: Uri, maxDim: Int = 512): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / sample > maxDim * 2 || bounds.outHeight / sample > maxDim * 2) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val raw = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)
            } ?: return null
            scaleDownIfNeeded(raw, maxDim)
        }.getOrNull()
    }

    private fun scaleDownIfNeeded(src: Bitmap, maxDim: Int): Bitmap {
        if (src.width <= maxDim && src.height <= maxDim) return src
        val ratio = min(maxDim.toFloat() / src.width, maxDim.toFloat() / src.height)
        val w = (src.width * ratio).toInt().coerceAtLeast(1)
        val h = (src.height * ratio).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(src, w, h, true)
        if (scaled != src) src.recycle()
        return scaled
    }

    fun removeSolidBackground(source: Bitmap, tolerance: Int): Bitmap {
        val w = source.width
        val h = source.height
        if (w <= 2 || h <= 2) return source
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        val corners = intArrayOf(
            pixels[0],
            pixels[w - 1],
            pixels[(h - 1) * w],
            pixels[(h - 1) * w + (w - 1)]
        )
        // Average opaque corners; if corners are already transparent skip removal
        val opaqueCorners = corners.filter { Color.alpha(it) > 200 }
        if (opaqueCorners.isEmpty()) return source

        val refR = opaqueCorners.map { Color.red(it) }.average().toInt()
        val refG = opaqueCorners.map { Color.green(it) }.average().toInt()
        val refB = opaqueCorners.map { Color.blue(it) }.average().toInt()
        val maxDist = tolerance.coerceIn(8, 120)

        for (i in pixels.indices) {
            val c = pixels[i]
            val a = Color.alpha(c)
            if (a == 0) continue
            val dr = abs(Color.red(c) - refR)
            val dg = abs(Color.green(c) - refG)
            val db = abs(Color.blue(c) - refB)
            val dist = (dr + dg + db) / 3
            if (dist <= maxDist) {
                val feather = ((dist.toFloat() / maxDist) * 255f).toInt()
                val newAlpha = if (dist < maxDist * 0.65f) 0 else min(a, feather)
                pixels[i] = Color.argb(newAlpha, Color.red(c), Color.green(c), Color.blue(c))
            }
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    fun renderPreviewBitmap(
        config: IconStudioConfig,
        galleryBitmap: Bitmap? = null,
        sizePx: Int = 192,
        monochromePreview: Boolean = false,
        maskOverride: LauncherMaskShape? = null
    ): Bitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val mask = maskOverride ?: config.maskShape
        val pad = sizePx * 0.04f
        val rect = RectF(pad, pad, sizePx - pad, sizePx - pad)
        val clipPath = buildMaskPath(rect, mask)

        // Subtle drop shadow under masked icon if enabled
        if (config.shadowEnabled && config.bgStyle != IconBackgroundStyle.TRANSPARENT) {
            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(if (monochromePreview) 36 else 56, 0, 0, 0)
            }
            val shadowRect = RectF(rect).apply { offset(0f, sizePx * 0.025f) }
            canvas.drawPath(buildMaskPath(shadowRect, mask), shadowPaint)
        }

        val saveCount = canvas.save()
        canvas.clipPath(clipPath)

        if (monochromePreview) {
            // Material You themed icon preview look
            val themedBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#D3E3FD")
            }
            canvas.drawRect(0f, 0f, sizePx.toFloat(), sizePx.toFloat(), themedBg)
            drawForegroundLayer(
                canvas = canvas,
                sizePx = sizePx.toFloat(),
                safeZoneRatio = 1.0f,
                config = config.copy(fgColorHex = "#0842A0", glassHighlight = false),
                galleryBitmap = galleryBitmap,
                forceMonochromeColor = Color.parseColor("#0842A0")
            )
        } else {
            drawBackgroundLayer(canvas, sizePx.toFloat(), config)
            drawForegroundLayer(
                canvas = canvas,
                sizePx = sizePx.toFloat(),
                safeZoneRatio = 1.0f,
                config = config,
                galleryBitmap = galleryBitmap,
                forceMonochromeColor = null
            )
            if (config.glassHighlight && config.bgStyle != IconBackgroundStyle.TRANSPARENT) {
                drawGlassOverlay(canvas, rect)
            }
        }
        canvas.restoreToCount(saveCount)

        if (config.borderEnabled && config.borderWidthDp > 0.1f && !monochromePreview) {
            val strokePx = (config.borderWidthDp / 48f) * sizePx
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = strokePx
                color = parseColorOrDefault(config.borderColorHex, Color.WHITE)
            }
            canvas.drawPath(clipPath, borderPaint)
        }

        return bmp
    }

    fun renderAdaptiveLayers(
        config: IconStudioConfig,
        galleryBitmap: Bitmap? = null
    ): AdaptiveIconArtifacts {
        // 1. Adaptive 432x432 layers (108dp @ xxxhdpi; 72dp safe zone = 66.7%)
        val bg432 = Bitmap.createBitmap(432, 432, Bitmap.Config.ARGB_8888)
        drawBackgroundLayer(Canvas(bg432), 432f, config)
        val bg432Bytes = compressPngAndRecycle(bg432)

        val fg432 = Bitmap.createBitmap(432, 432, Bitmap.Config.ARGB_8888)
        drawForegroundLayer(
            canvas = Canvas(fg432),
            sizePx = 432f,
            safeZoneRatio = 0.667f,
            config = config,
            galleryBitmap = galleryBitmap,
            forceMonochromeColor = null
        )
        val fg432Bytes = compressPngAndRecycle(fg432)

        val mono432 = Bitmap.createBitmap(432, 432, Bitmap.Config.ARGB_8888)
        drawForegroundLayer(
            canvas = Canvas(mono432),
            sizePx = 432f,
            safeZoneRatio = 0.667f,
            config = config,
            galleryBitmap = galleryBitmap,
            forceMonochromeColor = if (config.monochromeEnabled) Color.WHITE else null
        )
        val mono432Bytes = compressPngAndRecycle(mono432)

        // 2. Legacy density PNGs (using selected mask) & Round density PNGs (Circle mask)
        val legacyMap = linkedMapOf<String, ByteArray>()
        val roundMap = linkedMapOf<String, ByteArray>()
        for ((density, px) in densitySizes) {
            val legacyBmp = renderPreviewBitmap(
                config = config,
                galleryBitmap = galleryBitmap,
                sizePx = px,
                monochromePreview = false,
                maskOverride = config.maskShape
            )
            legacyMap[density] = compressPngAndRecycle(legacyBmp)

            val roundBmp = renderPreviewBitmap(
                config = config,
                galleryBitmap = galleryBitmap,
                sizePx = px,
                monochromePreview = false,
                maskOverride = LauncherMaskShape.CIRCLE
            )
            roundMap[density] = compressPngAndRecycle(roundBmp)
        }

        return AdaptiveIconArtifacts(
            foreground432Png = fg432Bytes,
            background432Png = bg432Bytes,
            monochrome432Png = mono432Bytes,
            legacyDensityPngs = legacyMap,
            roundDensityPngs = roundMap
        )
    }

    private fun compressPngAndRecycle(bmp: Bitmap): ByteArray {
        return ByteArrayOutputStream().use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
            bmp.recycle()
            out.toByteArray()
        }
    }

    private fun drawBackgroundLayer(
        canvas: Canvas,
        sizePx: Float,
        config: IconStudioConfig
    ) {
        val c1 = parseColorOrDefault(config.bgColorHex, Color.parseColor("#1A6DFF"))
        val c2 = parseColorOrDefault(config.bgColor2Hex, Color.parseColor("#0F172A"))
        when (config.bgStyle) {
            IconBackgroundStyle.TRANSPARENT -> {
                // Keep alpha channel completely clean for transparent gallery icons
                canvas.drawColor(Color.TRANSPARENT)
            }
            IconBackgroundStyle.SOLID -> {
                canvas.drawColor(c1)
            }
            IconBackgroundStyle.LINEAR_GRADIENT -> {
                val rad = (config.gradientAngleDeg * PI / 180.0)
                val cx = sizePx / 2f
                val cy = sizePx / 2f
                val half = sizePx * 0.65f
                val dx = (cos(rad) * half).toFloat()
                val dy = (sin(rad) * half).toFloat()
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        cx - dx, cy - dy, cx + dx, cy + dy,
                        intArrayOf(c1, c2), null, Shader.TileMode.CLAMP
                    )
                }
                canvas.drawRect(0f, 0f, sizePx, sizePx, paint)
            }
            IconBackgroundStyle.RADIAL_GRADIENT -> {
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        sizePx * 0.35f, sizePx * 0.3f, sizePx * 0.85f,
                        intArrayOf(c1, c2), null, Shader.TileMode.CLAMP
                    )
                }
                canvas.drawRect(0f, 0f, sizePx, sizePx, paint)
            }
        }
    }

    private fun drawGlassOverlay(canvas: Canvas, rect: RectF) {
        val highlight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                rect.left, rect.top, rect.left, rect.centerY(),
                Color.argb(90, 255, 255, 255),
                Color.argb(0, 255, 255, 255),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(
            RectF(rect.left, rect.top, rect.right, rect.centerY() + rect.height() * 0.1f),
            rect.width() * 0.25f,
            rect.height() * 0.25f,
            highlight
        )
    }

    private fun drawForegroundLayer(
        canvas: Canvas,
        sizePx: Float,
        safeZoneRatio: Float,
        config: IconStudioConfig,
        galleryBitmap: Bitmap?,
        forceMonochromeColor: Int?
    ) {
        val fgColor = forceMonochromeColor ?: parseColorOrDefault(config.fgColorHex, Color.WHITE)
        val effectiveSafeRatio = if (config.sourceMode == IconSourceMode.GALLERY && safeZoneRatio < 1f) {
            val paddingWeight = (config.paddingPercent / 0.14f).coerceIn(0f, 1f)
            safeZoneRatio + (1f - safeZoneRatio) * (1f - paddingWeight)
        } else {
            safeZoneRatio
        }
        val baseArea = sizePx * effectiveSafeRatio
        val padFactor = (1f - config.paddingPercent * 2f).coerceIn(0.24f, 1.0f)
        val drawDim = baseArea * padFactor * config.fgScale
        val cx = sizePx / 2f + config.fgOffsetX * sizePx
        val cy = sizePx / 2f + config.fgOffsetY * sizePx
        val area = RectF(cx - drawDim / 2f, cy - drawDim / 2f, cx + drawDim / 2f, cy + drawDim / 2f)

        if (config.sourceMode == IconSourceMode.GALLERY && galleryBitmap != null) {
            drawGalleryForeground(canvas, area, config, galleryBitmap, forceMonochromeColor)
            return
        }

        if (config.sourceMode == IconSourceMode.TEXT_LOGO ||
            (config.sourceMode == IconSourceMode.GALLERY && galleryBitmap == null)
        ) {
            drawTextLogo(canvas, cx, cy, drawDim, config, fgColor)
            return
        }

        // LIBRARY mode: draw clean vector glyph from catalog
        val spec = IconLibraryCatalog.findById(config.libraryIconId)
        drawVectorGlyph(canvas, area, spec.glyph, fgColor, config.shadowEnabled && forceMonochromeColor == null)
    }

    private fun drawGalleryForeground(
        canvas: Canvas,
        area: RectF,
        config: IconStudioConfig,
        galleryBitmap: Bitmap,
        forceMonochromeColor: Int?
    ) {
        val processed = if (config.galleryRemoveBg) {
            removeSolidBackground(galleryBitmap, config.galleryBgTolerance)
        } else {
            galleryBitmap
        }
        val save = canvas.save()
        if (config.galleryRoundedOverlay) {
            val clip = Path().apply {
                addRoundRect(area, area.width() * 0.22f, area.height() * 0.22f, Path.Direction.CW)
            }
            canvas.clipPath(clip)
        } else {
            canvas.clipRect(area)
        }

        val wRatio = area.width() / processed.width.coerceAtLeast(1)
        val hRatio = area.height() / processed.height.coerceAtLeast(1)
        val scale = when (config.galleryScaleMode) {
            GalleryScaleMode.ORIGINAL, GalleryScaleMode.FIT -> min(wRatio, hRatio) * config.galleryCropZoom
            GalleryScaleMode.FILL -> max(wRatio, hRatio) * config.galleryCropZoom
            GalleryScaleMode.CROP -> max(wRatio, hRatio) * config.galleryCropZoom.coerceAtLeast(1.12f)
        }
        val dw = processed.width * scale
        val dh = processed.height * scale
        val left = area.centerX() - dw / 2f + config.galleryOffsetX * area.width()
        val top = area.centerY() - dh / 2f + config.galleryOffsetY * area.height()
        val dst = RectF(left, top, left + dw, top + dh)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        if (forceMonochromeColor != null) {
            paint.colorFilter = android.graphics.PorterDuffColorFilter(forceMonochromeColor, PorterDuff.Mode.SRC_IN)
        }
        canvas.drawBitmap(processed, null, dst, paint)
        canvas.restoreToCount(save)
        if (processed !== galleryBitmap) processed.recycle()
    }

    private fun drawTextLogo(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        drawDim: Float,
        config: IconStudioConfig,
        fgColor: Int
    ) {
        val text = config.customText.ifBlank { "</>" }.take(5)
        val hasSub = config.customSubtitle.isNotBlank()
        val factor = when {
            text.length <= 1 -> 0.64f
            text.length == 2 -> 0.50f
            text.length == 3 -> 0.39f
            else -> 0.30f
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fgColor
            textSize = drawDim * factor
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            if (config.shadowEnabled) {
                setShadowLayer(drawDim * 0.04f, 0f, drawDim * 0.03f, Color.argb(90, 0, 0, 0))
            }
        }
        val mainY = (if (hasSub) cy - drawDim * 0.08f else cy) - (paint.descent() + paint.ascent()) / 2f
        canvas.drawText(text, cx, mainY, paint)

        if (hasSub) {
            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(215, Color.red(fgColor), Color.green(fgColor), Color.blue(fgColor))
                textSize = drawDim * 0.14f
                textAlign = Paint.Align.CENTER
                letterSpacing = 0.12f
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            }
            canvas.drawText(config.customSubtitle.take(10).uppercase(), cx, cy + drawDim * 0.27f, subPaint)
        }
    }

    private fun drawVectorGlyph(
        canvas: Canvas,
        area: RectF,
        glyph: String,
        fgColor: Int,
        withShadow: Boolean
    ) {
        val w = area.width()
        val cx = area.centerX()
        val cy = area.centerY()
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fgColor
            style = Paint.Style.STROKE
            strokeWidth = (w * 0.085f).coerceAtLeast(2f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fgColor
            style = Paint.Style.FILL
            if (withShadow) {
                setShadowLayer(w * 0.05f, 0f, w * 0.03f, Color.argb(70, 0, 0, 0))
            }
        }
        val softFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(72, Color.red(fgColor), Color.green(fgColor), Color.blue(fgColor))
            style = Paint.Style.FILL
        }

        when (glyph) {
            "CODE_TAG" -> {
                val tp = Paint(fill).apply {
                    textSize = w * 0.44f
                    textAlign = Paint.Align.CENTER
                    typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                }
                canvas.drawCircle(cx + w * 0.25f, cy + w * 0.25f, w * 0.14f, softFill)
                canvas.drawText("</>", cx, cy - (tp.descent() + tp.ascent()) / 2f, tp)
            }
            "TERMINAL" -> {
                canvas.drawRoundRect(RectF(area.left + w * 0.06f, area.top + w * 0.14f, area.right - w * 0.06f, area.bottom - w * 0.14f), w * 0.12f, w * 0.12f, stroke)
                val p = Path().apply {
                    moveTo(cx - w * 0.22f, cy - w * 0.12f)
                    lineTo(cx - w * 0.05f, cy)
                    lineTo(cx - w * 0.22f, cy + w * 0.12f)
                    moveTo(cx + w * 0.02f, cy + w * 0.12f)
                    lineTo(cx + w * 0.22f, cy + w * 0.12f)
                }
                canvas.drawPath(p, stroke)
            }
            "SHIELD" -> {
                val p = Path().apply {
                    moveTo(cx, area.top + w * 0.06f)
                    lineTo(area.right - w * 0.12f, area.top + w * 0.22f)
                    quadTo(area.right - w * 0.12f, cy + w * 0.22f, cx, area.bottom - w * 0.06f)
                    quadTo(area.left + w * 0.12f, cy + w * 0.22f, area.left + w * 0.12f, area.top + w * 0.22f)
                    close()
                }
                canvas.drawPath(p, softFill)
                canvas.drawPath(p, stroke)
                val check = Path().apply {
                    moveTo(cx - w * 0.15f, cy)
                    lineTo(cx - w * 0.03f, cy + w * 0.12f)
                    lineTo(cx + w * 0.17f, cy - w * 0.12f)
                }
                canvas.drawPath(check, stroke)
            }
            "GEAR" -> {
                val rOuter = w * 0.38f
                val rInner = w * 0.26f
                for (i in 0 until 8) {
                    val ang = (i * 45.0) * PI / 180.0
                    val x1 = cx + (cos(ang) * rInner).toFloat()
                    val y1 = cy + (sin(ang) * rInner).toFloat()
                    val x2 = cx + (cos(ang) * rOuter).toFloat()
                    val y2 = cy + (sin(ang) * rOuter).toFloat()
                    canvas.drawLine(x1, y1, x2, y2, Paint(stroke).apply { strokeWidth = w * 0.12f })
                }
                canvas.drawCircle(cx, cy, rInner, stroke)
                canvas.drawCircle(cx, cy, w * 0.1f, fill)
            }
            "SLIDERS" -> {
                val ys = listOf(cy - w * 0.24f, cy, cy + w * 0.24f)
                val xs = listOf(cx - w * 0.16f, cx + w * 0.18f, cx - w * 0.04f)
                ys.forEachIndexed { idx, y ->
                    canvas.drawLine(area.left + w * 0.1f, y, area.right - w * 0.1f, y, stroke)
                    canvas.drawCircle(xs[idx], y, w * 0.09f, fill)
                }
            }
            "COMPASS" -> {
                canvas.drawCircle(cx, cy, w * 0.40f, stroke)
                val needle = Path().apply {
                    moveTo(cx + w * 0.18f, cy - w * 0.18f)
                    lineTo(cx + w * 0.06f, cy + w * 0.06f)
                    lineTo(cx - w * 0.18f, cy + w * 0.18f)
                    lineTo(cx - w * 0.06f, cy - w * 0.06f)
                    close()
                }
                canvas.drawPath(needle, fill)
            }
            "GRID" -> {
                val gap = w * 0.08f
                val box = w * 0.34f
                for (r in 0..1) {
                    for (c in 0..1) {
                        val bx = area.left + w * 0.12f + c * (box + gap)
                        val by = area.top + w * 0.12f + r * (box + gap)
                        canvas.drawRoundRect(RectF(bx, by, bx + box, by + box), w * 0.09f, w * 0.09f, if (r == c) fill else softFill)
                        if (r != c) canvas.drawRoundRect(RectF(bx, by, bx + box, by + box), w * 0.09f, w * 0.09f, stroke)
                    }
                }
            }
            "CALC" -> {
                val r = RectF(area.left + w * 0.16f, area.top + w * 0.08f, area.right - w * 0.16f, area.bottom - w * 0.08f)
                canvas.drawRoundRect(r, w * 0.10f, w * 0.10f, stroke)
                canvas.drawRoundRect(RectF(r.left + w * 0.08f, r.top + w * 0.09f, r.right - w * 0.08f, r.top + w * 0.28f), w * 0.04f, w * 0.04f, fill)
                for (row in 0..1) {
                    for (col in 0..2) {
                        canvas.drawCircle(r.left + w * 0.16f + col * w * 0.18f, r.top + w * 0.44f + row * w * 0.18f, w * 0.055f, fill)
                    }
                }
            }
            "GAUGE" -> {
                val arc = RectF(area.left + w * 0.1f, area.top + w * 0.15f, area.right - w * 0.1f, area.bottom + w * 0.05f)
                canvas.drawArc(arc, 180f, 180f, false, stroke)
                canvas.drawLine(cx, cy + w * 0.1f, cx + w * 0.24f, cy - w * 0.18f, stroke)
                canvas.drawCircle(cx, cy + w * 0.1f, w * 0.08f, fill)
            }
            "BOLT" -> {
                val p = Path().apply {
                    moveTo(cx + w * 0.06f, area.top + w * 0.06f)
                    lineTo(cx - w * 0.22f, cy + w * 0.04f)
                    lineTo(cx, cy + w * 0.04f)
                    lineTo(cx - w * 0.08f, area.bottom - w * 0.06f)
                    lineTo(cx + w * 0.22f, cy - w * 0.04f)
                    lineTo(cx, cy - w * 0.04f)
                    close()
                }
                canvas.drawPath(p, fill)
            }
            "WRENCH" -> {
                canvas.drawLine(cx - w * 0.25f, cy + w * 0.25f, cx + w * 0.14f, cy - w * 0.14f, Paint(stroke).apply { strokeWidth = w * 0.14f })
                canvas.drawCircle(cx + w * 0.19f, cy - w * 0.19f, w * 0.16f, stroke)
                canvas.drawCircle(cx - w * 0.25f, cy + w * 0.25f, w * 0.09f, fill)
            }
            "GAMEPAD" -> {
                val body = RectF(area.left + w * 0.08f, cy - w * 0.22f, area.right - w * 0.08f, cy + w * 0.24f)
                canvas.drawRoundRect(body, w * 0.22f, w * 0.22f, stroke)
                canvas.drawLine(cx - w * 0.24f, cy - w * 0.08f, cx - w * 0.24f, cy + w * 0.08f, stroke)
                canvas.drawLine(cx - w * 0.32f, cy, cx - w * 0.16f, cy, stroke)
                canvas.drawCircle(cx + w * 0.18f, cy - w * 0.06f, w * 0.055f, fill)
                canvas.drawCircle(cx + w * 0.28f, cy + w * 0.06f, w * 0.055f, fill)
            }
            "DICE" -> {
                val r = RectF(area.left + w * 0.14f, area.top + w * 0.14f, area.right - w * 0.14f, area.bottom - w * 0.14f)
                canvas.drawRoundRect(r, w * 0.14f, w * 0.14f, stroke)
                listOf(
                    cx - w * 0.16f to cy - w * 0.16f,
                    cx + w * 0.16f to cy - w * 0.16f,
                    cx to cy,
                    cx - w * 0.16f to cy + w * 0.16f,
                    cx + w * 0.16f to cy + w * 0.16f
                ).forEach { (px, py) -> canvas.drawCircle(px, py, w * 0.06f, fill) }
            }
            "TROPHY" -> {
                val cup = Path().apply {
                    moveTo(cx - w * 0.26f, area.top + w * 0.14f)
                    lineTo(cx + w * 0.26f, area.top + w * 0.14f)
                    quadTo(cx + w * 0.24f, cy + w * 0.12f, cx, cy + w * 0.14f)
                    quadTo(cx - w * 0.24f, cy + w * 0.12f, cx - w * 0.26f, area.top + w * 0.14f)
                    close()
                }
                canvas.drawPath(cup, softFill)
                canvas.drawPath(cup, stroke)
                canvas.drawLine(cx, cy + w * 0.14f, cx, area.bottom - w * 0.12f, stroke)
                canvas.drawLine(cx - w * 0.18f, area.bottom - w * 0.12f, cx + w * 0.18f, area.bottom - w * 0.12f, stroke)
            }
            "ROCKET" -> {
                val p = Path().apply {
                    moveTo(cx, area.top + w * 0.06f)
                    quadTo(cx + w * 0.28f, cy - w * 0.04f, cx + w * 0.14f, cy + w * 0.26f)
                    lineTo(cx - w * 0.14f, cy + w * 0.26f)
                    quadTo(cx - w * 0.28f, cy - w * 0.04f, cx, area.top + w * 0.06f)
                    close()
                }
                canvas.drawPath(p, softFill)
                canvas.drawPath(p, stroke)
                canvas.drawCircle(cx, cy - w * 0.06f, w * 0.08f, fill)
            }
            "MUSIC_NOTE" -> {
                val p = Path().apply {
                    moveTo(cx - w * 0.08f, cy + w * 0.22f)
                    lineTo(cx - w * 0.08f, area.top + w * 0.14f)
                    lineTo(cx + w * 0.24f, area.top + w * 0.08f)
                    lineTo(cx + w * 0.24f, cy + w * 0.14f)
                }
                canvas.drawPath(p, stroke)
                canvas.drawCircle(cx - w * 0.16f, cy + w * 0.24f, w * 0.11f, fill)
                canvas.drawCircle(cx + w * 0.16f, cy + w * 0.16f, w * 0.11f, fill)
            }
            "EQUALIZER" -> {
                val barW = w * 0.11f
                val heights = listOf(0.32f, 0.62f, 0.45f, 0.72f)
                heights.forEachIndexed { idx, hRatio ->
                    val bx = area.left + w * 0.12f + idx * (barW + w * 0.09f)
                    val top = cy + w * 0.34f - w * hRatio
                    canvas.drawRoundRect(RectF(bx, top, bx + barW, cy + w * 0.34f), barW / 2f, barW / 2f, fill)
                }
            }
            "HEADPHONES" -> {
                canvas.drawArc(RectF(area.left + w * 0.14f, area.top + w * 0.14f, area.right - w * 0.14f, area.bottom - w * 0.12f), 180f, 180f, false, stroke)
                canvas.drawRoundRect(RectF(area.left + w * 0.09f, cy + w * 0.02f, area.left + w * 0.25f, area.bottom - w * 0.12f), w * 0.08f, w * 0.08f, fill)
                canvas.drawRoundRect(RectF(area.right - w * 0.25f, cy + w * 0.02f, area.right - w * 0.09f, area.bottom - w * 0.12f), w * 0.08f, w * 0.08f, fill)
            }
            "DISC" -> {
                canvas.drawCircle(cx, cy, w * 0.39f, stroke)
                canvas.drawCircle(cx, cy, w * 0.25f, softFill)
                canvas.drawCircle(cx, cy, w * 0.10f, fill)
            }
            "PLAY" -> {
                val p = Path().apply {
                    moveTo(cx - w * 0.18f, cy - w * 0.26f)
                    lineTo(cx + w * 0.28f, cy)
                    lineTo(cx - w * 0.18f, cy + w * 0.26f)
                    close()
                }
                canvas.drawCircle(cx, cy, w * 0.42f, stroke)
                canvas.drawPath(p, fill)
            }
            "CLAPPER" -> {
                val r = RectF(area.left + w * 0.12f, area.top + w * 0.22f, area.right - w * 0.12f, area.bottom - w * 0.12f)
                canvas.drawRoundRect(r, w * 0.1f, w * 0.1f, stroke)
                canvas.drawLine(r.left, r.top + w * 0.16f, r.right, r.top + w * 0.16f, stroke)
                canvas.drawLine(r.left + w * 0.16f, r.top, r.left + w * 0.28f, r.top + w * 0.16f, stroke)
                canvas.drawLine(r.left + w * 0.40f, r.top, r.left + w * 0.52f, r.top + w * 0.16f, stroke)
            }
            "CAMERA" -> {
                val body = RectF(area.left + w * 0.1f, cy - w * 0.2f, area.right - w * 0.1f, cy + w * 0.26f)
                canvas.drawRoundRect(body, w * 0.11f, w * 0.11f, stroke)
                canvas.drawCircle(cx, cy + w * 0.03f, w * 0.13f, stroke)
                canvas.drawCircle(cx, cy + w * 0.03f, w * 0.06f, fill)
            }
            "MONITOR" -> {
                canvas.drawRoundRect(RectF(area.left + w * 0.1f, area.top + w * 0.16f, area.right - w * 0.1f, cy + w * 0.18f), w * 0.09f, w * 0.09f, stroke)
                canvas.drawLine(cx, cy + w * 0.18f, cx, area.bottom - w * 0.14f, stroke)
                canvas.drawLine(cx - w * 0.18f, area.bottom - w * 0.14f, cx + w * 0.18f, area.bottom - w * 0.14f, stroke)
            }
            "GLOBE" -> {
                canvas.drawCircle(cx, cy, w * 0.39f, stroke)
                canvas.drawOval(RectF(cx - w * 0.18f, cy - w * 0.39f, cx + w * 0.18f, cy + w * 0.39f), stroke)
                canvas.drawLine(cx - w * 0.39f, cy, cx + w * 0.39f, cy, stroke)
            }
            "WIFI" -> {
                canvas.drawCircle(cx, cy + w * 0.25f, w * 0.075f, fill)
                canvas.drawArc(RectF(cx - w * 0.22f, cy - w * 0.02f, cx + w * 0.22f, cy + w * 0.42f), 225f, 90f, false, stroke)
                canvas.drawArc(RectF(cx - w * 0.38f, cy - w * 0.18f, cx + w * 0.38f, cy + w * 0.58f), 225f, 90f, false, stroke)
            }
            "LINK" -> {
                canvas.drawRoundRect(RectF(area.left + w * 0.1f, cy - w * 0.15f, cx + w * 0.06f, cy + w * 0.15f), w * 0.15f, w * 0.15f, stroke)
                canvas.drawRoundRect(RectF(cx - w * 0.06f, cy - w * 0.15f, area.right - w * 0.1f, cy + w * 0.15f), w * 0.15f, w * 0.15f, stroke)
            }
            "CLOUD" -> {
                canvas.drawCircle(cx - w * 0.16f, cy + w * 0.08f, w * 0.17f, fill)
                canvas.drawCircle(cx + w * 0.16f, cy + w * 0.09f, w * 0.15f, fill)
                canvas.drawCircle(cx, cy - w * 0.06f, w * 0.21f, fill)
                canvas.drawRect(cx - w * 0.17f, cy + w * 0.05f, cx + w * 0.17f, cy + w * 0.25f, fill)
            }
            "BOOK" -> {
                val p = Path().apply {
                    moveTo(cx, area.top + w * 0.22f)
                    quadTo(cx - w * 0.2f, area.top + w * 0.1f, area.left + w * 0.1f, area.top + w * 0.2f)
                    lineTo(area.left + w * 0.1f, area.bottom - w * 0.16f)
                    quadTo(cx - w * 0.2f, area.bottom - w * 0.24f, cx, area.bottom - w * 0.14f)
                    quadTo(cx + w * 0.2f, area.bottom - w * 0.24f, area.right - w * 0.1f, area.bottom - w * 0.16f)
                    lineTo(area.right - w * 0.1f, area.top + w * 0.2f)
                    quadTo(cx + w * 0.2f, area.top + w * 0.1f, cx, area.top + w * 0.22f)
                }
                canvas.drawPath(p, stroke)
                canvas.drawLine(cx, area.top + w * 0.22f, cx, area.bottom - w * 0.14f, stroke)
            }
            "CAP" -> {
                val diamond = Path().apply {
                    moveTo(cx, area.top + w * 0.16f)
                    lineTo(area.right - w * 0.08f, cy - w * 0.04f)
                    lineTo(cx, cy + w * 0.14f)
                    lineTo(area.left + w * 0.08f, cy - w * 0.04f)
                    close()
                }
                canvas.drawPath(diamond, fill)
                canvas.drawArc(RectF(cx - w * 0.24f, cy - w * 0.02f, cx + w * 0.24f, area.bottom - w * 0.16f), 0f, 180f, false, stroke)
            }
            "CHECKLIST" -> {
                canvas.drawRoundRect(RectF(area.left + w * 0.14f, area.top + w * 0.12f, area.right - w * 0.14f, area.bottom - w * 0.12f), w * 0.11f, w * 0.11f, stroke)
                canvas.drawLine(cx - w * 0.16f, cy - w * 0.12f, cx + w * 0.18f, cy - w * 0.12f, stroke)
                canvas.drawLine(cx - w * 0.16f, cy + w * 0.06f, cx + w * 0.18f, cy + w * 0.06f, stroke)
                canvas.drawLine(cx - w * 0.16f, cy + w * 0.22f, cx + w * 0.08f, cy + w * 0.22f, stroke)
            }
            "CALENDAR" -> {
                canvas.drawRoundRect(RectF(area.left + w * 0.12f, area.top + w * 0.18f, area.right - w * 0.12f, area.bottom - w * 0.12f), w * 0.11f, w * 0.11f, stroke)
                canvas.drawLine(area.left + w * 0.12f, cy - w * 0.12f, area.right - w * 0.12f, cy - w * 0.12f, stroke)
                canvas.drawCircle(cx - w * 0.16f, cy + w * 0.12f, w * 0.06f, fill)
                canvas.drawCircle(cx + w * 0.16f, cy + w * 0.12f, w * 0.06f, fill)
            }
            "CHAT" -> {
                val bubble = RectF(area.left + w * 0.10f, area.top + w * 0.14f, area.right - w * 0.10f, cy + w * 0.22f)
                canvas.drawRoundRect(bubble, w * 0.18f, w * 0.18f, stroke)
                val tail = Path().apply {
                    moveTo(cx - w * 0.16f, cy + w * 0.22f)
                    lineTo(cx - w * 0.26f, area.bottom - w * 0.10f)
                    lineTo(cx - w * 0.02f, cy + w * 0.22f)
                }
                canvas.drawPath(tail, fill)
            }
            "SEND" -> {
                val p = Path().apply {
                    moveTo(area.left + w * 0.10f, area.top + w * 0.18f)
                    lineTo(area.right - w * 0.08f, cy)
                    lineTo(area.left + w * 0.10f, area.bottom - w * 0.18f)
                    lineTo(cx - w * 0.04f, cy)
                    close()
                }
                canvas.drawPath(p, fill)
            }
            "BELL" -> {
                val p = Path().apply {
                    moveTo(cx - w * 0.24f, cy + w * 0.18f)
                    lineTo(cx - w * 0.18f, cy - w * 0.10f)
                    quadTo(cx, area.top + w * 0.08f, cx + w * 0.18f, cy - w * 0.10f)
                    lineTo(cx + w * 0.24f, cy + w * 0.18f)
                    close()
                }
                canvas.drawPath(p, fill)
                canvas.drawCircle(cx, cy + w * 0.28f, w * 0.08f, fill)
            }
            "USERS" -> {
                canvas.drawCircle(cx - w * 0.12f, cy - w * 0.14f, w * 0.14f, fill)
                canvas.drawCircle(cx + w * 0.18f, cy - w * 0.10f, w * 0.10f, softFill)
                canvas.drawArc(RectF(cx - w * 0.36f, cy + w * 0.06f, cx + w * 0.12f, area.bottom - w * 0.08f), 180f, 180f, true, fill)
                canvas.drawArc(RectF(cx + w * 0.02f, cy + w * 0.10f, cx + w * 0.36f, area.bottom - w * 0.08f), 180f, 180f, true, softFill)
            }
            "RADAR" -> {
                canvas.drawCircle(cx, cy, w * 0.38f, stroke)
                canvas.drawCircle(cx, cy, w * 0.20f, stroke)
                canvas.drawCircle(cx, cy, w * 0.07f, fill)
                canvas.drawLine(cx, cy, cx + w * 0.28f, cy - w * 0.24f, stroke)
            }
            "WALLET" -> {
                canvas.drawRoundRect(RectF(area.left + w * 0.10f, area.top + w * 0.18f, area.right - w * 0.10f, area.bottom - w * 0.16f), w * 0.12f, w * 0.12f, stroke)
                canvas.drawRoundRect(RectF(cx + w * 0.06f, cy - w * 0.08f, area.right - w * 0.08f, cy + w * 0.12f), w * 0.08f, w * 0.08f, fill)
            }
            "CHART" -> {
                val bars = listOf(0.26f, 0.48f, 0.66f)
                bars.forEachIndexed { idx, hRatio ->
                    val bx = area.left + w * 0.16f + idx * w * 0.24f
                    val bw = w * 0.16f
                    canvas.drawRoundRect(RectF(bx, area.bottom - w * 0.14f - w * hRatio, bx + bw, area.bottom - w * 0.14f), w * 0.05f, w * 0.05f, fill)
                }
            }
            "BRIEFCASE" -> {
                canvas.drawRoundRect(RectF(area.left + w * 0.10f, cy - w * 0.18f, area.right - w * 0.10f, area.bottom - w * 0.14f), w * 0.10f, w * 0.10f, stroke)
                canvas.drawRoundRect(RectF(cx - w * 0.14f, area.top + w * 0.14f, cx + w * 0.14f, cy - w * 0.18f), w * 0.05f, w * 0.05f, stroke)
                canvas.drawLine(area.left + w * 0.10f, cy + w * 0.02f, area.right - w * 0.10f, cy + w * 0.02f, stroke)
            }
            "COIN" -> {
                canvas.drawCircle(cx, cy, w * 0.36f, stroke)
                val tp = Paint(fill).apply {
                    textSize = w * 0.40f
                    textAlign = Paint.Align.CENTER
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                }
                canvas.drawText("$", cx, cy - (tp.descent() + tp.ascent()) / 2f, tp)
            }
            "PRISM" -> {
                val p = Path().apply {
                    moveTo(cx, area.top + w * 0.10f)
                    lineTo(area.right - w * 0.10f, area.bottom - w * 0.14f)
                    lineTo(area.left + w * 0.10f, area.bottom - w * 0.14f)
                    close()
                }
                canvas.drawPath(p, softFill)
                canvas.drawPath(p, stroke)
            }
            "FOCUS_RING" -> {
                canvas.drawCircle(cx, cy, w * 0.36f, stroke)
                canvas.drawCircle(cx, cy, w * 0.15f, fill)
            }
            "HEXAGON" -> {
                val p = Path()
                val r = w * 0.38f
                for (i in 0 until 6) {
                    val ang = (i * 60.0 - 30.0) * PI / 180.0
                    val x = cx + (cos(ang) * r).toFloat()
                    val y = cy + (sin(ang) * r).toFloat()
                    if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
                }
                p.close()
                canvas.drawPath(p, softFill)
                canvas.drawPath(p, stroke)
            }
            "DIAMOND" -> {
                val p = Path().apply {
                    moveTo(cx, area.top + w * 0.08f)
                    lineTo(area.right - w * 0.10f, cy)
                    lineTo(cx, area.bottom - w * 0.08f)
                    lineTo(area.left + w * 0.10f, cy)
                    close()
                }
                canvas.drawPath(p, softFill)
                canvas.drawPath(p, stroke)
            }
            "GLASS_ORB" -> {
                canvas.drawCircle(cx, cy, w * 0.36f, softFill)
                canvas.drawCircle(cx, cy, w * 0.36f, stroke)
                canvas.drawCircle(cx - w * 0.13f, cy - w * 0.13f, w * 0.10f, fill)
            }
            "CUBE_3D" -> {
                val topFace = Path().apply {
                    moveTo(cx, area.top + w * 0.10f)
                    lineTo(cx + w * 0.32f, cy - w * 0.10f)
                    lineTo(cx, cy + w * 0.08f)
                    lineTo(cx - w * 0.32f, cy - w * 0.10f)
                    close()
                }
                val outer = Path().apply {
                    moveTo(cx, area.top + w * 0.10f)
                    lineTo(cx + w * 0.32f, cy - w * 0.10f)
                    lineTo(cx + w * 0.32f, cy + w * 0.24f)
                    lineTo(cx, area.bottom - w * 0.08f)
                    lineTo(cx - w * 0.32f, cy + w * 0.24f)
                    lineTo(cx - w * 0.32f, cy - w * 0.10f)
                    close()
                }
                canvas.drawPath(topFace, softFill)
                canvas.drawPath(outer, stroke)
                canvas.drawLine(cx, cy + w * 0.08f, cx, area.bottom - w * 0.08f, stroke)
                canvas.drawPath(topFace, stroke)
            }
            "LAYERS" -> {
                canvas.drawRoundRect(RectF(area.left + w * 0.12f, area.top + w * 0.12f, cx + w * 0.18f, cy + w * 0.18f), w * 0.12f, w * 0.12f, softFill)
                canvas.drawRoundRect(RectF(cx - w * 0.18f, cy - w * 0.18f, area.right - w * 0.12f, area.bottom - w * 0.12f), w * 0.12f, w * 0.12f, stroke)
            }
            "AURORA" -> {
                canvas.drawCircle(cx, cy, w * 0.36f, stroke)
                canvas.drawArc(RectF(cx - w * 0.24f, cy - w * 0.24f, cx + w * 0.24f, cy + w * 0.24f), 200f, 220f, false, stroke)
                canvas.drawCircle(cx + w * 0.22f, cy - w * 0.22f, w * 0.08f, fill)
            }
            else -> {
                canvas.drawCircle(cx, cy, w * 0.34f, stroke)
            }
        }
    }

    fun buildMaskPath(rect: RectF, shape: LauncherMaskShape): Path {
        val path = Path()
        val w = rect.width()
        val h = rect.height()
        when (shape) {
            LauncherMaskShape.CIRCLE -> {
                path.addOval(rect, Path.Direction.CW)
            }
            LauncherMaskShape.ROUNDED_SQUARE -> {
                path.addRoundRect(rect, w * 0.24f, h * 0.24f, Path.Direction.CW)
            }
            LauncherMaskShape.SQUIRCLE -> {
                path.addRoundRect(rect, w * 0.33f, h * 0.33f, Path.Direction.CW)
            }
            LauncherMaskShape.TEARDROP -> {
                val radii = floatArrayOf(
                    w * 0.50f, h * 0.50f,
                    w * 0.50f, h * 0.50f,
                    w * 0.14f, h * 0.14f,
                    w * 0.50f, h * 0.50f
                )
                path.addRoundRect(rect, radii, Path.Direction.CW)
            }
        }
        return path
    }

    fun parseColorOrDefault(hex: String, fallback: Int): Int {
        return runCatching {
            val clean = if (hex.startsWith("#")) hex else "#$hex"
            Color.parseColor(clean)
        }.getOrDefault(fallback)
    }
}
