package com.ireddragonicy.konabessnext.ui.compose.gpu

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.github.mikephil.charting.charts.LineChart
import com.github.mikephil.charting.components.Legend
import com.github.mikephil.charting.components.XAxis
import com.github.mikephil.charting.components.YAxis
import com.github.mikephil.charting.data.Entry
import com.github.mikephil.charting.data.LineData
import com.github.mikephil.charting.data.LineDataSet
import com.github.mikephil.charting.formatter.ValueFormatter
import com.ireddragonicy.konabessnext.model.gpu.GpuSample

/**
 * MPAndroidChart wrapper for the GPU stability screen.
 *
 * Two series are drawn:
 *  - **Cur MHz** on the left axis (Adreno clock in MHz, locked to min/max of the candidate set)
 *  - **Temp °C** on the right axis (0..100 °C)
 *
 * Both series use highly saturated colours so they remain readable in either
 * light or dark theme. Labels and unit formatters come from string resources
 * so they localize properly.
 */
@Composable
fun GpuStabilityChart(
    samples: List<GpuSample>,
    primaryColor: Color,
    secondaryColor: Color,
    accentColor: Color,
    surfaceColor: Color,
    onSurfaceColor: Color,
    gridColor: Color,
    minFreqHz: Long?,
    maxFreqHz: Long?,
    freqLegend: String,
    tempLegend: String,
    freqAxisFmt: (Int) -> String,
    secondsAxisFmt: (Int) -> String,
    modifier: Modifier = Modifier,
) {
    val freqLineColor = primaryColor.toArgb()
    val tempLineColor = accentColor.toArgb()

    val onSurfaceMutedArgb = onSurfaceColor.copy(alpha = 0.65f).toArgb()
    val gridArgb = gridColor.copy(alpha = 0.16f).toArgb()

    // When the caller pins a candidate min/max (pinning mode) we use that as
    // the axis range. When both are null (freerun mode) we derive the range
    // from the samples themselves, with a small padding so the curve never
    // sits on the chart edge.
    val axisRange = computeFreqAxisRange(samples, minFreqHz, maxFreqHz)
    val (axisMinMhz, axisMaxMhz) = axisRange
    var lastSamples by remember { mutableStateOf<List<GpuSample>?>(null) }
    var lastAxisRange by remember { mutableStateOf<Pair<Float, Float>?>(null) }

    AndroidView(
        modifier = modifier.fillMaxWidth().height(190.dp),
        factory = { ctx ->
            LineChart(ctx).apply {
                description.isEnabled = false
                setTouchEnabled(true)
                setPinchZoom(false)
                setNoDataText("")
                isDragEnabled = true
                setScaleEnabled(false)
                legend.isEnabled = false
                xAxis.apply {
                    position = XAxis.XAxisPosition.BOTTOM
                    setDrawAxisLine(false)
                    setDrawGridLines(false)
                    textColor = onSurfaceMutedArgb
                    granularity = 1f
                    textSize = 10f
                    valueFormatter = object : ValueFormatter() {
                        override fun getFormattedValue(value: Float): String = secondsAxisFmt(value.toInt())
                    }
                }
                axisLeft.apply {
                    setDrawAxisLine(false)
                    enableGridDashedLine(8f, 8f, 0f)
                    textColor = freqLineColor
                    setGridColor(gridArgb)
                    setLabelCount(4, false)
                    axisMinimum = axisMinMhz
                    axisMaximum = axisMaxMhz
                    textSize = 10f
                    valueFormatter = object : ValueFormatter() {
                        override fun getFormattedValue(value: Float): String = freqAxisFmt(value.toInt())
                    }
                }
                axisRight.apply {
                    setDrawAxisLine(false)
                    setDrawGridLines(false)
                    setLabelCount(4, false)
                    textColor = tempLineColor
                    // Temp shares the right axis with a fixed 0..100 °C range.
                    axisMinimum = 0f
                    axisMaximum = 100f
                    textSize = 10f
                    valueFormatter = object : ValueFormatter() {
                        override fun getFormattedValue(value: Float): String = "${value.toInt()}°C"
                    }
                }
                setBackgroundColor(android.graphics.Color.TRANSPARENT)
                setExtraOffsets(4f, 6f, 4f, 6f)
            }
        },
        update = { chart ->
            var needsInvalidate = false
            if (lastAxisRange != axisRange) {
                lastAxisRange = axisRange
                chart.axisLeft.axisMinimum = axisMinMhz
                chart.axisLeft.axisMaximum = axisMaxMhz
                needsInvalidate = true
            }
            if (samples !== lastSamples) {
                lastSamples = samples
                val data = buildLineData(
                    samples = samples,
                    freqColor = freqLineColor,
                    tempColor = tempLineColor,
                    freqLegend = freqLegend,
                    tempLegend = tempLegend,
                    secondsAxisFmt = secondsAxisFmt,
                )
                chart.data = data
                chart.notifyDataSetChanged()
                chart.fitScreen()
                needsInvalidate = true
            }
            if (needsInvalidate) {
                chart.invalidate()
            }
        },
    )
}

/**
 * Resolve the (min, max) MHz range to use for the freq Y axis.
 *
 * - Pinning mode passes both `minFreqHz` and `maxFreqHz` non-null; we honor those.
 * - Freerun mode passes both null; we derive from the live samples.
 * - If samples are empty (no data yet) we fall back to a sensible default.
 */
private fun computeFreqAxisRange(
    samples: List<GpuSample>,
    minFreqHz: Long?,
    maxFreqHz: Long?,
): Pair<Float, Float> {
    if (minFreqHz != null && maxFreqHz != null) {
        return (minFreqHz / 1_000_000f) - 50f to (maxFreqHz / 1_000_000f) + 50f
    }
    val observed = samples.mapNotNull { s ->
        if (s.curFreqHz > 0L) s.curFreqHz else null
    }
    if (observed.isEmpty()) {
        // Sensible default until the first sample lands.
        return 0f to 1500f
    }
    val lo = observed.min().toFloat() / 1_000_000f
    val hi = observed.max().toFloat() / 1_000_000f
    val padding = ((hi - lo) * 0.1f).coerceAtLeast(50f)
    return (lo - padding).coerceAtLeast(0f) to (hi + padding)
}

/**
 * Builds two LineDataSets (Cur MHz + Temp °C).
 *
 * The X axis is sample-index based (one tick per second); the Y axis for
 * Cur MHz is locked to the freq range passed into the chart, while Temp uses
 * the right axis with a fixed 0..100 °C range.
 */
private fun buildLineData(
    samples: List<GpuSample>,
    freqColor: Int,
    tempColor: Int,
    freqLegend: String,
    tempLegend: String,
    secondsAxisFmt: (Int) -> String,
): LineData {
    val freqEntries = ArrayList<Entry>(samples.size)
    val tempEntries = ArrayList<Entry>(samples.size)
    samples.forEachIndexed { idx, s ->
        // cur_freq is required (always emitted); only skip when 0 to avoid
        // collapsing the line to the X axis when the device hasn't reported
        // a reading yet.
        if (s.curFreqHz > 0L) {
            freqEntries += Entry(idx.toFloat(), (s.curFreqHz / 1_000_000f))
        }
        val temp = s.temperatureC
        if (temp != null) tempEntries += Entry(idx.toFloat(), temp)
    }

    val freqSet = LineDataSet(freqEntries, freqLegend).apply {
        color = freqColor
        setCircleColor(freqColor)
        mode = LineDataSet.Mode.HORIZONTAL_BEZIER
        lineWidth = 2.2f
        setDrawFilled(true)
        fillColor = freqColor
        fillAlpha = 35
        setDrawValues(false)
        valueTextColor = freqColor
        axisDependency = YAxis.AxisDependency.LEFT
        setDrawCircles(false)
    }
    val tempSet = LineDataSet(tempEntries, tempLegend).apply {
        color = tempColor
        setCircleColor(tempColor)
        mode = LineDataSet.Mode.HORIZONTAL_BEZIER
        lineWidth = 2.2f
        setDrawFilled(true)
        fillColor = tempColor
        fillAlpha = 25
        setDrawValues(false)
        setDrawCircles(false)
        axisDependency = YAxis.AxisDependency.RIGHT
    }
    val lineData = LineData(freqSet, tempSet)
    lineData.setValueFormatter(object : ValueFormatter() {
        override fun getFormattedValue(value: Float): String = secondsAxisFmt(value.toInt())
    })
    return lineData
}