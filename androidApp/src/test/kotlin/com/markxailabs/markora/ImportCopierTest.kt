package com.markxailabs.markora

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportCopierTest {
    @Test fun onlyContentSchemeIsShareable() {
        assertTrue(isShareableScheme("content"))
        for (s in listOf("file", "FILE", "android.resource", "http", "CONTENT", "", null)) {
            assertFalse("scheme $s must be refused", isShareableScheme(s))
        }
    }
}
