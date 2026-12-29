package io.github.aedev.flow.auth.cookies

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class CookieJarTest {
    private val jar = CookieJar.parse("SID=s1; SAPISID=SAPI-123; __Secure-3PSIDTS=old; SIDCC=c1; PREF=f6=40000000")

    @Test
    fun parsesACookieHeaderAndKeepsValuesWithEquals() {
        assertEquals("s1", jar["SID"])
        assertEquals("f6=40000000", jar["PREF"])
        assertEquals("SID=s1; SAPISID=SAPI-123; __Secure-3PSIDTS=old; SIDCC=c1; PREF=f6=40000000", jar.header())
    }

    @Test
    fun skipsBrokenParts() {
        assertEquals(setOf("A", "B"), CookieJar.parse("A=1; ; =x; junk; B=2").names)
    }

    @Test
    fun sapisidPrefersTheLegacyNameThenThe3pThenThe1pVariant() {
        assertEquals("SAPI-123", jar.sapisid())
        assertEquals("three", CookieJar.parse("__Secure-1PAPISID=one; __Secure-3PAPISID=three").sapisid())
        assertEquals("one", CookieJar.parse("SAPISID=; __Secure-1PAPISID=one").sapisid())
        assertNull(CookieJar.parse("SID=s1").sapisid())
    }

    @Test
    fun mergesOnlyRotatingCookiesTheSessionAlreadyHas() {
        val merged =
            jar.mergeRefreshed(
                listOf(
                    "__Secure-3PSIDTS=new; Domain=.youtube.com; Path=/; Secure; HttpOnly",
                    "SID=hijack; Domain=.youtube.com",
                    "__Secure-1PSIDTS=added; Domain=.youtube.com",
                ),
            )

        assertEquals("new", merged["__Secure-3PSIDTS"])
        assertEquals("s1", merged["SID"])
        assertNull(merged["__Secure-1PSIDTS"])
    }

    @Test
    fun ignoresDeletionsSoOneOddResponseCannotSignOut() {
        val merged = jar.mergeRefreshed(listOf("SIDCC=; Max-Age=0", "__Secure-3PSIDTS=gone; Max-Age=0"))

        assertSame(jar, merged)
    }

    @Test
    fun neverPrintsValues() {
        val text = jar.toString()

        assertTrue("SID" in text)
        assertFalse("SAPI-123" in text)
        assertFalse("s1" in text)
    }
}
