package com.example.network

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

data class JwtSelfTestResult(
    val passed: Boolean,
    val encodedHeader: String,
    val maskedTokenPreview: String,
    val tamperRejected: Boolean,
    val detail: String,
)

/**
 * RFC 7519 / 2C2P PGW HS256 JSON Web Token (JWT) generator & verifier.
 * Reference: https://developer.2c2p.com/docs/json-web-tokens-jwt#section-generate-jwt-token
 *
 * - Header: {"alg":"HS256","typ":"JWT"} -> eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9
 * - Encoding: RFC 4648 Section 5 Base64URL without padding
 * - Signature: HMAC-SHA256 over "<encodedHeader>.<encodedPayload>" verified in constant time
 * - Never logs raw secrets, payment tokens, or customer tokens.
 */
object PgwJwtSigner {
    private const val HMAC_ALGORITHM = "HmacSHA256"
    private const val JWT_HEADER_JSON = """{"alg":"HS256","typ":"JWT"}"""
    private const val CLOCK_SKEW_SECONDS = 60L
    const val EXPECTED_HEADER_B64 = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9"

    private val BASE64_URL_ALPHABET =
        "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_".toCharArray()

    private val BASE64_URL_DECODE_TABLE = IntArray(128) { -1 }.apply {
        BASE64_URL_ALPHABET.forEachIndexed { index, ch ->
            this[ch.code] = index
        }
    }

    /**
     * Generates a compact HS256 JWT token string ("<header>.<payload>.<signature>") from a JSONObject.
     */
    fun generateJwtToken(payload: JSONObject, secretKey: String): String =
        signPayload(payload.toString(), secretKey)

    /**
     * Generates a 2C2P API request envelope {"payload":"<jwt>"} from a JSONObject.
     */
    fun createSignedEnvelope(payload: JSONObject, secretKey: String): JwtPayloadEnvelope =
        JwtPayloadEnvelope(payload = generateJwtToken(payload, secretKey))

    /**
     * Signs a UTF-8 JSON payload string using HS256 (HMAC-SHA256) per the 2C2P JWT specification.
     */
    fun signPayload(payloadJson: String, secretKey: String): String {
        require(secretKey.isNotBlank()) { "2C2P Merchant Secret Key is required." }
        require(payloadJson.isNotBlank()) { "JWT payload JSON cannot be blank." }

        val encodedHeader = base64UrlEncode(JWT_HEADER_JSON.toByteArray(StandardCharsets.UTF_8))
        val encodedBody = base64UrlEncode(payloadJson.toByteArray(StandardCharsets.UTF_8))
        val signingInput = "$encodedHeader.$encodedBody"
        val signature = hmacSha256(signingInput, secretKey)
        return "$signingInput.${base64UrlEncode(signature)}"
    }

    /**
     * Verifies the HS256 header, constant-time HMAC-SHA256 signature, and optional exp/nbf claims
     * of a 2C2P JWT response, then returns its decoded JSONObject payload.
     */
    fun decodeAndVerify(
        jwt: String,
        secretKey: String,
        nowEpochSeconds: Long = System.currentTimeMillis() / 1000L,
    ): JSONObject {
        require(secretKey.isNotBlank()) { "2C2P Merchant Secret Key is required for verification." }
        val trimmed = jwt.trim()
        val segments = trimmed.split(".")
        require(segments.size == 3 && segments.all { it.isNotEmpty() }) {
            "Malformed JWT response from 2C2P gateway."
        }

        val headerJson = JSONObject(String(base64UrlDecode(segments[0]), StandardCharsets.UTF_8))
        val alg = headerJson.optString("alg", "")
        require(alg == "HS256") { "Unsupported JWT algorithm: $alg" }

        val typ = headerJson.optString("typ", "")
        if (typ.isNotEmpty()) {
            require(typ.equals("JWT", ignoreCase = true)) { "Unsupported JWT typ header: $typ" }
        }

        val signingInput = "${segments[0]}.${segments[1]}"
        val expectedSig = hmacSha256(signingInput, secretKey)
        val receivedSig = base64UrlDecode(segments[2])
        require(MessageDigest.isEqual(expectedSig, receivedSig)) {
            "2C2P JWT response signature verification failed."
        }

        val decodedPayload = JSONObject(String(base64UrlDecode(segments[1]), StandardCharsets.UTF_8))

        if (decodedPayload.has("exp") && !decodedPayload.isNull("exp")) {
            val exp = decodedPayload.optLong("exp", Long.MIN_VALUE)
            if (exp != Long.MIN_VALUE) {
                require(nowEpochSeconds <= exp + CLOCK_SKEW_SECONDS) {
                    "2C2P JWT response has expired."
                }
            }
        }
        if (decodedPayload.has("nbf") && !decodedPayload.isNull("nbf")) {
            val nbf = decodedPayload.optLong("nbf", Long.MAX_VALUE)
            if (nbf != Long.MAX_VALUE) {
                require(nowEpochSeconds + CLOCK_SKEW_SECONDS >= nbf) {
                    "2C2P JWT response is not yet valid."
                }
            }
        }

        return decodedPayload
    }

    /**
     * Runs a local cryptographic self-test with an ephemeral 256-bit random key to confirm
     * 2C2P HS256 JWT generation, signature verification, and tamper rejection.
     * Never reads or exposes BuildConfig merchant secrets.
     */
    fun runSelfTest(): JwtSelfTestResult {
        return runCatching {
            val ephemeralBytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
            val ephemeralKey = base64UrlEncode(ephemeralBytes)
            val sampleClaims = JSONObject().apply {
                put("merchantID", "JT01")
                put("invoiceNo", "SELFTEST001")
                put("description", "2C2P HS256 Verification")
                put("amount", 0.0)
                put("currencyCode", "SGD")
                put("tokenizeOnly", true)
            }

            val token = generateJwtToken(sampleClaims, ephemeralKey)
            val parts = token.split(".")
            require(parts.size == 3 && parts[0] == EXPECTED_HEADER_B64) {
                "Unexpected JWT header encoding."
            }

            val verified = decodeAndVerify(token, ephemeralKey)
            require(verified.optString("invoiceNo") == "SELFTEST001") {
                "Decoded claim mismatch."
            }

            // Flip one character in payload segment and verify signature verification rejects it
            val mutatedPayload = (if (parts[1].first() == 'A') 'B' else 'A') + parts[1].drop(1)
            val tamperedToken = "${parts[0]}.$mutatedPayload.${parts[2]}"
            val tamperRejected = runCatching { decodeAndVerify(tamperedToken, ephemeralKey) }.isFailure
            require(tamperRejected) { "Tampered JWT was not rejected." }

            val maskedPreview = "${parts[0]}.${parts[1].take(12)}… .${parts[2].take(10)}…"
            JwtSelfTestResult(
                passed = true,
                encodedHeader = parts[0],
                maskedTokenPreview = maskedPreview,
                tamperRejected = true,
                detail = "HS256 header, HMAC-SHA256 signature & tamper check verified.",
            )
        }.getOrElse { err ->
            JwtSelfTestResult(
                passed = false,
                encodedHeader = "",
                maskedTokenPreview = "",
                tamperRejected = false,
                detail = err.message ?: "JWT signer self-test failed.",
            )
        }
    }

    internal fun base64UrlEncode(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        val out = StringBuilder(((bytes.size + 2) / 3) * 4)
        var i = 0
        while (i < bytes.size) {
            val b0 = bytes[i].toInt() and 0xFF
            val hasB1 = i + 1 < bytes.size
            val hasB2 = i + 2 < bytes.size
            val b1 = if (hasB1) bytes[i + 1].toInt() and 0xFF else 0
            val b2 = if (hasB2) bytes[i + 2].toInt() and 0xFF else 0

            out.append(BASE64_URL_ALPHABET[b0 ushr 2])
            out.append(BASE64_URL_ALPHABET[((b0 and 0x03) shl 4) or (b1 ushr 4)])
            if (hasB1) {
                out.append(BASE64_URL_ALPHABET[((b1 and 0x0F) shl 2) or (b2 ushr 6)])
            }
            if (hasB2) {
                out.append(BASE64_URL_ALPHABET[b2 and 0x3F])
            }
            i += 3
        }
        return out.toString()
    }

    internal fun base64UrlDecode(input: String): ByteArray {
        val clean = input.trimEnd('=')
        if (clean.isEmpty()) return ByteArray(0)
        require(clean.length % 4 != 1) { "Invalid Base64URL length." }

        val out = ByteArrayOutputStream((clean.length * 3) / 4)
        var i = 0
        while (i < clean.length) {
            val c0 = decodeChar(clean[i])
            val c1 = decodeChar(clean[i + 1])
            val hasC2 = i + 2 < clean.length
            val hasC3 = i + 3 < clean.length
            val c2 = if (hasC2) decodeChar(clean[i + 2]) else 0
            val c3 = if (hasC3) decodeChar(clean[i + 3]) else 0

            out.write(((c0 shl 2) or (c1 ushr 4)) and 0xFF)
            if (hasC2) {
                out.write((((c1 and 0x0F) shl 4) or (c2 ushr 2)) and 0xFF)
            }
            if (hasC3) {
                out.write((((c2 and 0x03) shl 6) or c3) and 0xFF)
            }
            i += 4
        }
        return out.toByteArray()
    }

    private fun decodeChar(ch: Char): Int {
        val code = ch.code
        require(code in 0 until 128) { "Invalid Base64URL character." }
        val value = BASE64_URL_DECODE_TABLE[code]
        require(value >= 0) { "Invalid Base64URL character." }
        return value
    }

    private fun hmacSha256(data: String, secret: String): ByteArray {
        val mac = Mac.getInstance(HMAC_ALGORITHM)
        val keySpec = SecretKeySpec(secret.toByteArray(StandardCharsets.UTF_8), HMAC_ALGORITHM)
        mac.init(keySpec)
        return mac.doFinal(data.toByteArray(StandardCharsets.UTF_8))
    }
}
