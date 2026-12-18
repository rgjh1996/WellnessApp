package sg.edu.nus.iss.wellness                                // Test the same input helpers as the app.

import java.util.Locale                                        // Exercise different device settings.
import org.junit.Assert.assertEquals                           // Compare displayed and stored numbers.
import org.junit.Assert.assertNull                             // Check invalid input.
import org.junit.Test                                          // Run with the Android unit tests.

class EditableNumberTest {                                     // Author: ryan. Exercise local number formats.
    @Test fun fractionalHoursRoundTrip() {                     // Editing an existing value keeps the original hours.
        assertEquals("7.5", 7.5.forInput(Locale.US))           // English uses a dot.
        assertEquals("7,5", 7.5.forInput(Locale.GERMANY))      // German uses a comma.
        assertEquals(7.5, "7,5".asHours())                     // Send a number after editing.
        assertEquals(7.5, "7.5".asHours())                     // Accept a dot on either keyboard.
    }                                                          // End fractional values.

    @Test fun noThousandsSeparatorInInputs() {                 // Grouping marks would break integer parsing.
        assertEquals("1440", 1440.forInput(Locale.US))         // Maximum daily exercise minutes.
        assertEquals("10000", 10000.forInput(Locale.GERMANY))  // Maximum meal estimate.
        assertEquals("8", 8.0.forInput(Locale.GERMANY))        // Avoid an unnecessary decimal part.
    }                                                          // End editable whole numbers.

    @Test fun rejectAmbiguousOrMissingHours() {                // Let the screen show validation feedback.
        assertNull("7,5.1".asHours())                          // Mixed separators are invalid.
        assertNull("".asHours())                               // An empty value is missing.
    }                                                          // End invalid values.
}                                                              // End input tests.
