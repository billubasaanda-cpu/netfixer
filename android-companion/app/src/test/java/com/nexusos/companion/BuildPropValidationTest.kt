package com.nexusos.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BuildPropValidationTest {
    @Test
    fun detectsMalformedBuildPropLines() {
        val sample = listOf(
            "# comment",
            "ro.crdroid.version=11.0",
            "malformed_line_without_equals",
            "ro.build.type=user"
        )
        val malformed = sample.filter { line ->
            val trimmed = line.trim()
            trimmed.isNotEmpty() && !trimmed.startsWith("#") && trimmed.indexOf('=') <= 0
        }
        assertEquals(1, malformed.size)
        assertTrue(malformed.first() == "malformed_line_without_equals")
    }
}
