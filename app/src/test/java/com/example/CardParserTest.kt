package com.example

import com.example.cardscan.ScannedCard
import com.example.cardscan.parseCardText
import org.junit.Assert.assertEquals
import org.junit.Test

class CardParserTest {
    @Test fun fullCard() {
        val c = parseCardText(
            "Anu Menon\nSenior Dermatologist\nVelantis Dermatology\n+91 98765 43210\nanu@velantis.in\nwww.velantis.in"
        )
        assertEquals("Anu", c.firstName); assertEquals("Menon", c.lastName)
        assertEquals("Senior Dermatologist", c.jobTitle); assertEquals("Velantis Dermatology", c.company)
        assertEquals(listOf("+91 98765 43210"), c.phones)
        assertEquals("anu@velantis.in", c.email); assertEquals("www.velantis.in", c.website)
    }

    @Test fun mobileComesBeforeLandline() {
        val c = parseCardText("Ravi Kumar\nSaravana Traders\nTel: 044 2345 6789\nM: 98765 43210")
        assertEquals(2, c.phones.size)
        assertEquals("98765 43210", c.phones[0])
        assertEquals("044 2345 6789", c.phones[1])
    }

    @Test fun companyOnlyCardHasNoName() {
        val c = parseCardText("Sri Sai Enterprises\n98765 43210\ninfo@srisai.in")
        assertEquals("", c.firstName); assertEquals("", c.lastName)
        assertEquals("Sri Sai Enterprises", c.company)
    }

    @Test fun singleWordName() {
        val c = parseCardText("Murugan\nAcme Pvt Ltd\n98765 43210")
        assertEquals("Murugan", c.firstName); assertEquals("", c.lastName)
    }

    @Test fun labelPrefixesAreStripped() {
        val c = parseCardText("Email: a@b.com\nWeb: https://x.in")
        assertEquals("a@b.com", c.email); assertEquals("https://x.in", c.website)
    }

    @Test fun emailWithStrayOcrSpacesIsRepaired() {
        val c = parseCardText("Priya Raghavan\npriya @ sunrisemedicals. in")
        assertEquals("priya@sunrisemedicals.in", c.email)
        assertEquals("Priya", c.firstName)
    }

    @Test fun addressLinesAreNotTakenAsAName() {
        val c = parseCardText("Near Gokulam Speciality\nNo 12, Anna Nagar Main Road\nChennai 600040\nKumar S\nSNR Gas Agency")
        assertEquals("Kumar", c.firstName); assertEquals("S", c.lastName)
        assertEquals("SNR Gas Agency", c.company)
    }

    @Test fun trailingPunctuationIsTrimmed() {
        val c = parseCardText("Kumar\nCity Hospital,")
        assertEquals("City Hospital", c.company)
    }

    @Test fun nameNextToTheTitleBeatsAnEarlierTagline() {
        val c = parseCardText("The Global Green Export\nSNR TRADERS\nA. Sukanya\nProprietor\n877 893 2613")
        assertEquals("A.", c.firstName); assertEquals("Sukanya", c.lastName)
        assertEquals("SNR TRADERS", c.company); assertEquals("Proprietor", c.jobTitle)
    }

    @Test fun doctorPrefixIsPartOfTheNameNotTheTitle() {
        val c = parseCardText("Dr. Anu Menon\nMBBS, MD (Derm)\nVelantis Clinic\n98765 43210")
        assertEquals("Anu", c.firstName); assertEquals("Menon", c.lastName)
        assertEquals("Velantis Clinic", c.company)
    }

    @Test fun phoneSharingALineWithAnEmailIsKept() {
        val c = parseCardText("Anu Menon\nM: 98765 43210 | anu@x.in")
        assertEquals(listOf("98765 43210"), c.phones); assertEquals("anu@x.in", c.email)
    }

    @Test fun companyAndTitleLinesWithAddressWordsAreKept() {
        val c = parseCardText("Anu Menon\nHead - Sales, India\nAcme India Pvt Ltd\n98765 43210")
        assertEquals("Acme India Pvt Ltd", c.company); assertEquals("Head - Sales, India", c.jobTitle)
    }

    @Test fun emptyTextGivesEmptyCard() {
        assertEquals(ScannedCard(), parseCardText(""))
    }
}
