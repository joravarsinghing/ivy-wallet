package com.ivy.widget.home

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.toArgb
import com.ivy.design.system.JvyChartColors
import com.ivy.design.system.ivyDarkColorScheme
import com.ivy.design.system.ivyLightColorScheme
import java.math.BigDecimal
import kotlin.math.max

internal data class WidgetPalette(
    val background: Int,
    val card: Int,
    val onSurface: Int,
    val onSurfaceVariant: Int,
    val primary: Int,
    val secondary: Int,
    val error: Int,
    val outlineVariant: Int,
    val income: Int,
    val expense: Int,
    val balance: Int,
) {
    companion object {
        fun from(scheme: ColorScheme, amoled: Boolean, dark: Boolean): WidgetPalette {
            val chart = if (dark) JvyChartColors.Dark else JvyChartColors.Light
            // Keep financial semantics (good/income green, spending/error red, brand accent)
            // on Jvy's fixed roles even when the launcher/system surface uses Material You.
            val semantic = if (dark) ivyDarkColorScheme(false) else ivyLightColorScheme()
            return WidgetPalette(
                background = if (amoled) scheme.background.toArgb() else scheme.surface.toArgb(),
                card = scheme.surfaceVariant.toArgb(),
                onSurface = scheme.onSurface.toArgb(),
                onSurfaceVariant = scheme.onSurfaceVariant.toArgb(),
                primary = semantic.primary.toArgb(),
                secondary = semantic.secondary.toArgb(),
                error = semantic.error.toArgb(),
                outlineVariant = semantic.outlineVariant.toArgb(),
                income = chart.income.toArgb(),
                expense = chart.spending.toArgb(),
                balance = chart.balance.toArgb(),
            )
        }
    }
}

internal object HomeWidgetCharts {
    private fun paint(color: Int, strokeWidth: Float = 0f, fill: Boolean = true) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = if (fill) Paint.Style.FILL else Paint.Style.STROKE
        this.strokeWidth = strokeWidth
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    fun trend(
        points: List<WidgetTrendPoint>,
        metrics: Set<String>,
        palette: WidgetPalette,
        widthPx: Int,
        heightPx: Int,
    ): Bitmap? {
        val observed = points.filter { it.observed }
        if (observed.isEmpty() || widthPx <= 1 || heightPx <= 1) return null
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val pad = 4f * max(1f, widthPx / 160f)
        val grid = paint(palette.outlineVariant, 1f, false)
        canvas.drawLine(pad, heightPx - pad, widthPx - pad, heightPx - pad, grid)
        canvas.drawLine(pad, pad, widthPx - pad, pad, grid)

        val series = buildList {
            if ("INCOME" in metrics) add(Triple("INCOME", points.map { it.income }, palette.income))
            if ("EXPENSES" in metrics) add(Triple("EXPENSES", points.map { it.expenses }, palette.expense))
            if ("BALANCE" in metrics) add(Triple("BALANCE", points.map { it.balance }, palette.balance))
        }
        if (series.isEmpty()) return bitmap
        val all = series.flatMap { it.second }
        val min = all.minOfOrNull { it.toFloat() } ?: 0f
        val max = all.maxOfOrNull { it.toFloat() } ?: 0f
        val span = (max - min).takeIf { it > 0.0001f } ?: 1f
        val width = widthPx - pad * 2
        val height = heightPx - pad * 2
        val bottom = heightPx - pad
        fun xAt(index: Int, values: List<BigDecimal>): Float =
            pad + if (values.size == 1) width / 2f else width * index / (values.size - 1)
        fun yAt(value: BigDecimal): Float =
            pad + height - ((value.toFloat() - min) / span) * height
        fun runs(values: List<BigDecimal>): List<List<Pair<Int, BigDecimal>>> {
            val result = mutableListOf<List<Pair<Int, BigDecimal>>>()
            var current = mutableListOf<Pair<Int, BigDecimal>>()
            values.forEachIndexed { index, value ->
                if (points[index].observed) current += index to value else if (current.isNotEmpty()) {
                    result += current
                    current = mutableListOf()
                }
            }
            if (current.isNotEmpty()) result += current
            return result
        }

        // Translucent fills first, then crisp outlines, like the reference chart card.
        series.forEach { (_, values, color) ->
            val fill = paint((color and 0x00FFFFFF) or (0x24 shl 24), 0f, true)
            runs(values).forEach { run ->
                if (run.size < 2) return@forEach
                val path = Path()
                path.moveTo(xAt(run.first().first, values), bottom)
                run.forEach { (index, value) -> path.lineTo(xAt(index, values), yAt(value)) }
                path.lineTo(xAt(run.last().first, values), bottom)
                path.close()
                canvas.drawPath(path, fill)
            }
        }
        series.forEach { (key, values, color) ->
            val strokeWidth = max(1.8f, widthPx / 85f)
            val stroke = paint(color, strokeWidth, false)
            if (key == "EXPENSES") stroke.pathEffect = android.graphics.DashPathEffect(
                floatArrayOf(strokeWidth * 2.6f, strokeWidth * 1.8f), 0f,
            )
            val dot = paint(color)
            runs(values).forEach { run ->
                val path = Path()
                run.forEachIndexed { i, (index, value) ->
                    val x = xAt(index, values)
                    val y = yAt(value)
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                canvas.drawPath(path, stroke)
                val (lastIndex, lastValue) = run.last()
                if (key == "BALANCE" || run.size == 1) {
                    val radius = max(2.2f, widthPx / 70f)
                    canvas.drawCircle(xAt(lastIndex, values), yAt(lastValue), radius, dot)
                }
            }
        }
        return bitmap
    }

    fun spending(
        rows: List<WidgetSpendingRow>,
        palette: WidgetPalette,
        widthPx: Int,
        heightPx: Int,
    ): Bitmap? {
        if (rows.isEmpty() || widthPx <= 1 || heightPx <= 1) return null
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val size = minOf(widthPx, heightPx).toFloat()
        val left = (widthPx - size) / 2f
        val top = (heightPx - size) / 2f
        val stroke = max(4f, size * 0.22f)
        val rect = RectF(left + stroke / 2, top + stroke / 2, left + size - stroke / 2, top + size - stroke / 2)
        val track = paint(palette.outlineVariant, stroke, false)
        canvas.drawArc(rect, 0f, 360f, false, track)
        var start = -90f
        rows.forEach { row ->
            val sweep = (row.percentage.coerceIn(0f, 1f) * 360f).coerceAtLeast(if (row.percentage > 0f) 1f else 0f)
            if (sweep > 0f) {
                canvas.drawArc(rect, start, sweep, false, paint(row.color, stroke, false))
                start += sweep
            }
        }
        return bitmap
    }

    fun scoreScale(
        score: Int,
        palette: WidgetPalette,
        widthPx: Int,
        heightPx: Int,
    ): Bitmap? {
        if (widthPx <= 1 || heightPx <= 1) return null
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val gap = max(1f, widthPx * 0.008f)
        val segment = (widthPx - gap * 9) / 10f
        for (index in 0 until 10) {
            val value = index + 1
            val color = when {
                value <= 4 -> palette.error
                value == 5 -> palette.onSurface
                else -> palette.secondary
            }
            val p = paint(if (value <= score) color else palette.outlineVariant)
            val left = index * (segment + gap)
            canvas.drawRoundRect(RectF(left, 0f, left + segment, heightPx.toFloat()), heightPx / 2f, heightPx / 2f, p)
        }
        return bitmap
    }

    fun progress(
        fraction: Float,
        color: Int,
        palette: WidgetPalette,
        widthPx: Int,
        heightPx: Int,
    ): Bitmap? {
        if (widthPx <= 1 || heightPx <= 1) return null
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val r = heightPx / 2f
        canvas.drawRoundRect(RectF(0f, 0f, widthPx.toFloat(), heightPx.toFloat()), r, r, paint(palette.outlineVariant))
        val filled = (widthPx * fraction.coerceIn(0f, 1f)).coerceAtLeast(if (fraction > 0f) heightPx.toFloat() else 0f)
        if (filled > 0f) canvas.drawRoundRect(RectF(0f, 0f, filled, heightPx.toFloat()), r, r, paint(color))
        return bitmap
    }
}

internal fun BigDecimal.money(currency: String): String =
    com.ivy.ui.money.formatDecimalMoney(this, currency)
