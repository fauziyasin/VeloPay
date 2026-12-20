package com.example

import com.example.network.PgwJwtSigner
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PgwJwtSignerTest {

    @Test
    fun `generates exact 2C2P HS256 JWT header and verifies round-trip`() {
        val secret = "CD229682D3297390B9F66FF4020B758F4A0549F9888021459403765319260224"
        val claims = JSONObject().apply {
            put("merchantID", "JT01")
            put("invoiceNo", "1523953661")
            put("description", "item 1")
            put("amount", 1000.0)
            put("currencyCode", "SGD")
        }

        val jwt = PgwJwtSigner.generateJwtToken(claims, secret)
        val segments = jwt.split(".")

        assertEquals(3, segments.size)
        assertEquals(PgwJwtSigner.EXPECTED_HEADER_B64, segments[0])

        val decoded = PgwJwtSigner.decodeAndVerify(jwt, secret)
        assertEquals("JT01", decoded.getString("merchantID"))
        assertEquals("1523953661", decoded.getString("invoiceNo"))
        assertEquals("SGD", decoded.getString("currencyCode"))
        assertEquals(1000.0, decoded.getDouble("amount"), 0.001)
    }

    @Test
    fun `matches standard RFC 7519 HS256 test vector`() {
        // Canonical RFC 7519 / jwt.io HS256 test vector
        val payloadJson = """{"sub":"1234567890","name":"John Doe","iat":1516239022}"""
        val secret = "your-256-bit-secret"
        val expected =
            "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9." +
                "eyJzdWIiOiIxMjM0NTY3ODkwIiwibmFtZSI6IkpvaG4gRG9lIiwiaWF0IjoxNTE2MjM5MDIyfQ." +
                "SflKxwRJSMeKKF2QT4fwpMeJf36POk6yJV_adQssw5c"

        val actual = PgwJwtSigner.signPayload(payloadJson, secret)
        assertEquals(expected, actual)

        val decoded = PgwJwtSigner.decodeAndVerify(actual, secret)
        assertEquals("1234567890", decoded.getString("sub"))
    }

    @Test
    fun `rejects tampered payload and wrong secret`() {
        val secret = "test-merchant-secret-key"
        val jwt = PgwJwtSigner.signPayload("""{"merchantID":"JT01","amount":10.0}""", secret)
        val parts = jwt.split(".")

        // Tamper payload
        val tamperedPayload = PgwJwtSigner.base64UrlEncode("""{"merchantID":"JT01","amount":0.01}""".toByteArray())
        val tamperedJwt = "${parts[0]}.$tamperedPayload.${parts[2]}"

        assertThrows(IllegalArgumentException::class.java) {
            PgwJwtSigner.decodeAndVerify(tamperedJwt, secret)
        }

        // Wrong secret
        assertThrows(IllegalArgumentException::class.java) {
            PgwJwtSigner.decodeAndVerify(jwt, "wrong-secret-key")
        }
    }

    @Test
    fun `rejects alg none downgrade attack`() {
        val noneHeader = PgwJwtSigner.base64UrlEncode("""{"alg":"none","typ":"JWT"}""".toByteArray())
        val payload = PgwJwtSigner.base64UrlEncode("""{"respCode":"0000"}""".toByteArray())
        val forged = "$noneHeader.$payload.sig"

        assertThrows(IllegalArgumentException::class.java) {
            PgwJwtSigner.decodeAndVerify(forged, "any-secret")
        }
    }

    @Test
    fun `rejects expired JWT when exp claim is in the past`() {
        val secret = "expiry-test-secret"
        val claims = JSONObject().apply {
            put("respCode", "0000")
            put("exp", 1_000_000L)
        }
        val jwt = PgwJwtSigner.generateJwtToken(claims, secret)

        assertThrows(IllegalArgumentException::class.java) {
            PgwJwtSigner.decodeAndVerify(jwt, secret, nowEpochSeconds = 1_000_200L)
        }
    }

    @Test
    fun `runSelfTest passes end-to-end verification`() {
        val result = PgwJwtSigner.runSelfTest()
        assertTrue(result.passed)
        assertTrue(result.tamperRejected)
        assertEquals(PgwJwtSigner.EXPECTED_HEADER_B64, result.encodedHeader)
    }
}
