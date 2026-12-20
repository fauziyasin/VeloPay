package com.example.network

import com.ccpp.pgw.sdk.android.builder.DigitalPaymentBuilder
import com.ccpp.pgw.sdk.android.builder.TransactionResultRequestBuilder
import com.ccpp.pgw.sdk.android.callback.APIResponseCallback
import com.ccpp.pgw.sdk.android.core.PGWSDK
import com.ccpp.pgw.sdk.android.model.PaymentCode as SdkPaymentCode
import com.ccpp.pgw.sdk.android.model.api.SystemInitializationRequest
import com.ccpp.pgw.sdk.android.model.api.SystemInitializationResponse
import com.ccpp.pgw.sdk.android.model.api.TransactionResultRequest
import com.ccpp.pgw.sdk.android.model.api.TransactionResultResponse
import com.ccpp.pgw.sdk.android.model.api.TransactionStatusRequest as SdkTransactionStatusRequest
import com.ccpp.pgw.sdk.android.model.api.TransactionStatusResponse
import com.example.BuildConfig
import com.example.model.EWalletChannel
import com.example.model.SupportedCurrency
import com.example.model.TransactionStatus
import com.example.model.WalletStatus
import com.example.model.isSafeGatewayRedirectUrl
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class TokenizationInitResult(
    val invoiceNo: String,
    val paymentToken: String,
    val webPaymentUrl: String?,
    val customerToken: String,
    val tranRef: String,
    val respCode: String,
    val respDesc: String,
    val walletStatus: WalletStatus,
    val transactionStatus: TransactionStatus,
)

data class TokenizedCheckoutResult(
    val invoiceNo: String,
    val paymentToken: String,
    val webPaymentUrl: String?,
    val tranRef: String,
    val respCode: String,
    val respDesc: String,
    val transactionStatus: TransactionStatus,
)

data class GatewayInquiryResult(
    val invoiceNo: String,
    val respCode: String,
    val respDesc: String,
    val tranRef: String,
    val customerToken: String,
    val maskedAccount: String?,
    val transactionStatus: TransactionStatus,
    val walletStatus: WalletStatus,
)

data class GatewayInitResult(
    val locales: List<PgwLocaleItem>,
    val respCode: String,
    val respDesc: String,
)

/**
 * Production 2C2P PGW Android SDK (com.2c2p:pgw-sdk:4.7.1) + v4.3.1 signed JWT gateway client.
 * - Client-side SDK operations (systemInitialization, proceedTransaction via DigitalPaymentBuilder,
 *   and transactionStatus) run directly through PGWSDK.getInstance().
 * - Merchant-signed JWT backend operations (paymentToken & paymentInquiry) execute over HTTPS
 *   using BuildConfig credentials injected via AI Studio Secrets (.env).
 */
class TwoC2pGatewayClient(
    private val baseUrl: String = SANDBOX_BASE_URL,
) {
    private val merchantId: String
        get() = BuildConfig.PGW_MERCHANT_ID.trim()

    private val secretKey: String
        get() = BuildConfig.PGW_SECRET_KEY.trim()

    private val api: TwoC2pApiService by lazy {
        val moshi = Moshi.Builder()
            .addLast(KotlinJsonAdapterFactory())
            .build()

        // No body logging interceptor to guarantee merchant JWTs & customer tokens never leak to Logcat
        val client = OkHttpClient.Builder()
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(25, TimeUnit.SECONDS)
            .build()

        Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(TwoC2pApiService::class.java)
    }

    fun isConfigured(): Boolean {
        return merchantId.isNotBlank() &&
            secretKey.isNotBlank() &&
            merchantId != PLACEHOLDER_MERCHANT_ID &&
            secretKey != PLACEHOLDER_SECRET_KEY
    }

    fun isSdkInitialized(): Boolean = getSdkInstanceOrNull() != null

    fun gatewayEndpointDisplay(): String = "2C2P PGW SDK v4.7.1 • ${baseUrl.removeSuffix("/")}"

    fun generateInvoiceNo(prefix: String = "VP"): String {
        val stamp = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).format(Date())
        val suffix = UUID.randomUUID().toString().replace("-", "").take(6).uppercase(Locale.US)
        return "$prefix$stamp$suffix"
    }

    /**
     * Calls PGWSDK.getInstance().systemInitialization() to verify live 2C2P gateway availability
     * and retrieve supported locales + HTTPS flag iconUrl metadata.
     * Falls back to POST /payment/4.3/initialization if PGWSDK is not initialized (e.g. JVM tests).
     */
    suspend fun initializeGateway(): Result<GatewayInitResult> = withContext(Dispatchers.IO) {
        runCatching {
            val sdk = getSdkInstanceOrNull()
            if (sdk != null) {
                val sdkResp = sdkSystemInitialization(sdk)
                val code = sdkResp.responseCode.orEmpty().ifBlank { "9999" }
                val desc = sdkResp.responseDescription.orEmpty().ifBlank { "Unknown response" }
                val sanitizedLocales = sdkResp.initialization?.locales.orEmpty().mapNotNull { item ->
                    val localeCode = item.code?.trim().orEmpty()
                    val localeName = item.name?.trim().orEmpty()
                    if (localeCode.isBlank()) {
                        null
                    } else {
                        PgwLocaleItem(
                            code = localeCode,
                            name = localeName.ifBlank { localeCode.uppercase(Locale.US) },
                            iconUrl = sanitizeHttpsUrl(item.iconUrl),
                        )
                    }
                }
                return@runCatching GatewayInitResult(
                    locales = sanitizedLocales,
                    respCode = code,
                    respDesc = desc,
                )
            }

            // Fallback for headless JVM unit tests where Application.onCreate() has not initialized PGWSDK
            val response = api.initializeGateway(emptyMap())
            if (!response.isSuccessful) {
                error("2C2P initialization HTTP ${response.code()}: unable to fetch gateway locales.")
            }
            val body = response.body()
                ?: error("2C2P initialization returned an empty body.")
            val code = body.respCode.orEmpty().ifBlank { "9999" }
            val desc = body.respDesc.orEmpty().ifBlank { "Unknown response" }
            val sanitizedLocales = body.initialization?.locale.orEmpty().map { item ->
                item.copy(iconUrl = sanitizeHttpsUrl(item.iconUrl))
            }
            GatewayInitResult(
                locales = sanitizedLocales,
                respCode = code,
                respDesc = desc,
            )
        }
    }

    /**
     * Step 1 & 2 of 2C2P v4.3.1 E-Wallet Tokenization Without Authorization (TWA):
     * 1) Signed JWT POST /payment/4.3/paymentToken with tokenizeOnly = true and amount = 0.00
     * 2) Official PGWSDK.getInstance().proceedTransaction() using DigitalPaymentBuilder with
     *    setTokenize(true) and customer identity fields
     */
    suspend fun initiateEWalletTokenization(
        channel: EWalletChannel,
        currency: SupportedCurrency,
        customerName: String,
        customerEmail: String,
        mobileNo: String,
        aliasLabel: String,
        locale: String = "en",
    ): Result<TokenizationInitResult> = withContext(Dispatchers.IO) {
        if (!isConfigured()) {
            return@withContext Result.failure(
                IllegalStateException(
                    "2C2P credentials not configured. Add PGW_MERCHANT_ID and PGW_SECRET_KEY in the AI Studio Secrets panel."
                )
            )
        }

        runCatching {
            val invoiceNo = generateInvoiceNo("TWA")
            val tokenClaims = JSONObject().apply {
                put("merchantID", merchantId)
                put("invoiceNo", invoiceNo)
                put("description", "E-Wallet Tokenization Without Auth - $aliasLabel")
                put("amount", 0.0)
                put("currencyCode", currency.code)
                put("paymentChannel", JSONArray().put(channel.channelCode))
                put("tokenize", true)
                put("tokenizeOnly", true)
                put("locale", locale)
                put("frontendReturnUrl", RETURN_URL)
                put("userDefined1", "velopay_twa_v431")
            }

            val tokenHttpResponse = api.requestPaymentToken(
                PgwJwtSigner.createSignedEnvelope(tokenClaims, secretKey)
            )
            if (!tokenHttpResponse.isSuccessful) {
                error("2C2P paymentToken HTTP ${tokenHttpResponse.code()}: unable to initialize tokenization.")
            }

            val tokenEnvelope = tokenHttpResponse.body()
                ?: error("2C2P paymentToken returned an empty response body.")
            val decodedTokenResp = decodeGatewayJwtEnvelope(tokenEnvelope)
            val tokenRespCode = decodedTokenResp.optString("respCode", "9999")
            val tokenRespDesc = decodedTokenResp.optString("respDesc", "Unknown 2C2P response")
            val paymentToken = decodedTokenResp.optString("paymentToken", "")
            val rawWebUrl = decodedTokenResp.optString("webPaymentUrl", "").takeIf { isSafeGatewayRedirectUrl(it) }

            if (tokenRespCode != "0000" || paymentToken.isBlank()) {
                return@runCatching TokenizationInitResult(
                    invoiceNo = invoiceNo,
                    paymentToken = paymentToken,
                    webPaymentUrl = rawWebUrl,
                    customerToken = "",
                    tranRef = "",
                    respCode = tokenRespCode,
                    respDesc = tokenRespDesc,
                    walletStatus = WalletStatus.FAILED,
                    transactionStatus = TransactionStatus.FAILED,
                )
            }

            // Step 2: Execute official 2C2P PGW Android SDK proceedTransaction with DigitalPaymentBuilder
            val sdk = getSdkInstanceOrNull()
            val (finalCode, finalDesc, redirectCandidate) = if (sdk != null) {
                val paymentRequest = DigitalPaymentBuilder(SdkPaymentCode(channel.channelCode))
                    .name(customerName.trim())
                    .email(customerEmail.trim())
                    .mobileNo(mobileNo.trim())
                    .tokenize(true)
                    .build()

                val txRequest = TransactionResultRequestBuilder(paymentToken)
                    .locale(locale)
                    .with(paymentRequest)
                    .build()

                val sdkResp = sdkProceedTransaction(sdk, txRequest)
                val code = sdkResp.responseCode?.ifBlank { tokenRespCode } ?: tokenRespCode
                val desc = sdkResp.responseDescription?.ifBlank { tokenRespDesc } ?: tokenRespDesc
                val redirect = listOfNotNull(sdkResp.data, sdkResp.fallbackData, rawWebUrl)
                    .firstOrNull { isSafeGatewayRedirectUrl(it) }
                Triple(code, desc, redirect)
            } else {
                val doPaymentReq = DoPaymentRequest(
                    paymentToken = paymentToken,
                    responseReturnUrl = RETURN_URL,
                    locale = locale,
                    payment = PaymentObject(
                        code = PaymentCode(channelCode = channel.channelCode),
                        data = PaymentData(
                            name = customerName.trim(),
                            email = customerEmail.trim(),
                            mobileNo = mobileNo.trim(),
                        ),
                    ),
                )
                val doPayHttpResp = api.doPayment(doPaymentReq)
                val doPayBody = doPayHttpResp.body()
                val code = doPayBody?.respCode?.ifBlank { tokenRespCode } ?: tokenRespCode
                val desc = doPayBody?.respDesc?.ifBlank { tokenRespDesc } ?: tokenRespDesc
                val redirect = listOfNotNull(doPayBody?.data, doPayBody?.payload, rawWebUrl)
                    .firstOrNull { isSafeGatewayRedirectUrl(it) }
                Triple(code, desc, redirect)
            }

            TokenizationInitResult(
                invoiceNo = invoiceNo,
                paymentToken = paymentToken,
                webPaymentUrl = redirectCandidate,
                customerToken = "",
                tranRef = "",
                respCode = finalCode,
                respDesc = finalDesc,
                walletStatus = mapRespCodeToWalletStatus(finalCode),
                transactionStatus = mapRespCodeToTransactionStatus(finalCode),
            )
        }
    }

    /**
     * Executes a secure tokenized checkout flow using a previously stored 2C2P customerToken:
     * 1) Signed JWT POST /payment/4.3/paymentToken referencing customerToken and exact amount
     * 2) Official PGWSDK.getInstance().proceedTransaction() using DigitalPaymentBuilder.setToken()
     */
    suspend fun processTokenizedPayment(
        channel: EWalletChannel,
        currency: SupportedCurrency,
        amountCents: Long,
        description: String,
        customerToken: String,
        customerName: String,
        customerEmail: String,
        locale: String = "en",
    ): Result<TokenizedCheckoutResult> = withContext(Dispatchers.IO) {
        if (!isConfigured()) {
            return@withContext Result.failure(
                IllegalStateException(
                    "2C2P credentials not configured. Add PGW_MERCHANT_ID and PGW_SECRET_KEY in the AI Studio Secrets panel."
                )
            )
        }

        runCatching {
            val invoiceNo = generateInvoiceNo("PAY")
            val amountMajor = amountCents / 100.0
            val claims = JSONObject().apply {
                put("merchantID", merchantId)
                put("invoiceNo", invoiceNo)
                put("description", description.trim())
                put("amount", amountMajor)
                put("currencyCode", currency.code)
                put("paymentChannel", JSONArray().put(channel.channelCode))
                if (customerToken.isNotBlank()) {
                    put("customerToken", JSONArray().put(customerToken))
                }
                put("tokenize", false)
                put("locale", locale)
                put("frontendReturnUrl", RETURN_URL)
            }

            val tokenHttpResp = api.requestPaymentToken(
                PgwJwtSigner.createSignedEnvelope(claims, secretKey)
            )
            if (!tokenHttpResp.isSuccessful) {
                error("2C2P paymentToken HTTP ${tokenHttpResp.code()}: checkout initialization failed.")
            }

            val tokenBody = tokenHttpResp.body()
                ?: error("2C2P paymentToken returned empty body.")
            val decoded = decodeGatewayJwtEnvelope(tokenBody)
            val respCode = decoded.optString("respCode", "9999")
            val respDesc = decoded.optString("respDesc", "Unknown 2C2P response")
            val paymentToken = decoded.optString("paymentToken", "")
            val rawWebUrl = decoded.optString("webPaymentUrl", "").takeIf { isSafeGatewayRedirectUrl(it) }

            if (respCode != "0000" || paymentToken.isBlank()) {
                return@runCatching TokenizedCheckoutResult(
                    invoiceNo = invoiceNo,
                    paymentToken = paymentToken,
                    webPaymentUrl = rawWebUrl,
                    tranRef = "",
                    respCode = respCode,
                    respDesc = respDesc,
                    transactionStatus = TransactionStatus.FAILED,
                )
            }

            // Step 2: Execute official 2C2P PGW Android SDK proceedTransaction with stored token
            val sdk = getSdkInstanceOrNull()
            val (finalCode, finalDesc, redirectUrl) = if (sdk != null) {
                val builder = DigitalPaymentBuilder(SdkPaymentCode(channel.channelCode))
                    .name(customerName.trim())
                    .email(customerEmail.trim())
                    .tokenize(false)
                if (customerToken.isNotBlank()) {
                    builder.token(customerToken)
                }

                val txRequest = TransactionResultRequestBuilder(paymentToken)
                    .locale(locale)
                    .with(builder.build())
                    .build()

                val sdkResp = sdkProceedTransaction(sdk, txRequest)
                val code = sdkResp.responseCode?.ifBlank { respCode } ?: respCode
                val desc = sdkResp.responseDescription?.ifBlank { respDesc } ?: respDesc
                val redirect = listOfNotNull(sdkResp.data, sdkResp.fallbackData, rawWebUrl)
                    .firstOrNull { isSafeGatewayRedirectUrl(it) }
                Triple(code, desc, redirect)
            } else {
                val doPayResp = api.doPayment(
                    DoPaymentRequest(
                        paymentToken = paymentToken,
                        responseReturnUrl = RETURN_URL,
                        locale = locale,
                        payment = PaymentObject(
                            code = PaymentCode(channelCode = channel.channelCode),
                            data = PaymentData(
                                name = customerName.trim(),
                                email = customerEmail.trim(),
                                customerToken = customerToken.takeIf { it.isNotBlank() },
                            ),
                        ),
                    )
                )
                val body = doPayResp.body()
                val code = body?.respCode?.ifBlank { respCode } ?: respCode
                val desc = body?.respDesc?.ifBlank { respDesc } ?: respDesc
                val redirect = listOfNotNull(body?.data, body?.payload, rawWebUrl)
                    .firstOrNull { isSafeGatewayRedirectUrl(it) }
                Triple(code, desc, redirect)
            }

            TokenizedCheckoutResult(
                invoiceNo = invoiceNo,
                paymentToken = paymentToken,
                webPaymentUrl = redirectUrl,
                tranRef = "",
                respCode = finalCode,
                respDesc = finalDesc,
                transactionStatus = mapRespCodeToTransactionStatus(finalCode),
            )
        }
    }

    /**
     * Queries live 2C2P transaction status via signed JWT /payment/4.3/paymentInquiry
     * (which returns customerToken & tranRef) and uses official PGWSDK.getInstance().transactionStatus()
     * for real-time SDK transaction status verification.
     */
    suspend fun inquireTransactionStatus(
        invoiceNo: String,
        paymentToken: String,
        locale: String = "en",
    ): Result<GatewayInquiryResult> = withContext(Dispatchers.IO) {
        if (!isConfigured()) {
            return@withContext Result.failure(
                IllegalStateException(
                    "2C2P credentials not configured. Add PGW_MERCHANT_ID and PGW_SECRET_KEY in the AI Studio Secrets panel."
                )
            )
        }

        runCatching {
            val inquiryClaims = JSONObject().apply {
                put("merchantID", merchantId)
                put("invoiceNo", invoiceNo)
                if (paymentToken.isNotBlank()) {
                    put("paymentToken", paymentToken)
                }
                put("locale", locale)
            }
            val inquiryResp = api.paymentInquiry(
                PgwJwtSigner.createSignedEnvelope(inquiryClaims, secretKey)
            )

            if (inquiryResp.isSuccessful && inquiryResp.body() != null) {
                val decoded = decodeGatewayJwtEnvelope(inquiryResp.body()!!)
                val code = decoded.optString("respCode", "9999")
                val desc = decoded.optString("respDesc", "Status received")
                val tranRef = decoded.optString("tranRef", "")
                val custToken = decoded.optString("customerToken", "")
                val accountNo = decoded.optString("accountNo", "").takeIf { it.isNotBlank() }

                return@runCatching GatewayInquiryResult(
                    invoiceNo = decoded.optString("invoiceNo", invoiceNo),
                    respCode = code,
                    respDesc = desc,
                    tranRef = tranRef,
                    customerToken = custToken,
                    maskedAccount = accountNo,
                    transactionStatus = mapRespCodeToTransactionStatus(code),
                    walletStatus = mapRespCodeToWalletStatus(code),
                )
            }

            // Use official PGWSDK.getInstance().transactionStatus() when paymentToken is available
            if (paymentToken.isNotBlank()) {
                val sdk = getSdkInstanceOrNull()
                if (sdk != null) {
                    val sdkStatusReq = SdkTransactionStatusRequest(paymentToken).apply {
                        additionalInfo = true
                        this.locale = locale
                    }
                    val sdkStatusResp = sdkTransactionStatus(sdk, sdkStatusReq)
                    val resultInfo = sdkStatusResp.additionalInfo?.resultInfo
                    val code = resultInfo?.responseCode?.ifBlank { sdkStatusResp.responseCode }
                        ?: sdkStatusResp.responseCode
                        ?: "9999"
                    val desc = resultInfo?.responseDescription?.ifBlank { sdkStatusResp.responseDescription }
                        ?: sdkStatusResp.responseDescription
                        ?: "Status polled via PGW SDK"

                    return@runCatching GatewayInquiryResult(
                        invoiceNo = sdkStatusResp.invoiceNo?.ifBlank { invoiceNo } ?: invoiceNo,
                        respCode = code,
                        respDesc = desc,
                        tranRef = "",
                        customerToken = "",
                        maskedAccount = null,
                        transactionStatus = mapRespCodeToTransactionStatus(code),
                        walletStatus = mapRespCodeToWalletStatus(code),
                    )
                }

                // Fallback REST transactionStatus for headless JVM tests
                val statusResp = api.getTransactionStatus(
                    TransactionStatusRequest(
                        paymentToken = paymentToken,
                        additionalInfo = true,
                        locale = locale,
                    )
                )
                val body = statusResp.body()
                    ?: error("2C2P status inquiry HTTP ${statusResp.code()}.")
                val details = body.additionalInfo?.paymentResultDetails
                val code = details?.code?.ifBlank { body.respCode } ?: body.respCode ?: "9999"
                val desc = details?.description?.ifBlank { body.respDesc } ?: body.respDesc ?: "Status polled"

                return@runCatching GatewayInquiryResult(
                    invoiceNo = body.invoiceNo ?: invoiceNo,
                    respCode = code,
                    respDesc = desc,
                    tranRef = details?.tranRef.orEmpty(),
                    customerToken = details?.customerToken.orEmpty(),
                    maskedAccount = details?.accountNo?.takeIf { it.isNotBlank() },
                    transactionStatus = mapRespCodeToTransactionStatus(code),
                    walletStatus = mapRespCodeToWalletStatus(code),
                )
            }

            error("2C2P paymentInquiry HTTP ${inquiryResp.code()}: unable to retrieve status.")
        }
    }

    private fun getSdkInstanceOrNull(): PGWSDK? = runCatching { PGWSDK.getInstance() }.getOrNull()

    private fun decodeGatewayJwtEnvelope(envelope: JwtResponseEnvelope): JSONObject {
        val jwt = envelope.payload?.trim()
        if (!jwt.isNullOrBlank()) {
            return PgwJwtSigner.decodeAndVerify(jwt, secretKey)
        }
        val errCode = envelope.respCode?.trim().orEmpty()
        if (errCode.isNotBlank()) {
            return JSONObject().apply {
                put("respCode", errCode)
                put("respDesc", envelope.respDesc?.trim().orEmpty().ifBlank { "2C2P rejected JWT request" })
            }
        }
        error("2C2P gateway returned an empty JWT envelope.")
    }

    private fun sanitizeHttpsUrl(url: String?): String? {
        return url?.trim()?.takeIf { it.startsWith("https://", ignoreCase = true) }
    }

    private suspend fun sdkSystemInitialization(sdk: PGWSDK): SystemInitializationResponse =
        suspendCancellableCoroutine { cont ->
            sdk.systemInitialization(
                SystemInitializationRequest(),
                object : APIResponseCallback<SystemInitializationResponse> {
                    override fun onResponse(response: SystemInitializationResponse) {
                        if (cont.isActive) cont.resume(response)
                    }

                    override fun onFailure(error: Throwable) {
                        if (cont.isActive) cont.resumeWithException(error)
                    }
                }
            )
        }

    private suspend fun sdkProceedTransaction(
        sdk: PGWSDK,
        request: TransactionResultRequest,
    ): TransactionResultResponse = suspendCancellableCoroutine { cont ->
        sdk.proceedTransaction(
            request,
            object : APIResponseCallback<TransactionResultResponse> {
                override fun onResponse(response: TransactionResultResponse) {
                    if (cont.isActive) cont.resume(response)
                }

                override fun onFailure(error: Throwable) {
                    if (cont.isActive) cont.resumeWithException(error)
                }
            }
        )
    }

    private suspend fun sdkTransactionStatus(
        sdk: PGWSDK,
        request: SdkTransactionStatusRequest,
    ): TransactionStatusResponse = suspendCancellableCoroutine { cont ->
        sdk.transactionStatus(
            request,
            object : APIResponseCallback<TransactionStatusResponse> {
                override fun onResponse(response: TransactionStatusResponse) {
                    if (cont.isActive) cont.resume(response)
                }

                override fun onFailure(error: Throwable) {
                    if (cont.isActive) cont.resumeWithException(error)
                }
            }
        )
    }

    companion object {
        const val SANDBOX_BASE_URL = "https://sandbox-pgw.2c2p.com/"
        private const val RETURN_URL = "https://sandbox-pgw-ui.2c2p.com/payment/4.3/#/info/"
        private const val PLACEHOLDER_MERCHANT_ID = "YOUR_2C2P_MERCHANT_ID"
        private const val PLACEHOLDER_SECRET_KEY = "YOUR_2C2P_SECRET_KEY"

        fun mapRespCodeToTransactionStatus(respCode: String): TransactionStatus = when (respCode) {
            "0000" -> TransactionStatus.SETTLED
            "0001", "1001", "2000", "2001", "2002" -> TransactionStatus.PENDING
            "0003" -> TransactionStatus.CANCELLED
            else -> TransactionStatus.FAILED
        }

        fun mapRespCodeToWalletStatus(respCode: String): WalletStatus = when (respCode) {
            "0000" -> WalletStatus.ACTIVE
            "0001", "1001", "2000", "2001", "2002" -> WalletStatus.PENDING_BINDING
            else -> WalletStatus.FAILED
        }
    }
}
