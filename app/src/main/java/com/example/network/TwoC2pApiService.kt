package com.example.network

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Headers
import retrofit2.http.POST

/**
 * 2C2P Payment Gateway (PGW) API v4.3.1 Retrofit service definition.
 * Reference: https://developer.2c2p.com/v4.3.1/docs/sdk-e-wallet-tokenization-without-authorization
 */
interface TwoC2pApiService {

    @Headers("Content-Type: application/json", "Accept: application/json")
    @POST("payment/4.3/initialization")
    suspend fun initializeGateway(
        @Body request: Map<String, String> = emptyMap(),
    ): Response<InitializationResponse>

    @Headers("Content-Type: application/json", "Accept: application/json")
    @POST("payment/4.3/paymentToken")
    suspend fun requestPaymentToken(
        @Body request: JwtPayloadEnvelope,
    ): Response<JwtResponseEnvelope>

    @Headers("Content-Type: application/json", "Accept: application/json")
    @POST("payment/4.3/payment")
    suspend fun doPayment(
        @Body request: DoPaymentRequest,
    ): Response<DoPaymentResponse>

    @Headers("Content-Type: application/json", "Accept: application/json")
    @POST("payment/4.3/transactionStatus")
    suspend fun getTransactionStatus(
        @Body request: TransactionStatusRequest,
    ): Response<TransactionStatusResponse>

    @Headers("Content-Type: application/json", "Accept: application/json")
    @POST("payment/4.3/paymentInquiry")
    suspend fun paymentInquiry(
        @Body request: JwtPayloadEnvelope,
    ): Response<JwtResponseEnvelope>
}

@JsonClass(generateAdapter = true)
data class InitializationResponse(
    @Json(name = "initialization") val initialization: InitializationPayload? = null,
    @Json(name = "respCode") val respCode: String? = null,
    @Json(name = "respDesc") val respDesc: String? = null,
)

@JsonClass(generateAdapter = true)
data class InitializationPayload(
    @Json(name = "locale") val locale: List<PgwLocaleItem> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class PgwLocaleItem(
    @Json(name = "code") val code: String = "en",
    @Json(name = "name") val name: String = "English",
    @Json(name = "iconUrl") val iconUrl: String? = null,
)

@JsonClass(generateAdapter = true)
data class JwtPayloadEnvelope(
    @Json(name = "payload") val payload: String,
)

@JsonClass(generateAdapter = true)
data class JwtResponseEnvelope(
    @Json(name = "payload") val payload: String? = null,
    @Json(name = "respCode") val respCode: String? = null,
    @Json(name = "respDesc") val respDesc: String? = null,
)

@JsonClass(generateAdapter = true)
data class DoPaymentRequest(
    @Json(name = "paymentToken") val paymentToken: String,
    @Json(name = "responseReturnUrl") val responseReturnUrl: String,
    @Json(name = "clientIP") val clientIp: String? = null,
    @Json(name = "locale") val locale: String? = null,
    @Json(name = "payment") val payment: PaymentObject,
)

@JsonClass(generateAdapter = true)
data class PaymentObject(
    @Json(name = "code") val code: PaymentCode,
    @Json(name = "data") val data: PaymentData,
)

@JsonClass(generateAdapter = true)
data class PaymentCode(
    @Json(name = "channelCode") val channelCode: String,
)

@JsonClass(generateAdapter = true)
data class PaymentData(
    @Json(name = "name") val name: String? = null,
    @Json(name = "email") val email: String? = null,
    @Json(name = "mobileNo") val mobileNo: String? = null,
    @Json(name = "accountNo") val accountNo: String? = null,
    @Json(name = "customerToken") val customerToken: String? = null,
)

@JsonClass(generateAdapter = true)
data class DoPaymentResponse(
    @Json(name = "channelCode") val channelCode: String? = null,
    @Json(name = "data") val data: String? = null,
    @Json(name = "payload") val payload: String? = null,
    @Json(name = "type") val type: String? = null,
    @Json(name = "fallbackData") val fallbackData: String? = null,
    @Json(name = "respCode") val respCode: String? = null,
    @Json(name = "respDesc") val respDesc: String? = null,
)

@JsonClass(generateAdapter = true)
data class TransactionStatusRequest(
    @Json(name = "paymentToken") val paymentToken: String,
    @Json(name = "additionalInfo") val additionalInfo: Boolean = true,
    @Json(name = "locale") val locale: String = "en",
)

@JsonClass(generateAdapter = true)
data class TransactionStatusResponse(
    @Json(name = "channelCode") val channelCode: String? = null,
    @Json(name = "invoiceNo") val invoiceNo: String? = null,
    @Json(name = "respCode") val respCode: String? = null,
    @Json(name = "respDesc") val respDesc: String? = null,
    @Json(name = "additionalInfo") val additionalInfo: TransactionAdditionalInfo? = null,
)

@JsonClass(generateAdapter = true)
data class TransactionAdditionalInfo(
    @Json(name = "transactionDetails") val transactionDetails: TransactionDetailsDto? = null,
    @Json(name = "paymentResultDetails") val paymentResultDetails: PaymentResultDetailsDto? = null,
)

@JsonClass(generateAdapter = true)
data class TransactionDetailsDto(
    @Json(name = "amount") val amount: String? = null,
    @Json(name = "currencyCode") val currencyCode: String? = null,
    @Json(name = "invoiceNo") val invoiceNo: String? = null,
    @Json(name = "description") val description: String? = null,
)

@JsonClass(generateAdapter = true)
data class PaymentResultDetailsDto(
    @Json(name = "code") val code: String? = null,
    @Json(name = "description") val description: String? = null,
    @Json(name = "tranRef") val tranRef: String? = null,
    @Json(name = "accountNo") val accountNo: String? = null,
    @Json(name = "customerToken") val customerToken: String? = null,
)
