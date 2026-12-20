package com.example.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.PaymentTransaction
import com.example.model.TransactionStatus
import com.example.model.TransactionType
import com.example.model.formatMoney
import com.example.model.formatTimestamp
import com.example.model.isSafeGatewayRedirectUrl
import com.example.model.maskTokenForDisplay
import com.example.ui.components.StatusPill
import com.example.ui.components.WalletBrandBadge
import com.example.ui.components.transactionStatusColor
import com.example.ui.theme.MonoFontFamily
import com.example.viewmodel.GatewayActionUiState
import com.example.viewmodel.UiState

private enum class HistoryFilter(val label: String) {
    ALL("All"),
    PAYMENTS("Payments"),
    TOKENIZATIONS("Tokenizations"),
    PENDING("Pending"),
    SETTLED("Settled"),
    FAILED("Failed"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    transactionsState: UiState<List<PaymentTransaction>>,
    actionState: GatewayActionUiState,
    onPollTransaction: (PaymentTransaction) -> Unit,
    onOpenConsentUrl: (String) -> Unit,
) {
    var activeFilter by remember { mutableStateOf(HistoryFilter.ALL) }
    var selectedTx by remember { mutableStateOf<PaymentTransaction?>(null) }

    val allTransactions = (transactionsState as? UiState.Success)?.data.orEmpty()
    val filtered = remember(allTransactions, activeFilter) {
        when (activeFilter) {
            HistoryFilter.ALL -> allTransactions
            HistoryFilter.PAYMENTS -> allTransactions.filter { it.txTypeEnum() == TransactionType.TOKENIZED_PAYMENT }
            HistoryFilter.TOKENIZATIONS -> allTransactions.filter { it.txTypeEnum() == TransactionType.TOKENIZATION_ONLY }
            HistoryFilter.PENDING -> allTransactions.filter { !it.txStatusEnum().isTerminal }
            HistoryFilter.SETTLED -> allTransactions.filter { it.txStatusEnum() == TransactionStatus.SETTLED }
            HistoryFilter.FAILED -> allTransactions.filter {
                it.txStatusEnum() == TransactionStatus.FAILED || it.txStatusEnum() == TransactionStatus.CANCELLED
            }
        }
    }

    // Keep detail sheet synced with live Firestore snapshot updates!
    val liveSelectedTx = selectedTx?.let { current ->
        allTransactions.firstOrNull { it.id == current.id } ?: current
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.history_header),
                        style = MaterialTheme.typography.headlineMedium,
                    )
                    Text(
                        text = stringResource(R.string.history_subhead),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HistoryFilter.entries.forEach { filter ->
                        FilterChip(
                            selected = activeFilter == filter,
                            onClick = { activeFilter = filter },
                            label = { Text(filter.label) },
                            modifier = Modifier.testTag("history_filter_${filter.name.lowercase()}"),
                        )
                    }
                }
            }

            when (transactionsState) {
                UiState.Loading -> {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                }

                is UiState.Error -> {
                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = transactionsState.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                }

                is UiState.Success -> {
                    if (filtered.isEmpty()) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp)),
                            ) {
                                Column(
                                    modifier = Modifier.padding(28.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ReceiptLong,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(40.dp),
                                    )
                                    Text(
                                        text = stringResource(R.string.history_empty_title),
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    Text(
                                        text = stringResource(R.string.history_empty_body),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    } else {
                        items(filtered, key = { it.id.ifBlank { it.invoiceNo } }) { tx ->
                            TransactionItemCard(
                                transaction = tx,
                                isPolling = actionState.pollingTransactionId == tx.id,
                                onClick = { selectedTx = tx },
                                onPollClick = { onPollTransaction(tx) },
                            )
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    if (liveSelectedTx != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { selectedTx = null },
            sheetState = sheetState,
        ) {
            TransactionReceiptSheet(
                tx = liveSelectedTx,
                isPolling = actionState.pollingTransactionId == liveSelectedTx.id,
                onPollClick = { onPollTransaction(liveSelectedTx) },
                onOpenConsentUrl = { url -> onOpenConsentUrl(url) },
            )
        }
    }
}

@Composable
private fun TransactionItemCard(
    transaction: PaymentTransaction,
    isPolling: Boolean,
    onClick: () -> Unit,
    onPollClick: () -> Unit,
) {
    val txStatus = transaction.txStatusEnum()
    val txType = transaction.txTypeEnum()
    val amountDisplay = if (txType == TransactionType.TOKENIZATION_ONLY) {
        "0.00 • TWA"
    } else {
        formatMoney(transaction.amountCents, transaction.currencyCode)
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .testTag("transaction_card_${transaction.invoiceNo}"),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WalletBrandBadge(channel = transaction.channelEnum())
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = transaction.description,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${transaction.providerName} • ${txType.label}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = amountDisplay,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    StatusPill(
                        label = txStatus.label,
                        accentColor = transactionStatusColor(txStatus),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${transaction.invoiceNo} • [${transaction.respCode}]",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = formatTimestamp(transaction.updatedAt ?: transaction.createdAt),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (!txStatus.isTerminal) {
                FilledTonalButton(
                    onClick = onPollClick,
                    enabled = !isPolling,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("poll_tx_inline_${transaction.invoiceNo}"),
                ) {
                    if (isPolling) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Polling 2C2P Gateway…")
                    } else {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.history_poll_cta))
                    }
                }
            }
        }
    }
}

@Composable
private fun TransactionReceiptSheet(
    tx: PaymentTransaction,
    isPolling: Boolean,
    onPollClick: () -> Unit,
    onOpenConsentUrl: (String) -> Unit,
) {
    val status = tx.txStatusEnum()
    val hasSafeConsentUrl = isSafeGatewayRedirectUrl(tx.webPaymentUrl)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.history_receipt_title),
                style = MaterialTheme.typography.headlineSmall,
            )
            StatusPill(
                label = status.label,
                accentColor = transactionStatusColor(status),
            )
        }

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ReceiptRow("Invoice No", tx.invoiceNo, monospace = true)
                ReceiptRow("Flow Type", tx.txTypeEnum().label)
                ReceiptRow("Provider / Channel", "${tx.providerName} (${tx.channelCode})")
                ReceiptRow(
                    "Amount",
                    if (tx.txTypeEnum() == TransactionType.TOKENIZATION_ONLY) {
                        "0.00 ${tx.currencyCode} (Zero-Charge TWA)"
                    } else {
                        formatMoney(tx.amountCents, tx.currencyCode)
                    }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                ReceiptRow("2C2P Resp Code", tx.respCode, monospace = true)
                ReceiptRow("Gateway Message", tx.respDesc)
                ReceiptRow("Payment Token", maskTokenForDisplay(tx.paymentTokenRef), monospace = true)
                if (tx.tranRef.isNotBlank()) {
                    ReceiptRow("2C2P TranRef", tx.tranRef, monospace = true)
                }
                ReceiptRow("Last Updated", formatTimestamp(tx.updatedAt ?: tx.createdAt))
            }
        }

        if (hasSafeConsentUrl && !status.isTerminal) {
            Button(
                onClick = { tx.webPaymentUrl?.let(onOpenConsentUrl) },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("open_consent_url_button"),
            ) {
                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.history_open_consent_cta))
            }
        }

        if (!status.isTerminal) {
            FilledTonalButton(
                onClick = onPollClick,
                enabled = !isPolling,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("poll_status_button"),
            ) {
                if (isPolling) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Checking live 2C2P status…")
                } else {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.history_poll_cta))
                }
            }
        }

        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun ReceiptRow(
    label: String,
    value: String,
    monospace: Boolean = false,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 12.dp),
        )
        Text(
            text = value,
            style = if (monospace) {
                MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily)
            } else {
                MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium)
            },
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
