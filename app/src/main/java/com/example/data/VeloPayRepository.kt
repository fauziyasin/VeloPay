package com.example.data

import android.content.Context
import com.example.R
import com.example.model.NotificationStatus
import com.example.model.PaymentTransaction
import com.example.model.StatusNotification
import com.example.model.TokenizedWallet
import com.example.model.TransactionStatus
import com.example.model.WalletStatus
import com.example.model.isSafeGatewayRedirectUrl
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class VeloPayRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(expectedUserId: String? = null): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
        if (expectedUserId != null) {
            check(uid == expectedUserId) { "Signed-in user changed; refusing cross-user operation." }
        }
        return uid
    }

    fun observeWallets(userId: String): Flow<List<TokenizedWallet>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/wallets"
        emitAll(
            db.collection("users").document(uid).collection("wallets")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        TokenizedWallet::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedWith(
                        compareByDescending<TokenizedWallet> { it.defaultWallet }
                            .thenByDescending { it.createdAt ?: Timestamp(0, 0) }
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeTransactions(userId: String): Flow<List<PaymentTransaction>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/transactions"
        emitAll(
            db.collection("users").document(uid).collection("transactions")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        PaymentTransaction::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeNotifications(userId: String): Flow<List<StatusNotification>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/notifications"
        emitAll(
            db.collection("users").document(uid).collection("notifications")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        StatusNotification::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun createWallet(
        userId: String,
        channelCode: String,
        providerName: String,
        aliasLabel: String,
        maskedAccount: String,
        customerToken: String,
        paymentTokenRef: String,
        invoiceNo: String,
        currencyCode: String,
        status: WalletStatus,
        defaultWallet: Boolean,
    ): Result<String> {
        var docPath = "users/$userId/wallets"
        return try {
            val uid = requireUserId(userId)
            val safeAlias = aliasLabel.trim().take(60).ifBlank { providerName }
            val safeMasked = maskedAccount.trim().take(60).ifBlank { "••••" }
            val docRef = db.collection("users").document(uid).collection("wallets").document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "channelCode" to channelCode,
                "providerName" to providerName.take(60),
                "aliasLabel" to safeAlias,
                "maskedAccount" to safeMasked,
                "customerToken" to customerToken.take(256),
                "paymentTokenRef" to paymentTokenRef.take(256),
                "invoiceNo" to invoiceNo.take(64),
                "currencyCode" to currencyCode,
                "status" to status.name,
                "defaultWallet" to defaultWallet,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun completeWalletBinding(
        userId: String,
        walletId: String,
        status: WalletStatus,
        customerToken: String,
        maskedAccount: String,
        defaultWallet: Boolean,
    ): Result<Unit> {
        var docPath = "users/$userId/wallets/$walletId"
        return try {
            val uid = requireUserId(userId)
            require(walletId.isNotBlank()) { "Wallet ID must not be blank." }
            val docRef = db.collection("users").document(uid).collection("wallets").document(walletId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "status" to status.name,
                    "customerToken" to customerToken.take(256),
                    "maskedAccount" to maskedAccount.trim().take(60).ifBlank { "••••" },
                    "defaultWallet" to defaultWallet,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun setDefaultWallet(
        userId: String,
        targetWalletId: String,
        allWallets: List<TokenizedWallet>,
    ): Result<Unit> {
        val basePath = "users/$userId/wallets"
        return try {
            val uid = requireUserId(userId)
            require(targetWalletId.isNotBlank()) { "Target wallet ID must not be blank." }
            val batch = db.batch()
            val walletsCol = db.collection("users").document(uid).collection("wallets")
            allWallets.forEach { wallet ->
                if (wallet.id.isNotBlank()) {
                    val shouldBeDefault = wallet.id == targetWalletId
                    if (wallet.defaultWallet != shouldBeDefault) {
                        batch.update(
                            walletsCol.document(wallet.id),
                            mapOf(
                                "defaultWallet" to shouldBeDefault,
                                "updatedAt" to FieldValue.serverTimestamp(),
                            )
                        )
                    }
                }
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "$basePath/$targetWalletId")
            Result.failure(e)
        }
    }

    suspend fun revokeWallet(userId: String, walletId: String): Result<Unit> {
        var docPath = "users/$userId/wallets/$walletId"
        return try {
            val uid = requireUserId(userId)
            require(walletId.isNotBlank()) { "Wallet ID must not be blank." }
            val docRef = db.collection("users").document(uid).collection("wallets").document(walletId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "status" to WalletStatus.REVOKED.name,
                    "defaultWallet" to false,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun createTransaction(
        userId: String,
        invoiceNo: String,
        transactionType: String,
        channelCode: String,
        providerName: String,
        walletId: String?,
        description: String,
        amountCents: Long,
        currencyCode: String,
        status: TransactionStatus,
        respCode: String,
        respDesc: String,
        paymentTokenRef: String,
        tranRef: String,
        webPaymentUrl: String?,
    ): Result<String> {
        var docPath = "users/$userId/transactions"
        return try {
            val uid = requireUserId(userId)
            val docRef = db.collection("users").document(uid).collection("transactions").document()
            docPath = docRef.path

            val safeUrl = webPaymentUrl?.takeIf { isSafeGatewayRedirectUrl(it) }?.take(512)
            val safeWalletId = walletId?.takeIf { it.isNotBlank() }?.take(128)
            val rawMap = mutableMapOf<String, Any?>(
                "userId" to uid,
                "invoiceNo" to invoiceNo.take(64),
                "transactionType" to transactionType,
                "channelCode" to channelCode,
                "providerName" to providerName.take(60),
                "walletId" to safeWalletId,
                "description" to description.trim().take(140).ifBlank { "2C2P E-Wallet Transaction" },
                "amountCents" to amountCents.coerceIn(0L, 1_000_000_000L),
                "currencyCode" to currencyCode,
                "status" to status.name,
                "respCode" to respCode.take(16).ifBlank { "9999" },
                "respDesc" to respDesc.take(200).ifBlank { "Gateway status updated" },
                "paymentTokenRef" to paymentTokenRef.take(256),
                "tranRef" to tranRef.take(128),
                "webPaymentUrl" to safeUrl,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            @Suppress("UNCHECKED_CAST")
            val filteredPayload = rawMap.filterValues { it != null } as Map<String, Any>
            docRef.set(filteredPayload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateTransactionStatus(
        userId: String,
        transactionId: String,
        status: TransactionStatus,
        respCode: String,
        respDesc: String,
        tranRef: String,
        webPaymentUrl: String? = null,
    ): Result<Unit> {
        var docPath = "users/$userId/transactions/$transactionId"
        return try {
            val uid = requireUserId(userId)
            require(transactionId.isNotBlank()) { "Transaction ID must not be blank." }
            val docRef = db.collection("users").document(uid).collection("transactions").document(transactionId)
            docPath = docRef.path

            val safeUrl = webPaymentUrl?.takeIf { isSafeGatewayRedirectUrl(it) }?.take(512)
            val updates = mutableMapOf<String, Any>(
                "status" to status.name,
                "respCode" to respCode.take(16).ifBlank { "9999" },
                "respDesc" to respDesc.take(200).ifBlank { "Gateway status updated" },
                "tranRef" to tranRef.take(128),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (safeUrl != null) {
                updates["webPaymentUrl"] = safeUrl
            }
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun createNotification(
        userId: String,
        transactionId: String,
        invoiceNo: String,
        title: String,
        body: String,
        status: NotificationStatus,
    ): Result<String> {
        var docPath = "users/$userId/notifications"
        return try {
            val uid = requireUserId(userId)
            val docRef = db.collection("users").document(uid).collection("notifications").document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "transactionId" to transactionId.take(128).ifBlank { invoiceNo.take(128) },
                "invoiceNo" to invoiceNo.take(64),
                "title" to title.trim().take(100).ifBlank { "Status Update" },
                "body" to body.trim().take(240).ifBlank { "Transaction status changed." },
                "status" to status.name,
                "readFlag" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun markNotificationRead(userId: String, notificationId: String): Result<Unit> {
        var docPath = "users/$userId/notifications/$notificationId"
        return try {
            val uid = requireUserId(userId)
            require(notificationId.isNotBlank()) { "Notification ID must not be blank." }
            val docRef = db.collection("users").document(uid).collection("notifications").document(notificationId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "readFlag" to true,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun markAllNotificationsRead(
        userId: String,
        unreadNotifications: List<StatusNotification>,
    ): Result<Unit> {
        val basePath = "users/$userId/notifications"
        return try {
            val uid = requireUserId(userId)
            val unread = unreadNotifications.filter { !it.readFlag && it.id.isNotBlank() }
            if (unread.isEmpty()) return Result.success(Unit)
            val batch = db.batch()
            val col = db.collection("users").document(uid).collection("notifications")
            unread.forEach { item ->
                batch.update(
                    col.document(item.id),
                    mapOf(
                        "readFlag" to true,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, basePath)
            Result.failure(e)
        }
    }
}
