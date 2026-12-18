package sg.edu.nus.iss.wellness                                                                  // Chart shared by Home, Meals and Screen time.

import android.content.Context                                                                   // Resolve colours and dimensions.
import android.graphics.Canvas                                                                   // Draw on the Android view.
import android.graphics.Paint                                                                    // Render smooth text, bars and lines.
import android.util.AttributeSet                                                                 // Allow the chart in an XML layout.
import android.view.View                                                                         // Use the standard Android drawing lifecycle.
import java.text.DecimalFormat                                                                   // Display fractions only where needed.

class WeekChartView @JvmOverloads constructor(                                                   // Author ryan. One column per day, oldest first.
    context: Context, attrs: AttributeSet? = null                                                // Accept XML and programmatic construction.
) : View(context, attrs) {                                                                       // Draw the whole week as one accessible view.
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG)                                               // Reuse the same drawing tools on every frame.
    private val dp = resources.displayMetrics.density                                            // Convert dp to pixels.
    private val muted = context.getColor(R.color.muted)                                          // Day labels and values.
    private val guide = context.getColor(R.color.line)                                           // Faint reference lines.
    private val number = DecimalFormat("0.##")                                                   // Keep fractional hours.
    private var labels = emptyList<String>()                                                     // Hold the seven day names.
    private var readings = emptyList<Float?>()                                                   // Keep missing days distinct from zero.
    private var amounts = emptyList<String>()                                                    // Format values once when data arrives.
    private var accent = 0                                                                       // Use the selected metric colour.
    private var connected = false                                                                // Screen time uses a line instead of bars.

    fun show(                                                                                    // Display one week of measurements.
        days: List<String>, values: List<Float?>,                                                // Day labels and readings.
        color: Int, unit: String, line: Boolean = false                                          // Draw bars unless requested otherwise.
    ) {                                                                                          // Prepare the view for drawing.
        labels = days                                                                            // The activity decides the day order.
        readings = values                                                                        // Preserve gaps in the data.
        amounts = values.map { if (it == null) "–" else number.format(it) }                      // Use a dash for missing data.
        accent = color                                                                           // Match the metric icon.
        connected = line                                                                         // Choose chart style.
        contentDescription = days.indices.joinToString(". ") { i ->                              // Let a screen reader announce the full week.
            val value = if (values[i] == null) context.getString(R.string.no_entry)              // Missing data.
                else "${amounts[i]} $unit"                                                       // Include units for measured values.
            "${days[i]} $value"                                                                  // Pair the day and value.
        }                                                                                        // End spoken description.
        invalidate()                                                                             // Redraw when the user switches metrics.
    }                                                                                            // End chart refresh.

    override fun onDraw(canvas: Canvas) {                                                        // Fit both narrow phones and wide landscape windows.
        super.onDraw(canvas)                                                                     // Paint the background first.
        if (labels.isEmpty()) return                                                             // Wait for the initial data.
        val column = width.toFloat() / labels.size                                               // Reserve equal space for every day.
        pen.textAlign = Paint.Align.CENTER                                                       // Centre values over their marks.
        pen.textSize = 12 * dp                                                                   // Start at a legible size.
        val widestDay = labels.maxOf { pen.measureText(it) }                                     // Find the widest day label.
        val widestValue = amounts.maxOf { pen.measureText(it) }                                  // Measure the longest value.
        val longest = maxOf(widestDay, widestValue)                                              // Reserve room for both.
        if (longest > column - 2 * dp) pen.textSize *= (column - 2 * dp) / longest               // Avoid clipping on small screens.
        val top = 26 * dp                                                                        // Leave room for the largest number.
        val base = height - 27 * dp                                                              // Reserve the day labels.
        val maximum = readings.filterNotNull().maxOrNull()?.coerceAtLeast(1f) ?: 1f              // Use a zero-based scale.
        pen.strokeWidth = dp                                                                     // Thin horizontal guides.
        pen.color = guide                                                                        // Keep guides in the background.
        for (step in 0..2) {                                                                     // Show the baseline, midpoint and upper bound.
            val y = base - (base - top) * step / 2                                               // Space each guide evenly.
            canvas.drawLine(0f, y, width.toFloat(), y, pen)                                      // Span the week.
        }                                                                                        // End guides.
        var lastY: Float? = null                                                                 // A missing point interrupts the line.
        for (i in labels.indices) {                                                              // Draw each day.
            val x = (i + 0.5f) * column                                                          // Centre the mark.
            val value = readings[i]                                                              // Look up the reading.
            val y = base - (value ?: 0f) / maximum * (base - top)                                // Convert the reading to a vertical position.
            pen.color = accent                                                                   // Use one colour for this metric.
            if (value != null && connected) {                                                    // Only connect consecutive observations.
                pen.strokeWidth = 2.5f * dp                                                      // Make the line distinct from the guides.
                if (lastY != null) canvas.drawLine(x - column, lastY, x, y, pen)                 // Join adjacent days.
                canvas.drawCircle(x, y, 4 * dp, pen)                                             // Mark each measurement.
            } else if (value != null && value > 0) {                                             // Leave missing and zero-height bars empty.
                val half = minOf(12 * dp, column * 0.28f)                                        // Keep a gap between bars.
                canvas.drawRoundRect(x - half, y, x + half, base, 6 * dp, 6 * dp, pen)           // Round each bar.
            }                                                                                    // End measurement.
            lastY = if (value == null) null else y                                               // Remember whether this point can be connected.
        }                                                                                        // End marks.
        pen.color = muted                                                                        // Use high contrast in both themes.
        for (i in labels.indices) {                                                              // Label each point or bar above its value.
            val x = (i + 0.5f) * column                                                          // Centre text over the reading.
            val y = if (connected) top else base - (readings[i] ?: 0f) / maximum * (base - top)  // Avoid crossing a line.
            canvas.drawText(amounts[i], x, y - 8 * dp, pen)                                      // Show the reading or a dash.
            canvas.drawText(labels[i], x, height - 4 * dp, pen)                                  // Show the short day name.
        }                                                                                        // End labels.
    }                                                                                            // End drawing.
}                                                                                                // End weekly chart.
