package com.marco.nuvox.data

import org.junit.Assert.assertEquals
import org.junit.Test

class CatalogCountryTest {
    @Test fun normalizesSavedCountryAndUsesPreviousDefaultForInvalidValues() {
        assertEquals("MX", catalogCountryCode(" mx "))
        assertEquals("ES", catalogCountryCode("es"))
        assertEquals("AR", catalogCountryCode("ar\""))
        assertEquals("AR", catalogCountryCode(""))
    }
}
