package com.lightdecoder.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The place in an iPhone's "Current Location.loc.vcf". */
class SharedLocationTest {

    private fun vcard(url: String, name: String = "Current Location") =
        "BEGIN:VCARD\r\nVERSION:3.0\r\nPRODID:-//Apple Inc.//iPhone OS 18.0//EN\r\nN:;$name;;;\r\nFN:$name\r\n" +
            "item1.URL;type=pref:$url\r\nitem1.X-ABLabel:map url\r\nEND:VCARD\r\n"

    @Test
    fun thePlaceIsReadFromTheMapsAddress() {
        val expected = SharedLocation.Place(40.7484, -73.9857, "Current Location")
        // The commas escaped, as a contact file has them, or not, or as a web address has them.
        assertEquals(expected, SharedLocation.parse(vcard("http://maps.apple.com/?ll=40.7484\\,-73.9857&q=40.7484\\,-73.9857")))
        assertEquals(expected, SharedLocation.parse(vcard("https://maps.apple.com/?q=Here&ll=40.7484,-73.9857")))
        assertEquals(expected, SharedLocation.parse(vcard("https://maps.apple.com/place?coordinate=40.7484%2C-73.9857&name=X")))
        assertEquals(expected, SharedLocation.parse(vcard("https://maps.apple.com/?q=40.7484,-73.9857")))
        // A long line goes on in the next.
        assertEquals(expected, SharedLocation.parse(vcard("https://maps.apple.com/?ll=40.7484,-73\r\n .9857")))
    }

    @Test
    fun aFileWithNoValidPlaceGivesNone() {
        assertNull(SharedLocation.parse(""))
        assertNull(SharedLocation.parse(vcard("https://maps.apple.com/?q=Coffee")))
        assertNull(SharedLocation.parse(vcard("https://maps.apple.com/?ll=91.0,10.0")))
        assertNull(SharedLocation.parse(vcard("https://maps.apple.com/?ll=10.0,181.0")))
        assertNull(SharedLocation.parse(vcard("https://maps.apple.com/?ll=%ZZ")))
    }

    @Test
    fun theMapIsOpenedWithAnAddressMadeHere() {
        val place = SharedLocation.Place(40.7484, -73.9857, "Joe's (work) & co")
        assertEquals("geo:40.748400,-73.985700?q=40.748400,-73.985700(Joe%27s%20%28work%29%20%26%20co)", place.geoUri())
        assertEquals("geo:1.000000,2.000000?q=1.000000,2.000000", SharedLocation.Place(1.0, 2.0, "").geoUri())
        assertEquals("https://www.google.com/maps/search/?api=1&query=40.748400%2C-73.985700", place.webUri())
    }

    @Test
    fun aLocationIsToldFromAnOrdinaryContact() {
        assertTrue(SharedLocation.isLocation("text/x-vlocation", "x"))
        assertTrue(SharedLocation.isLocation("text/vcard", "Current Location.loc.vcf"))
        assertFalse(SharedLocation.isLocation("text/vcard", "Bob.vcf"))
        assertFalse(SharedLocation.isLocation("image/jpeg", "a.jpg"))
        assertEquals("Current Location", SharedLocation.title("Current Location.loc.vcf"))
        assertEquals("", SharedLocation.title(""))
    }
}
