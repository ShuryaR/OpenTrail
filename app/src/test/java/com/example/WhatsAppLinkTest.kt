package com.example

import com.example.util.whatsAppDigits
import com.example.util.whatsAppUri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WhatsAppLinkTest {
    @Test fun tenDigitIndianNumberGetsCountryCode() = assertEquals("917904183832", whatsAppDigits("7904183832"))
    @Test fun formattedPlus91Number() = assertEquals("917904183832", whatsAppDigits("+91 79041 83832"))
    @Test fun alreadyWithCountryCode() = assertEquals("917904183832", whatsAppDigits("917904183832"))
    @Test fun leadingZeroLocalNumber() = assertEquals("917904183832", whatsAppDigits("07904183832"))
    @Test fun otherCountryKeepsItsCode() = assertEquals("14155550123", whatsAppDigits("+1 (415) 555-0123"))
    @Test fun blankIsNull() { assertNull(whatsAppDigits("")); assertNull(whatsAppDigits(null)); assertNull(whatsAppDigits("  ")) }
    @Test fun ussdCodeIsNull() = assertNull(whatsAppDigits("*123#"))
    @Test fun tooShortIsNull() = assertNull(whatsAppDigits("12345"))
    @Test fun uriUsesWaMe() = assertEquals("https://wa.me/917904183832", whatsAppUri("79041 83832"))
    @Test fun uriIsNullWhenNoNumber() = assertNull(whatsAppUri("abc"))
}
