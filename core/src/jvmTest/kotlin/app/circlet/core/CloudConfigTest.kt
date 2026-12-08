package app.circlet.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class CloudConfigTest {
    private val key = "AIza" + "a".repeat(35)

    @Test fun keepsAnEmptyPortAsJavaUriDid() {
        assertEquals("https://demo.firebaseio.com:", CloudConfig("https://demo.firebaseio.com:/", key).validated().databaseUrl)
    }

    @Test fun malformedUrlsGetTheOriginalMessage() {
        val error = assertThrows(IllegalArgumentException::class.java) { CloudConfig("https://demo firebaseio.com", key).validated() }
        assertEquals("Enter a valid Firebase Realtime Database URL.", error.message)
    }

    @Test fun rejectsPortsPathsAndOtherHosts() {
        for (url in listOf("https://demo.firebaseio.com:443", "https://demo.firebaseio.com/x", "http://demo.firebaseio.com", "https://example.com")) {
            val error = assertThrows(IllegalArgumentException::class.java) { CloudConfig(url, key).validated() }
            assertEquals(url, "Enter the HTTPS Realtime Database URL from your Firebase project.", error.message)
        }
    }

    @Test fun acceptsBothFirebaseDomains() {
        assertEquals("https://a-b.europe-west1.firebasedatabase.app", CloudConfig(" https://a-b.europe-west1.firebasedatabase.app/ ", key).validated().databaseUrl)
    }
}
