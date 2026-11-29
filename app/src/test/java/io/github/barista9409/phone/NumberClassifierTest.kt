package io.github.barista9409.phone

import io.github.barista9409.phone.screening.NumberClassifier
import io.github.barista9409.phone.update.Version
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NumberClassifierTest {
    @Test fun domesticNumbersAreNotInternational() {
        assertFalse(NumberClassifier.classify("09012345678", "JP").international)
        assertFalse(NumberClassifier.classify("03-1234-5678", "JP").international)
        assertFalse(NumberClassifier.classify("+81 90 1234 5678", "JP").international)
        assertFalse(NumberClassifier.classify("0120-123-456", "JP").international)
        assertFalse(NumberClassifier.classify("110", "JP").international)
    }

    @Test fun foreignNumbersAreInternational() {
        val us = NumberClassifier.classify("+1 202 555 0100", "JP")
        assertTrue(us.international)
        assertEquals(1, us.countryCode)
        assertEquals("US", us.region)
        assertTrue(NumberClassifier.classify("+44 20 7946 0000", "JP").international)
        assertTrue(NumberClassifier.classify("+855 12 345 678", "JP").international)
        // 日本の国際電話の識別番号 010
        val viaIdd = NumberClassifier.classify("010 1 202 555 0100", "JP")
        assertTrue(viaIdd.international)
        assertEquals("+12025550100", viaIdd.e164)
    }

    @Test fun internationalFormsAreAlwaysForeign() {
        // + で始まり +81 以外は、番号の形が正しくなくても海外
        assertTrue(NumberClassifier.classify("+1", "JP").international)
        assertTrue(NumberClassifier.classify("+12345", "JP").international)
        assertTrue(NumberClassifier.classify("+999 123 456", "JP").international) // 存在しない国番号
        assertTrue(NumberClassifier.classify("+8869 1234 5678", "JP").international) // 台湾
        // 00 / 010 で始まる国際形式
        assertTrue(NumberClassifier.classify("0012025550100", "JP").international)
        assertTrue(NumberClassifier.classify("010442079460000", "JP").international)
        // 日本の番号は、どの形でも国内
        assertFalse(NumberClassifier.classify("+81 3 1234 5678", "JP").international)
        assertFalse(NumberClassifier.classify("+8190", "JP").international)
        assertFalse(NumberClassifier.classify("0081312345678", "JP").international)
        assertFalse(NumberClassifier.classify("050-1234-5678", "JP").international)
        assertFalse(NumberClassifier.classify("0570-000-000", "JP").international)
        assertFalse(NumberClassifier.classify("0800-123-4567", "JP").international)
        assertFalse(NumberClassifier.classify("184", "JP").international)
    }

    @Test fun unknownOrHiddenIsNotInternational() {
        assertFalse(NumberClassifier.classify(null, "JP").international)
        assertFalse(NumberClassifier.classify("", "JP").international)
        assertFalse(NumberClassifier.classify("anonymous", "JP").international)
    }

    @Test fun homeRegionIsRespected() {
        assertFalse(NumberClassifier.classify("+1 202 555 0100", "US").international)
        assertTrue(NumberClassifier.classify("+81 90 1234 5678", "US").international)
    }

    @Test fun normalizeGivesE164() {
        assertEquals("+12025550100", NumberClassifier.normalize("+1 (202) 555-0100", "JP"))
    }

    @Test fun versionCompare() {
        assertTrue(Version.compare("v0.2.0", "0.1.9") > 0)
        assertTrue(Version.compare("v1.0.0", "1.0.0") == 0)
        assertTrue(Version.compare("0.1.10", "0.1.9") > 0)
        assertTrue(Version.compare("0.1.0", "0.1.1") < 0)
        assertTrue(Version.compare("bad", "0.1.0") < 0)
    }
}
