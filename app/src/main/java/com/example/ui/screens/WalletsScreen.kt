package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.EWalletChannel
import com.example.model.SupportedCurrency
import com.example.model.TokenizedWallet
import com.example.model.WalletStatus
import com.example.model.maskTokenForDisplay
import com.example.ui.components.GatewayLocaleCard
import com.example.ui.components.GatewaySecretsNoticeCard
import com.example.ui.components.StatusPill
import com.example.ui.components.WalletBrandBadge
import com.example.ui.components.walletStatusColor
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.VaultEmeraldGlow
import com.example.ui.theme.VaultGoldAccent
import com.example.ui.theme.VaultObsidianEnd
import com.example.ui.theme.VaultObsidianStart
import com.example.viewmodel.GatewayActionUiState
import com.example.viewmodel.GatewayInitUiState
import com.example.viewmodel.UiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WalletsScreen(
    walletsState: UiState<List<TokenizedWallet>>,
    actionState: GatewayActionUiState,
    gatewayInitState: GatewayInitUiState,
    isGatewayConfigured: Boolean,
    gatewayEndpoint: String,
    defaultUserName: String,
    defaultUserEmail: String,
    onSelectLocale: (String) -> Unit,
    onRefreshLocales: () -> Unit,
    onStartTokenization: (
        channel: EWalletChannel,
        currency: SupportedCurrency,
        alias: String,
        name: String,
        email: String,
        mobile: String,
        onDone: () -> Unit,
    ) -> Unit,
    onPayWithWallet: (TokenizedWallet) -> Unit,
    onPollWalletStatus: (TokenizedWallet) -> Unit,
    onSetDefaultWallet: (String) -> Unit,
    onRevokeWallet: (TokenizedWallet) -> Unit,
    onCopyMessage: (String) -> Unit,
) {
    var showTokenizeSheet by remember { mutableStateOf(false) }
    var walletPendingRevoke by remember { mutableStateOf<TokenizedWallet?>(null) }

    val wallets = (walletsState as? UiState.Success)?.data.orEmpty()
    val activeCount = wallets.count { it.walletStatusEnum() == WalletStatus.ACTIVE }
    val pendingCount = wallets.count { it.walletStatusEnum() == WalletStatus.PENDING_BINDING }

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
                VaultHeroCard(
                    activeCount = activeCount,
                    pendingCount = pendingCount,
                    onLinkClick = { showTokenizeSheet = true },
                )
            }

            item {
                GatewaySecretsNoticeCard(
                    isConfigured = isGatewayConfigured,
                    endpointUrl = gatewayEndpoint,
                )
            }

            item {
                GatewayLocaleCard(
                    initState = gatewayInitState,
                    onSelectLocale = onSelectLocale,
                    onRefresh = onRefreshLocales,
                )
            }

            when (walletsState) {
                UiState.Loading -> {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 40.dp),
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
                                text = walletsState.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                }

                is UiState.Success -> {
                    if (wallets.isEmpty()) {
                        item {
                            EmptyWalletsStateCard(
                                onLinkClick = { showTokenizeSheet = true }
                            )
                        }
                    } else {
                        item {
                            Text(
                                text = "Linked E-Wallet Tokens (${wallets.size})",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                        items(wallets, key = { it.id.ifBlank { it.invoiceNo } }) { wallet ->
                            TokenizedWalletCard(
                                wallet = wallet,
                                isPolling = actionState.pollingTransactionId == wallet.id,
                                onPayClick = { onPayWithWallet(wallet) },
                                onPollClick = { onPollWalletStatus(wallet) },
                                onSetDefaultClick = { onSetDefaultWallet(wallet.id) },
                                onRevokeClick = { walletPendingRevoke = wallet },
                                onCopyToken = {
                                    onCopyMessage("Token reference copied to clipboard.")
                                },
                            )
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    if (showTokenizeSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { if (!actionState.isSubmitting) showTokenizeSheet = false },
            sheetState = sheetState,
        ) {
            TokenizeWalletSheetContent(
                isSubmitting = actionState.isSubmitting,
                activeStepLabel = actionState.activeStepLabel,
                defaultName = defaultUserName,
                defaultEmail = defaultUserEmail,
                onSubmit = { channel, currency, alias, name, email, mobile ->
                    onStartTokenization(channel, currency, alias, name, email, mobile) {
                        showTokenizeSheet = false
                    }
                },
                onDismiss = { showTokenizeSheet = false },
            )
        }
    }

    walletPendingRevoke?.let { target ->
        AlertDialog(
            onDismissRequest = { walletPendingRevoke = null },
            title = { Text("Unlink ${target.aliasLabel}?") },
            text = {
                Text(
                    "This marks the stored 2C2P customer token (${maskTokenForDisplay(target.customerToken)}) as revoked so it can no longer be used for future checkouts."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRevokeWallet(target)
                        walletPendingRevoke = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text(stringResource(R.string.wallets_action_revoke))
                }
            },
            dismissButton = {
                TextButton(onClick = { walletPendingRevoke = null }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun VaultHeroCard(
    activeCount: Int,
    pendingCount: Int,
    onLinkClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = VaultObsidianStart,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(24.dp)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(VaultObsidianStart, VaultObsidianEnd)
                    )
                )
                .padding(22.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.wallets_header),
                            style = MaterialTheme.typography.headlineMedium,
                            color = Color.White,
                        )
                        Text(
                            text = stringResource(R.string.wallets_subhead),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFA7B7CB),
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = VaultEmeraldGlow.copy(alpha = 0.16f),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = VaultEmeraldGlow,
                            modifier = Modifier.padding(10.dp).size(22.dp),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    VaultMetricTile(
                        label = "Active Tokens",
                        value = activeCount.toString(),
                        accent = VaultEmeraldGlow,
                        modifier = Modifier.weight(1f),
                    )
                    VaultMetricTile(
                        label = "Pending Auth",
                        value = pendingCount.toString(),
                        accent = VaultGoldAccent,
                        modifier = Modifier.weight(1f),
                    )
                }

                Button(
                    onClick = onLinkClick,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VaultEmeraldGlow,
                        contentColor = VaultObsidianStart,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("link_ewallet_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.wallets_link_cta),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    )
                }
            }
        }
    }
}

@Composable
private fun VaultMetricTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color.White.copy(alpha = 0.06f),
        modifier = modifier.border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(16.dp)),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = Color(0xFF9FB0C7),
            )
            Text(
                text = value,
                style = MaterialTheme.typography.headlineMedium,
                color = accent,
            )
        }
    }
}

@Composable
private fun EmptyWalletsStateCard(
    onLinkClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(24.dp)),
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_empty_wallets_1797788434723),
                contentDescription = stringResource(R.string.cd_empty_wallets),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(176.dp)
                    .clip(RoundedCornerShape(18.dp)),
            )
            Text(
                text = stringResource(R.string.wallets_empty_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.wallets_empty_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FilledTonalButton(
                onClick = onLinkClick,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("empty_link_ewallet_button"),
            ) {
                Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.twa_submit_cta))
            }
        }
    }
}

@Composable
private fun TokenizedWalletCard(
    wallet: TokenizedWallet,
    isPolling: Boolean,
    onPayClick: () -> Unit,
    onPollClick: () -> Unit,
    onSetDefaultClick: () -> Unit,
    onRevokeClick: () -> Unit,
    onCopyToken: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    val status = wallet.walletStatusEnum()
    val channel = wallet.channelEnum()
    val tokenPreview = maskTokenForDisplay(wallet.customerToken.ifBlank { wallet.paymentTokenRef })

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
            .testTag("wallet_card_${wallet.channelCode}"),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WalletBrandBadge(channel = channel)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = wallet.aliasLabel,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (wallet.defaultWallet) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.primaryContainer,
                            ) {
                                Text(
                                    text = stringResource(R.string.wallets_badge_default),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                    Text(
                        text = "${wallet.providerName} • ${wallet.channelCode} • ${wallet.currencyCode}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                StatusPill(
                    label = status.label,
                    accentColor = walletStatusColor(status),
                )
            }

            // Masked Token & Account Detail Strip
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = wallet.maskedAccount,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = tokenPreview,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(
                        onClick = {
                            val toCopy = wallet.customerToken.ifBlank { wallet.paymentTokenRef }
                            if (toCopy.isNotBlank()) {
                                clipboard.setText(AnnotatedString(toCopy))
                                onCopyToken()
                            }
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = stringResource(R.string.cd_copy_token),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            // Action Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when (status) {
                    WalletStatus.ACTIVE -> {
                        Button(
                            onClick = onPayClick,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("wallet_pay_button_${wallet.channelCode}"),
                        ) {
                            Text(stringResource(R.string.wallets_action_pay))
                        }
                        if (!wallet.defaultWallet) {
                            IconButton(
                                onClick = onSetDefaultClick,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.StarOutline,
                                    contentDescription = stringResource(R.string.wallets_action_set_default),
                                )
                            }
                        } else {
                            IconButton(onClick = {}, enabled = false) {
                                Icon(
                                    imageVector = Icons.Rounded.Star,
                                    contentDescription = stringResource(R.string.wallets_badge_default),
                                    tint = VaultGoldAccent,
                                )
                            }
                        }
                    }

                    WalletStatus.PENDING_BINDING -> {
                        FilledTonalButton(
                            onClick = onPollClick,
                            enabled = !isPolling,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                        ) {
                            if (isPolling) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Checking 2C2P…")
                            } else {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.wallets_action_verify))
                            }
                        }
                    }

                    WalletStatus.REVOKED, WalletStatus.FAILED -> {
                        OutlinedButton(
                            onClick = onPollClick,
                            enabled = false,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                        ) {
                            Text(status.label)
                        }
                    }
                }

                if (status != WalletStatus.REVOKED) {
                    IconButton(onClick = onRevokeClick) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = stringResource(R.string.wallets_action_revoke),
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TokenizeWalletSheetContent(
    isSubmitting: Boolean,
    activeStepLabel: String?,
    defaultName: String,
    defaultEmail: String,
    onSubmit: (
        channel: EWalletChannel,
        currency: SupportedCurrency,
        alias: String,
        name: String,
        email: String,
        mobile: String,
    ) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedChannel by remember { mutableStateOf(EWalletChannel.GRAB) }
    var selectedCurrency by remember { mutableStateOf(EWalletChannel.GRAB.defaultCurrency) }
    var alias by remember { mutableStateOf("Primary GrabPay") }
    var name by remember { mutableStateOf(defaultName) }
    var email by remember { mutableStateOf(defaultEmail) }
    var mobile by remember { mutableStateOf("+6591234567") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = stringResource(R.string.twa_sheet_title),
            style = MaterialTheme.typography.headlineSmall,
        )
        Text(
            text = stringResource(R.string.twa_sheet_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // Zero-Authorization Protocol Callout
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = "0.00 Charge • Sends tokenizeOnly=true to POST /payment/4.3/paymentToken followed by DigitalPayment doPayment.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }

        Text(
            text = stringResource(R.string.twa_channel_label),
            style = MaterialTheme.typography.labelLarge,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            EWalletChannel.entries.forEach { channel ->
                FilterChip(
                    selected = selectedChannel == channel,
                    onClick = {
                        selectedChannel = channel
                        selectedCurrency = channel.defaultCurrency
                        alias = "Primary ${channel.displayName}"
                    },
                    label = { Text("${channel.displayName} (${channel.channelCode})") },
                    modifier = Modifier.testTag("channel_chip_${channel.channelCode}"),
                )
            }
        }

        Text(
            text = stringResource(R.string.twa_currency_label),
            style = MaterialTheme.typography.labelLarge,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SupportedCurrency.entries.forEach { currency ->
                FilterChip(
                    selected = selectedCurrency == currency,
                    onClick = { selectedCurrency = currency },
                    label = { Text("${currency.code} (${currency.symbol})") },
                )
            }
        }

        OutlinedTextField(
            value = alias,
            onValueChange = { if (it.length <= 60) alias = it },
            label = { Text(stringResource(R.string.twa_alias_label)) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("twa_alias_input"),
        )
        OutlinedTextField(
            value = name,
            onValueChange = { if (it.length <= 80) name = it },
            label = { Text(stringResource(R.string.twa_name_label)) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("twa_name_input"),
        )
        OutlinedTextField(
            value = email,
            onValueChange = { if (it.length <= 100) email = it },
            label = { Text(stringResource(R.string.twa_email_label)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("twa_email_input"),
        )
        OutlinedTextField(
            value = mobile,
            onValueChange = { if (it.length <= 24) mobile = it },
            label = { Text(stringResource(R.string.twa_mobile_label)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("twa_mobile_input"),
        )

        if (activeStepLabel != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Text(
                    text = activeStepLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedButton(
                onClick = onDismiss,
                enabled = !isSubmitting,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp),
            ) {
                Text("Cancel")
            }
            Button(
                onClick = {
                    onSubmit(selectedChannel, selectedCurrency, alias, name, email, mobile)
                },
                enabled = !isSubmitting,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1.7f)
                    .height(52.dp)
                    .testTag("submit_tokenization_button"),
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.twa_submitting))
                } else {
                    Text(stringResource(R.string.twa_submit_cta))
                }
            }
        }
    }
}
