package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.VeloPayRepository
import com.example.model.EWalletChannel
import com.example.model.NotificationStatus
import com.example.model.PaymentTransaction
import com.example.model.StatusNotification
import com.example.model.SupportedCurrency
import com.example.model.TokenizedWallet
import com.example.model.TransactionStatus
import com.example.model.TransactionType
import com.example.model.WalletStatus
import com.example.model.formatMoney
import com.example.model.maskAccountIdentifier
import com.example.network.PgwLocaleItem
import com.example.network.TwoC2pGatewayClient
import com.example.notifications.PaymentNotificationManager
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

data class GatewayInitUiState(
    val isLoading: Boolean = false,
    val respCode: String? = null,
    val respDesc: String? = null,
    val locales: List<PgwLocaleItem> = emptyList(),
    val selectedLocaleCode: String = "en",
    val errorMessage: String? = null,
) {
    val selectedLocale: PgwLocaleItem?
        get() = locales.firstOrNull { it.code.equals(selectedLocaleCode, ignoreCase = true) }
}

data class GatewayActionUiState(
    val isSubmitting: Boolean = false,
    val pollingTransactionId: String? = null,
    val activeStepLabel: String? = null,
    val snackbarMessage: String? = null,
    val pendingConsentUrl: String? = null,
    val lastCompletedInvoice: String? = null,
)

class VeloPayViewModel(
    private val repository: VeloPayRepository,
    val gatewayClient: TwoC2pGatewayClient,
    private val notificationManager: PaymentNotificationManager,
    private val currentUserId: String,
) : ViewModel() {

    private val observedStatuses = mutableMapOf<String, String>()
    private var initialSnapshotLoaded = false

    val walletsState: StateFlow<UiState<List<TokenizedWallet>>> =
        repository.observeWallets(currentUserId)
            .map<List<TokenizedWallet>, UiState<List<TokenizedWallet>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing wallets", rootError)
                emit(UiState.Error(rootError.message ?: "Unable to sync tokenized e-wallets."))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading,
            )

    val transactionsState: StateFlow<UiState<List<PaymentTransaction>>> =
        repository.observeTransactions(currentUserId)
            .onEach { list -> detectRealtimeStatusTransitions(list) }
            .map<List<PaymentTransaction>, UiState<List<PaymentTransaction>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing transactions", rootError)
                emit(UiState.Error(rootError.message ?: "Unable to sync transaction history."))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading,
            )

    val notificationsState: StateFlow<UiState<List<StatusNotification>>> =
        repository.observeNotifications(currentUserId)
            .map<List<StatusNotification>, UiState<List<StatusNotification>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing notifications", rootError)
                emit(UiState.Error(rootError.message ?: "Unable to load status alerts."))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading,
            )

    private val _actionState = MutableStateFlow(GatewayActionUiState())
    val actionState: StateFlow<GatewayActionUiState> = _actionState.asStateFlow()

    private val _gatewayInitState = MutableStateFlow(GatewayInitUiState(isLoading = true))
    val gatewayInitState: StateFlow<GatewayInitUiState> = _gatewayInitState.asStateFlow()

    val isGatewayConfigured: Boolean
        get() = gatewayClient.isConfigured()

    init {
        refreshGatewayInitialization()
    }

    fun refreshGatewayInitialization() {
        viewModelScope.launch {
            _gatewayInitState.update { it.copy(isLoading = true, errorMessage = null) }
            gatewayClient.initializeGateway().fold(
                onSuccess = { init ->
                    _gatewayInitState.update { current ->
                        val nextSelected = if (init.locales.any { it.code == current.selectedLocaleCode }) {
                            current.selectedLocaleCode
                        } else {
                            init.locales.firstOrNull()?.code ?: current.selectedLocaleCode
                        }
                        current.copy(
                            isLoading = false,
                            respCode = init.respCode,
                            respDesc = init.respDesc,
                            locales = init.locales,
                            selectedLocaleCode = nextSelected,
                            errorMessage = null,
                        )
                    }
                },
                onFailure = { err ->
                    _gatewayInitState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = err.message ?: "Unable to reach 2C2P initialization endpoint.",
                        )
                    }
                },
            )
        }
    }

    fun selectGatewayLocale(localeCode: String) {
        _gatewayInitState.update { it.copy(selectedLocaleCode = localeCode) }
        val chosen = _gatewayInitState.value.selectedLocale
        showMessage("2C2P gateway locale set to ${chosen?.name ?: localeCode} ($localeCode).")
    }

    private fun detectRealtimeStatusTransitions(transactions: List<PaymentTransaction>) {
        if (!initialSnapshotLoaded) {
            transactions.forEach { tx ->
                if (tx.id.isNotBlank()) {
                    observedStatuses[tx.id] = tx.status
                }
            }
            initialSnapshotLoaded = true
            return
        }

        transactions.forEach { tx ->
            if (tx.id.isBlank()) return@forEach
            val previous = observedStatuses[tx.id]
            observedStatuses[tx.id] = tx.status
            if (previous != null && previous != tx.status) {
                val statusLabel = tx.txStatusEnum().label
                val title = "${tx.providerName} • $statusLabel"
                val amountPart = if (tx.txTypeEnum() == TransactionType.TOKENIZATION_ONLY) {
                    "Zero-charge tokenization"
                } else {
                    formatMoney(tx.amountCents, tx.currencyCode)
                }
                notificationManager.notifyStatusUpdate(
                    notificationKey = "tx_${tx.id}_${tx.status}",
                    title = title,
                    body = "$amountPart (${tx.invoiceNo}): ${tx.respDesc}",
                )
            }
        }
    }

    fun startTokenizationWithoutAuth(
        channel: EWalletChannel,
        currency: SupportedCurrency,
        aliasLabel: String,
        customerName: String,
        customerEmail: String,
        mobileNo: String,
        onComplete: () -> Unit,
    ) {
        val cleanAlias = aliasLabel.trim().ifBlank { "${channel.displayName} Wallet" }
        if (customerName.isBlank() || customerEmail.isBlank() || mobileNo.isBlank()) {
            showMessage("Please enter your name, email, and registered mobile number.")
            return
        }

        viewModelScope.launch {
            _actionState.update {
                it.copy(
                    isSubmitting = true,
                    activeStepLabel = "Requesting 2C2P paymentToken (tokenizeOnly: true)…",
                    pendingConsentUrl = null,
                )
            }

            val gatewayResult = gatewayClient.initiateEWalletTokenization(
                channel = channel,
                currency = currency,
                customerName = customerName,
                customerEmail = customerEmail,
                mobileNo = mobileNo,
                aliasLabel = cleanAlias,
                locale = _gatewayInitState.value.selectedLocaleCode,
            )

            gatewayResult.fold(
                onSuccess = { init ->
                    _actionState.update { it.copy(activeStepLabel = "Saving encrypted token record…") }
                    val existingWallets = (walletsState.value as? UiState.Success)?.data.orEmpty()
                    val shouldBeDefault = existingWallets.none { it.walletStatusEnum() == WalletStatus.ACTIVE } &&
                        init.walletStatus == WalletStatus.ACTIVE
                    val masked = maskAccountIdentifier(mobileNo.ifBlank { customerEmail })

                    val walletCreate = repository.createWallet(
                        userId = currentUserId,
                        channelCode = channel.channelCode,
                        providerName = channel.displayName,
                        aliasLabel = cleanAlias,
                        maskedAccount = masked,
                        customerToken = init.customerToken,
                        paymentTokenRef = init.paymentToken,
                        invoiceNo = init.invoiceNo,
                        currencyCode = currency.code,
                        status = init.walletStatus,
                        defaultWallet = shouldBeDefault,
                    )

                    val walletId = walletCreate.getOrNull()
                    val txCreate = repository.createTransaction(
                        userId = currentUserId,
                        invoiceNo = init.invoiceNo,
                        transactionType = TransactionType.TOKENIZATION_ONLY.name,
                        channelCode = channel.channelCode,
                        providerName = channel.displayName,
                        walletId = walletId,
                        description = "E-Wallet Tokenization Without Auth ($cleanAlias)",
                        amountCents = 0L,
                        currencyCode = currency.code,
                        status = init.transactionStatus,
                        respCode = init.respCode,
                        respDesc = init.respDesc,
                        paymentTokenRef = init.paymentToken,
                        tranRef = init.tranRef,
                        webPaymentUrl = init.webPaymentUrl,
                    )

                    val txId = txCreate.getOrNull().orEmpty()
                    val notifStatus = when (init.walletStatus) {
                        WalletStatus.ACTIVE -> NotificationStatus.TOKENIZED
                        WalletStatus.PENDING_BINDING -> NotificationStatus.PENDING
                        else -> NotificationStatus.FAILED
                    }
                    val notifTitle = "${channel.displayName} Tokenization • ${init.walletStatus.label}"
                    val notifBody = "Invoice ${init.invoiceNo} (0.00 TWA): ${init.respDesc} [${init.respCode}]"

                    repository.createNotification(
                        userId = currentUserId,
                        transactionId = txId.ifBlank { init.invoiceNo },
                        invoiceNo = init.invoiceNo,
                        title = notifTitle,
                        body = notifBody,
                        status = notifStatus,
                    )
                    notificationManager.notifyStatusUpdate(
                        notificationKey = "twa_${init.invoiceNo}",
                        title = notifTitle,
                        body = notifBody,
                    )

                    _actionState.update {
                        it.copy(
                            isSubmitting = false,
                            activeStepLabel = null,
                            pendingConsentUrl = init.webPaymentUrl,
                            lastCompletedInvoice = init.invoiceNo,
                            snackbarMessage = if (init.webPaymentUrl != null) {
                                "Tokenization initialized (${init.respCode}). Complete consent in 2C2P."
                            } else {
                                "2C2P response (${init.respCode}): ${init.respDesc}"
                            },
                        )
                    }
                    onComplete()
                },
                onFailure = { err ->
                    _actionState.update {
                        it.copy(
                            isSubmitting = false,
                            activeStepLabel = null,
                            snackbarMessage = err.message ?: "2C2P tokenization request failed.",
                        )
                    }
                },
            )
        }
    }

    fun executeTokenizedPayment(
        wallet: TokenizedWallet,
        amountCents: Long,
        description: String,
        customerName: String,
        customerEmail: String,
        onComplete: () -> Unit,
    ) {
        if (amountCents <= 0L) {
            showMessage("Enter a payment amount greater than 0.00.")
            return
        }
        val cleanDesc = description.trim().ifBlank { "VeloPay Tokenized Checkout" }
        val channel = wallet.channelEnum()
        val currency = SupportedCurrency.fromCode(wallet.currencyCode)

        viewModelScope.launch {
            _actionState.update {
                it.copy(
                    isSubmitting = true,
                    activeStepLabel = "Signing HS256 JWT checkout with stored customerToken…",
                    pendingConsentUrl = null,
                )
            }

            val result = gatewayClient.processTokenizedPayment(
                channel = channel,
                currency = currency,
                amountCents = amountCents,
                description = cleanDesc,
                customerToken = wallet.customerToken,
                customerName = customerName.ifBlank { wallet.aliasLabel },
                customerEmail = customerEmail.ifBlank { "customer@velopay.app" },
                locale = _gatewayInitState.value.selectedLocaleCode,
            )

            result.fold(
                onSuccess = { checkout ->
                    val txResult = repository.createTransaction(
                        userId = currentUserId,
                        invoiceNo = checkout.invoiceNo,
                        transactionType = TransactionType.TOKENIZED_PAYMENT.name,
                        channelCode = channel.channelCode,
                        providerName = channel.displayName,
                        walletId = wallet.id.takeIf { it.isNotBlank() },
                        description = cleanDesc,
                        amountCents = amountCents,
                        currencyCode = currency.code,
                        status = checkout.transactionStatus,
                        respCode = checkout.respCode,
                        respDesc = checkout.respDesc,
                        paymentTokenRef = checkout.paymentToken,
                        tranRef = checkout.tranRef,
                        webPaymentUrl = checkout.webPaymentUrl,
                    )

                    val txId = txResult.getOrNull().orEmpty()
                    val formatted = formatMoney(amountCents, currency.code)
                    val title = "${channel.displayName} $formatted • ${checkout.transactionStatus.label}"
                    val body = "Invoice ${checkout.invoiceNo}: ${checkout.respDesc} [${checkout.respCode}]"

                    repository.createNotification(
                        userId = currentUserId,
                        transactionId = txId.ifBlank { checkout.invoiceNo },
                        invoiceNo = checkout.invoiceNo,
                        title = title,
                        body = body,
                        status = NotificationStatus.fromRaw(checkout.transactionStatus.name),
                    )
                    notificationManager.notifyStatusUpdate(
                        notificationKey = "pay_${checkout.invoiceNo}",
                        title = title,
                        body = body,
                    )

                    _actionState.update {
                        it.copy(
                            isSubmitting = false,
                            activeStepLabel = null,
                            pendingConsentUrl = checkout.webPaymentUrl,
                            lastCompletedInvoice = checkout.invoiceNo,
                            snackbarMessage = "Checkout ${checkout.transactionStatus.label} (${checkout.respCode})",
                        )
                    }
                    onComplete()
                },
                onFailure = { err ->
                    _actionState.update {
                        it.copy(
                            isSubmitting = false,
                            activeStepLabel = null,
                            snackbarMessage = err.message ?: "2C2P payment processing failed.",
                        )
                    }
                },
            )
        }
    }

    fun pollTransactionStatus(transaction: PaymentTransaction) {
        if (transaction.id.isBlank()) return
        if (transaction.txStatusEnum().isTerminal) {
            showMessage("Transaction ${transaction.invoiceNo} is already ${transaction.txStatusEnum().label}.")
            return
        }

        viewModelScope.launch {
            _actionState.update { it.copy(pollingTransactionId = transaction.id) }

            val inquiryResult = gatewayClient.inquireTransactionStatus(
                invoiceNo = transaction.invoiceNo,
                paymentToken = transaction.paymentTokenRef,
                locale = _gatewayInitState.value.selectedLocaleCode,
            )

            inquiryResult.fold(
                onSuccess = { inquiry ->
                    repository.updateTransactionStatus(
                        userId = currentUserId,
                        transactionId = transaction.id,
                        status = inquiry.transactionStatus,
                        respCode = inquiry.respCode,
                        respDesc = inquiry.respDesc,
                        tranRef = inquiry.tranRef.ifBlank { transaction.tranRef },
                    )

                    // If this was a Tokenization Without Authorization and we have a linked wallet, update its token!
                    if (transaction.txTypeEnum() == TransactionType.TOKENIZATION_ONLY &&
                        !transaction.walletId.isNullOrBlank()
                    ) {
                        val wallets = (walletsState.value as? UiState.Success)?.data.orEmpty()
                        val targetWallet = wallets.firstOrNull { it.id == transaction.walletId }
                        if (targetWallet != null && targetWallet.walletStatusEnum() == WalletStatus.PENDING_BINDING) {
                            val hasActiveDefault = wallets.any { it.defaultWallet && it.walletStatusEnum() == WalletStatus.ACTIVE }
                            repository.completeWalletBinding(
                                userId = currentUserId,
                                walletId = targetWallet.id,
                                status = inquiry.walletStatus,
                                customerToken = inquiry.customerToken.ifBlank { targetWallet.customerToken },
                                maskedAccount = inquiry.maskedAccount ?: targetWallet.maskedAccount,
                                defaultWallet = !hasActiveDefault && inquiry.walletStatus == WalletStatus.ACTIVE,
                            )
                        }
                    }

                    val title = "${transaction.providerName} • ${inquiry.transactionStatus.label}"
                    val body = "Live inquiry for ${transaction.invoiceNo}: ${inquiry.respDesc} [${inquiry.respCode}]"
                    repository.createNotification(
                        userId = currentUserId,
                        transactionId = transaction.id,
                        invoiceNo = transaction.invoiceNo,
                        title = title,
                        body = body,
                        status = if (transaction.txTypeEnum() == TransactionType.TOKENIZATION_ONLY &&
                            inquiry.walletStatus == WalletStatus.ACTIVE
                        ) {
                            NotificationStatus.TOKENIZED
                        } else {
                            NotificationStatus.fromRaw(inquiry.transactionStatus.name)
                        },
                    )
                    notificationManager.notifyStatusUpdate(
                        notificationKey = "inq_${transaction.id}_${inquiry.respCode}",
                        title = title,
                        body = body,
                    )

                    _actionState.update {
                        it.copy(
                            pollingTransactionId = null,
                            snackbarMessage = "Status updated: ${inquiry.transactionStatus.label} (${inquiry.respCode})",
                        )
                    }
                },
                onFailure = { err ->
                    _actionState.update {
                        it.copy(
                            pollingTransactionId = null,
                            snackbarMessage = err.message ?: "Live 2C2P inquiry failed.",
                        )
                    }
                },
            )
        }
    }

    fun pollWalletBindingStatus(wallet: TokenizedWallet) {
        val transactions = (transactionsState.value as? UiState.Success)?.data.orEmpty()
        val matchingTx = transactions.firstOrNull {
            it.walletId == wallet.id || it.invoiceNo == wallet.invoiceNo
        }
        if (matchingTx != null) {
            pollTransactionStatus(matchingTx)
            return
        }

        viewModelScope.launch {
            _actionState.update { it.copy(pollingTransactionId = wallet.id) }
            val result = gatewayClient.inquireTransactionStatus(
                invoiceNo = wallet.invoiceNo,
                paymentToken = wallet.paymentTokenRef,
                locale = _gatewayInitState.value.selectedLocaleCode,
            )
            result.fold(
                onSuccess = { inquiry ->
                    if (wallet.walletStatusEnum() == WalletStatus.PENDING_BINDING) {
                        val wallets = (walletsState.value as? UiState.Success)?.data.orEmpty()
                        val hasDefault = wallets.any { it.defaultWallet && it.walletStatusEnum() == WalletStatus.ACTIVE }
                        repository.completeWalletBinding(
                            userId = currentUserId,
                            walletId = wallet.id,
                            status = inquiry.walletStatus,
                            customerToken = inquiry.customerToken.ifBlank { wallet.customerToken },
                            maskedAccount = inquiry.maskedAccount ?: wallet.maskedAccount,
                            defaultWallet = !hasDefault && inquiry.walletStatus == WalletStatus.ACTIVE,
                        )
                    }
                    _actionState.update {
                        it.copy(
                            pollingTransactionId = null,
                            snackbarMessage = "Wallet status: ${inquiry.walletStatus.label} (${inquiry.respCode})",
                        )
                    }
                },
                onFailure = { err ->
                    _actionState.update {
                        it.copy(
                            pollingTransactionId = null,
                            snackbarMessage = err.message ?: "Unable to verify wallet token status.",
                        )
                    }
                },
            )
        }
    }

    fun setDefaultWallet(walletId: String) {
        val allWallets = (walletsState.value as? UiState.Success)?.data.orEmpty()
        viewModelScope.launch {
            repository.setDefaultWallet(currentUserId, walletId, allWallets)
                .onSuccess { showMessage("Default checkout e-wallet updated.") }
                .onFailure { showMessage(it.message ?: "Could not update default wallet.") }
        }
    }

    fun revokeWallet(wallet: TokenizedWallet) {
        viewModelScope.launch {
            repository.revokeWallet(currentUserId, wallet.id)
                .onSuccess { showMessage("${wallet.aliasLabel} unlinked from vault.") }
                .onFailure { showMessage(it.message ?: "Failed to unlink e-wallet.") }
        }
    }

    fun markNotificationRead(notificationId: String) {
        viewModelScope.launch {
            repository.markNotificationRead(currentUserId, notificationId)
        }
    }

    fun markAllNotificationsRead() {
        val items = (notificationsState.value as? UiState.Success)?.data.orEmpty()
        viewModelScope.launch {
            repository.markAllNotificationsRead(currentUserId, items)
                .onSuccess { showMessage("All status alerts marked as read.") }
                .onFailure { showMessage(it.message ?: "Could not mark alerts as read.") }
        }
    }

    fun showMessage(message: String) {
        _actionState.update { it.copy(snackbarMessage = message) }
    }

    fun consumeSnackbar() {
        _actionState.update { it.copy(snackbarMessage = null) }
    }

    fun consumeConsentUrl() {
        _actionState.update { it.copy(pendingConsentUrl = null) }
    }

    private companion object {
        const val TAG = "VeloPayVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
