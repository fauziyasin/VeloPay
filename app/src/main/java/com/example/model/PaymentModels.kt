package com.example.model

import android.net.Uri
import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Currency
import java.util.Date
import java.util.Locale

enum class EWalletChannel(
    val channelCode: String,
    val displayName: String,
    val defaultCurrency: SupportedCurrency,
    val regionLabel: String,
    val accentHex: Long,
) {
    GRAB("GRAB", "GrabPay", SupportedCurrency.SGD, "SG / MY / PH", 0xFF00B14F),
    TRUEMONEY("TRUEMONEY", "TrueMoney", SupportedCurrency.THB, "TH / SEA", 0xFFFF6600),
    TNG("TNG", "Touch 'n Go", SupportedCurrency.MYR, "Malaysia", 0xFF005EB8),
    SHOPEEPAY("SHOPEEPAY", "ShopeePay", SupportedCurrency.SGD, "SEA", 0xFFEE4D2D),
    BOOST("BOOST", "Boost Wallet", SupportedCurrency.MYR, "Malaysia", 0xFFEA0029),
    LINEPAY("LINEPAY", "LINE Pay", SupportedCurrency.THB, "TH / TW", 0xFF06C755),
    ALIPAY("ALIPAY", "Alipay", SupportedCurrency.USD, "Cross-Border", 0xFF1677FF);

    companion object {
        fun fromCode(code: String): EWalletChannel =
            entries.firstOrNull { it.channelCode.equals(code, ignoreCase = true) } ?: GRAB
    }
}

enum class SupportedCurrency(val code: String, val symbol: String) {
    SGD("SGD", "S$"),
    THB("THB", "฿"),
    MYR("MYR", "RM"),
    USD("USD", "$"),
    IDR("IDR", "Rp"),
    PHP("PHP", "₱");

    companion object {
        fun fromCode(code: String): SupportedCurrency =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: SGD
    }
}

enum class WalletStatus(val label: String) {
    PENDING_BINDING("Pending Binding"),
    ACTIVE("Token Active"),
    REVOKED("Unlinked"),
    FAILED("Binding Failed");

    companion object {
        fun fromRaw(raw: String): WalletStatus =
            entries.firstOrNull { it.name == raw } ?: PENDING_BINDING
    }
}

enum class TransactionType(val label: String) {
    TOKENIZATION_ONLY("Tokenization (TWA)"),
    TOKENIZED_PAYMENT("Tokenized Payment");

    companion object {
        fun fromRaw(raw: String): TransactionType =
            entries.firstOrNull { it.name == raw } ?: TOKENIZED_PAYMENT
    }
}

enum class TransactionStatus(val label: String, val isTerminal: Boolean) {
    INITIATED("Initiated", false),
    PENDING("Pending", false),
    AUTHORIZED("Authorized", false),
    SETTLED("Settled", true),
    FAILED("Failed", true),
    CANCELLED("Cancelled", true);

    companion object {
        fun fromRaw(raw: String): TransactionStatus =
            entries.firstOrNull { it.name == raw } ?: PENDING
    }
}

enum class NotificationStatus(val label: String) {
    INITIATED("Initiated"),
    PENDING("Pending"),
    AUTHORIZED("Authorized"),
    SETTLED("Settled"),
    FAILED("Failed"),
    CANCELLED("Cancelled"),
    TOKENIZED("Tokenized");

    companion object {
        fun fromRaw(raw: String): NotificationStatus =
            entries.firstOrNull { it.name == raw } ?: PENDING
    }
}

@Keep
@IgnoreExtraProperties
data class TokenizedWallet(
    @DocumentId val id: String = "",
    val userId: String = "",
    val channelCode: String = EWalletChannel.GRAB.channelCode,
    val providerName: String = EWalletChannel.GRAB.displayName,
    val aliasLabel: String = "",
    val maskedAccount: String = "",
    val customerToken: String = "",
    val paymentTokenRef: String = "",
    val invoiceNo: String = "",
    val currencyCode: String = SupportedCurrency.SGD.code,
    val status: String = WalletStatus.PENDING_BINDING.name,
    val defaultWallet: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun walletStatusEnum(): WalletStatus = WalletStatus.fromRaw(status)
    fun channelEnum(): EWalletChannel = EWalletChannel.fromCode(channelCode)
}

@Keep
@IgnoreExtraProperties
data class PaymentTransaction(
    @DocumentId val id: String = "",
    val userId: String = "",
    val invoiceNo: String = "",
    val transactionType: String = TransactionType.TOKENIZED_PAYMENT.name,
    val channelCode: String = EWalletChannel.GRAB.channelCode,
    val providerName: String = EWalletChannel.GRAB.displayName,
    val walletId: String? = null,
    val description: String = "",
    val amountCents: Long = 0L,
    val currencyCode: String = SupportedCurrency.SGD.code,
    val status: String = TransactionStatus.INITIATED.name,
    val respCode: String = "",
    val respDesc: String = "",
    val paymentTokenRef: String = "",
    val tranRef: String = "",
    val webPaymentUrl: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun txStatusEnum(): TransactionStatus = TransactionStatus.fromRaw(status)
    fun txTypeEnum(): TransactionType = TransactionType.fromRaw(transactionType)
    fun channelEnum(): EWalletChannel = EWalletChannel.fromCode(channelCode)
}

@Keep
@IgnoreExtraProperties
data class StatusNotification(
    @DocumentId val id: String = "",
    val userId: String = "",
    val transactionId: String = "",
    val invoiceNo: String = "",
    val title: String = "",
    val body: String = "",
    val status: String = NotificationStatus.PENDING.name,
    val readFlag: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun statusEnum(): NotificationStatus = NotificationStatus.fromRaw(status)
}

fun formatMoney(amountCents: Long, currencyCode: String): String {
    val major = amountCents / 100.0
    val currency = SupportedCurrency.fromCode(currencyCode)
    return try {
        val formatter = NumberFormat.getCurrencyInstance(Locale.US)
        formatter.currency = Currency.getInstance(currency.code)
        formatter.maximumFractionDigits = 2
        formatter.minimumFractionDigits = 2
        formatter.format(major)
    } catch (_: Exception) {
        String.format(Locale.US, "%s %.2f", currency.symbol, major)
    }
}

fun formatTimestamp(timestamp: Timestamp?): String {
    val date = timestamp?.toDate() ?: Date()
    val fmt = SimpleDateFormat("dd MMM yyyy • HH:mm", Locale.getDefault())
    return fmt.format(date)
}

fun maskAccountIdentifier(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return "••••"
    return if (trimmed.contains("@")) {
        val parts = trimmed.split("@")
        val local = parts.firstOrNull().orEmpty()
        val domain = parts.getOrNull(1).orEmpty()
        val visible = local.take(2)
        "$visible•••@$domain"
    } else {
        val digits = trimmed.filter { it.isDigit() || it == '+' }
        if (digits.length <= 4) "•••• $digits"
        else "${digits.take(3)} •••• ${digits.takeLast(4)}"
    }
}

fun maskTokenForDisplay(token: String): String {
    if (token.isBlank()) return "Awaiting token"
    if (token.length <= 12) return "tok_••••${token.takeLast(4)}"
    return "${token.take(6)}••••${token.takeLast(4)}"
}

/**
 * Validates that an external redirect URL uses HTTPS and points to a trusted 2C2P or e-wallet consent host.
 */
fun isSafeGatewayRedirectUrl(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
    if (!uri.scheme.equals("https", ignoreCase = true)) return false
    val host = uri.host?.lowercase(Locale.ROOT) ?: return false
    val blockedHosts = setOf("localhost", "127.0.0.1", "0.0.0.0", "169.254.169.254")
    if (host in blockedHosts || host.startsWith("10.") || host.startsWith("192.168.")) return false
    return host == "2c2p.com" || host.endsWith(".2c2p.com")
}
