package com.labcamera.android.storage

import com.labcamera.android.data.NamePattern
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class FileNameGeneratorTest {
    private val instant = Instant.parse("2026-12-23T08:34:56.123Z")

    @Test fun sampleIdAndNumberArePreserved() {
        val id = FileNameGenerator.safeId("20261223-7#")
        assertEquals("20261223-7#", id)
        assertEquals("DCIM/LabCamera/20261223-7#/", FileNameGenerator.directory(id))
        assertEquals("20261223-7#_001.jpg", FileNameGenerator.name(id, NamePattern.SEQUENCE, 1, instant))
        assertEquals("20261223-7#_1000.jpg", FileNameGenerator.name(id, NamePattern.SEQUENCE, 1000, instant))
    }

    @Test fun unsafeAndReservedPathComponentsAreDistinct() {
        val a = FileNameGenerator.safeId("AB/C")
        val b = FileNameGenerator.safeId("AB:C")
        assertNotEquals(a, b)
        assertNotEquals(a, FileNameGenerator.safeId(a))
        assertFalse(a.contains('/'))
        assertFalse(b.contains(':'))
        assertFalse(FileNameGenerator.safeId("..").startsWith("."))
        assertNotEquals("CON", FileNameGenerator.safeId("CON"))
        assertNotEquals("NUL.txt", FileNameGenerator.safeId("NUL.txt"))
        assertEquals("样品-1#", FileNameGenerator.safeId("样品-1#"))
    }

    @Test fun longUnicodeIsBounded() {
        val raw = "试".repeat(120)
        val safe = FileNameGenerator.safeId(raw)
        assertTrue(safe.toByteArray(Charsets.UTF_8).size <= 114)
        assertFalse(safe.contains('\uFFFD'))
        assertNotEquals(FileNameGenerator.safeId(raw), FileNameGenerator.safeId("试".repeat(119) + "验"))
    }

    @Test fun timePatternsAndParsing() {
        val safe = "LAB#"
        assertEquals("LAB#_20261223_083456_123.jpg",
            FileNameGenerator.name(safe, NamePattern.TIME, 2, instant, ZoneOffset.UTC))
        val combined = FileNameGenerator.name(safe, NamePattern.BOTH, 2, instant, ZoneOffset.UTC)
        assertEquals("LAB#_20261223_083456_123_002.jpg", combined)
        assertEquals(2L, FileNameGenerator.serialFromName(safe, combined))
        assertEquals(1234L, FileNameGenerator.serialFromName(safe, "LAB#_1234.jpg"))
        assertEquals(1L, FileNameGenerator.serialFromName(safe, "LAB#_001 (1).jpg"))
        assertNull(FileNameGenerator.serialFromName(safe, "LAB#_20261223_083456_123.jpg"))
        assertNull(FileNameGenerator.serialFromName(safe, "other_001.jpg"))
    }

    @Test fun validationRejectsBlankControlAndOversize() {
        assertFalse(FileNameGenerator.validId("   "))
        assertFalse(FileNameGenerator.validId("A\nB"))
        assertFalse(FileNameGenerator.validId("A".repeat(121)))
        assertTrue(FileNameGenerator.validId(" JL-708P# "))
    }
}
