package sg.edu.nus.iss.wellness                                                // Number fields used across the app.

import java.math.BigDecimal                                                    // Keep exact digits without grouping.
import java.text.DecimalFormatSymbols                                          // Find the local decimal separator.
import java.util.Locale                                                        // Use the device setting by default.

internal fun Number.forInput(locale: Locale = Locale.getDefault()): String {   // Author: ryan. Format editable numbers.
    val separator = DecimalFormatSymbols.getInstance(locale).decimalSeparator  // Follow the keyboard.
    val plain = BigDecimal(toString()).stripTrailingZeros().toPlainString()    // No grouping or exponent.
    return if (separator == ',') plain.replace('.', ',') else plain            // Fields allow digits, dots and commas.
}                                                                              // End input formatting.

internal fun String.asHours(): Double? = replace(',', '.').toDoubleOrNull()    // Parse either separator for the API.
