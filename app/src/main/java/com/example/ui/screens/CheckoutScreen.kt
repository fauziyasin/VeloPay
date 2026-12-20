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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.SupportedCurrency
import com.example.model.TokenizedWallet
import com.example.model.WalletStatus
import com.example.model.formatMoney
import com.example.model.maskTokenForDisplay
import com.example.ui.components.GatewaySecretsNoticeCard
import com.example.ui.components.WalletBrandBadge
import com.example.ui.theme.MonoFontFamily
import com.example.viewmodel.GatewayActionUiState
import com.example.viewmodel.UiState
import kotlin.math.roundToLong

@Composable
fun CheckoutScreen(
    walletsState: UiState<List<TokenizedWallet>>,
    preselectedWalletId: String?,
    actionState: GatewayActionUiState,
    isGatewayConfigured: Boolean,
    gatewayEndpoint: String,
    defaultCustomerName: String,
    defaultCustomerEmail: String,
    onNavigateToWallets: () -> Unit,
    onExecutePayment: (
        wallet: TokenizedWallet,
        amountCents: Long,
        description: String,
        customerName: String,
        customerEmail: String,
        onComplete: () -> Unit,
    ) -> Unit,
) {
    val allWallets = (walletsState as? UiState.Success)?.data.orEmpty()
    val activeWallets = remember(allWallets) {
        allWallets.filter { it.walletStatusEnum() == WalletStatus.ACTIVE }
    }

    var selectedWalletId by remember { mutableStateOf(preselectedWalletId) }
    var amountText by remember { mutableStateOf("24.50") }
    var description by remember { mutableStateOf("VeloPay Digital Order") }

    LaunchedEffect(activeWallets, preselectedWalletId) {
        val preferred = activeWallets.firstOrNull { it.id == preselectedWalletId }
            ?: activeWallets.firstOrNull { it.id == selectedWalletId }
            ?: activeWallets.firstOrNull { it.defaultWallet }
            ?: activeWallets.firstOrNull()
        selectedWalletId = preferred?.id
    }

    val selectedWallet = activeWallets.firstOrNull { it.id == selectedWalletId }
    val amountCents = remember(amountText) {
        val parsed = amountText.trim().toDoubleOrNull()
        if (parsed != null && parsed > 0.0 && parsed <= 10_000_000.0) {
            (parsed * 100.0).roundToLong()
        } else {
            0L
        }
    }
    val activeCurrency = SupportedCurrency.fromCode(
        selectedWallet?.currencyCode ?: SupportedCurrency.SGD.code
    )

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.checkout_header),
                        style = MaterialTheme.typography.headlineMedium,
                    )
                    Text(
                        text = stringResource(R.string.checkout_subhead),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item {
                GatewaySecretsNoticeCard(
                    isConfigured = isGatewayConfigured,
                    endpointUrl = gatewayEndpoint,
                )
            }

            // Amount Entry Card
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    tonalElevation = 1.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp)),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.checkout_amount_label),
                            style = MaterialTheme.typography.labelLarge,
                        )
                        OutlinedTextField(
                            value = amountText,
                            onValueChange = { input ->
                                if (input.matches(Regex("^\\d{0,7}(\\.\\d{0,2})?$"))) {
                                    amountText = input
                                }
                            },
                            prefix = {
                                Text(
                                    text = "${activeCurrency.code} ${activeCurrency.symbol} ",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            },
                            textStyle = MaterialTheme.typography.headlineMedium,
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("checkout_amount_input"),
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf("10.00", "25.00", "50.00", "120.00").forEach { preset ->
                                FilterChip(
                                    selected = amountText == preset,
                                    onClick = { amountText = preset },
                                    label = { Text("${activeCurrency.symbol}$preset") },
                                )
                            }
                        }

                        OutlinedTextField(
                            value = description,
                            onValueChange = { if (it.length <= 140) description = it },
                            label = { Text(stringResource(R.string.checkout_desc_label)) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("checkout_description_input"),
                        )
                    }
                }
            }

            // Tokenized Wallet Selection
            item {
                Text(
                    text = stringResource(R.string.checkout_wallet_label),
                    style = MaterialTheme.typography.titleMedium,
                )
            }

            if (activeWallets.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp)),
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AccountBalanceWallet,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = "No Active Tokenized Wallet",
                                    style = MaterialTheme.typography.titleSmall,
                                )
                            }
                            Text(
                                text = stringResource(R.string.checkout_no_active_wallets),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            FilledTonalButton(
                                onClick = onNavigateToWallets,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("checkout_go_to_vault_button"),
                            ) {
                                Text("Go to E-Wallet Vault")
                            }
                        }
                    }
                }
            } else {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        activeWallets.forEach { wallet ->
                            val isSelected = wallet.id == selectedWallet?.id
                            val borderColor = if (isSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outlineVariant
                            }
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLowest
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .border(if (isSelected) 2.dp else 1.dp, borderColor, RoundedCornerShape(18.dp))
                                    .clickable { selectedWalletId = wallet.id }
                                    .testTag("checkout_wallet_option_${wallet.channelCode}"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    WalletBrandBadge(channel = wallet.channelEnum())
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = wallet.aliasLabel,
                                            style = MaterialTheme.typography.titleSmall,
                                        )
                                        Text(
                                            text = "${wallet.providerName} • ${maskTokenForDisplay(wallet.customerToken)}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = "Selected wallet",
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Security Review Card & Pay CTA
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = stringResource(R.string.checkout_review_title),
                                style = MaterialTheme.typography.titleSmall,
                            )
                        }
                        Text(
                            text = stringResource(R.string.checkout_review_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item {
                Button(
                    onClick = {
                        val wallet = selectedWallet ?: return@Button
                        onExecutePayment(
                            wallet,
                            amountCents,
                            description,
                            defaultCustomerName,
                            defaultCustomerEmail,
                        ) {
                            amountText = ""
                        }
                    },
                    enabled = !actionState.isSubmitting && selectedWallet != null && amountCents > 0L,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .testTag("checkout_pay_button"),
                ) {
                    if (actionState.isSubmitting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(R.string.checkout_processing))
                    } else {
                        val totalText = if (amountCents > 0L) {
                            " • ${formatMoney(amountCents, activeCurrency.code)}"
                        } else {
                            ""
                        }
                        Text(
                            text = "${stringResource(R.string.checkout_pay_cta)}$totalText",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        )
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}
