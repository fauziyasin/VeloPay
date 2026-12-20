package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.model.EWalletChannel
import com.example.model.NotificationStatus
import com.example.model.TransactionStatus
import com.example.model.WalletStatus
import com.example.network.JwtSelfTestResult
import com.example.network.PgwJwtSigner
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.StatusFailedColor
import com.example.ui.theme.StatusPendingColor
import com.example.ui.theme.StatusSettledColor
import com.example.ui.theme.StatusTokenizedColor
import com.example.ui.theme.VaultGoldAccent
import com.example.viewmodel.GatewayInitUiState

@Composable
fun StatusPill(
    label: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = accentColor.copy(alpha = 0.14f),
        modifier = modifier.border(1.dp, accentColor.copy(alpha = 0.35f), RoundedCornerShape(50)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(accentColor)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = accentColor,
                maxLines = 1,
            )
        }
    }
}

fun walletStatusColor(status: WalletStatus): Color = when (status) {
    WalletStatus.ACTIVE -> StatusSettledColor
    WalletStatus.PENDING_BINDING -> StatusPendingColor
    WalletStatus.REVOKED -> Color(0xFF64748B)
    WalletStatus.FAILED -> StatusFailedColor
}

fun transactionStatusColor(status: TransactionStatus): Color = when (status) {
    TransactionStatus.SETTLED -> StatusSettledColor
    TransactionStatus.AUTHORIZED -> StatusTokenizedColor
    TransactionStatus.INITIATED, TransactionStatus.PENDING -> StatusPendingColor
    TransactionStatus.FAILED, TransactionStatus.CANCELLED -> StatusFailedColor
}

fun notificationStatusColor(status: NotificationStatus): Color = when (status) {
    NotificationStatus.SETTLED, NotificationStatus.TOKENIZED -> StatusSettledColor
    NotificationStatus.AUTHORIZED -> StatusTokenizedColor
    NotificationStatus.INITIATED, NotificationStatus.PENDING -> StatusPendingColor
    NotificationStatus.FAILED, NotificationStatus.CANCELLED -> StatusFailedColor
}

@Composable
fun WalletBrandBadge(
    channel: EWalletChannel,
    modifier: Modifier = Modifier,
) {
    val brandColor = Color(channel.accentHex)
    Box(
        modifier = modifier
            .size(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(brandColor.copy(alpha = 0.14f))
            .border(1.dp, brandColor.copy(alpha = 0.35f), RoundedCornerShape(14.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = channel.channelCode.take(3),
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = MonoFontFamily,
                fontWeight = FontWeight.Bold,
            ),
            color = brandColor,
            maxLines = 1,
        )
    }
}

@Composable
fun GatewaySecretsNoticeCard(
    isConfigured: Boolean,
    endpointUrl: String,
    modifier: Modifier = Modifier,
) {
    if (isConfigured) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = StatusSettledColor.copy(alpha = 0.1f),
            modifier = modifier
                .fillMaxWidth()
                .border(1.dp, StatusSettledColor.copy(alpha = 0.3f), RoundedCornerShape(16.dp)),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Verified,
                    contentDescription = null,
                    tint = StatusSettledColor,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.gateway_live_ready),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = endpointUrl,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    } else {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = VaultGoldAccent.copy(alpha = 0.12f),
            modifier = modifier
                .fillMaxWidth()
                .border(1.dp, VaultGoldAccent.copy(alpha = 0.38f), RoundedCornerShape(16.dp)),
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Key,
                    contentDescription = null,
                    tint = VaultGoldAccent,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(10.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.gateway_secrets_needed),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.gateway_secrets_banner_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
fun GatewayLocaleCard(
    initState: GatewayInitUiState,
    onSelectLocale: (String) -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        tonalElevation = 1.dp,
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp)),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Language,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.gateway_init_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = when {
                            initState.respCode != null ->
                                "PGWSDK.systemInitialization() • [${initState.respCode}] ${initState.respDesc.orEmpty()}"
                            initState.errorMessage != null -> initState.errorMessage
                            else -> stringResource(R.string.gateway_init_subtitle)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (initState.errorMessage != null) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (initState.isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .padding(12.dp)
                            .size(18.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    IconButton(
                        onClick = onRefresh,
                        modifier = Modifier.testTag("refresh_gateway_locales_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.gateway_init_refresh),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            if (initState.locales.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    initState.locales.forEach { locale ->
                        val selected = locale.code.equals(initState.selectedLocaleCode, ignoreCase = true)
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectLocale(locale.code) },
                            leadingIcon = if (!locale.iconUrl.isNullOrBlank()) {
                                {
                                    AsyncImage(
                                        model = locale.iconUrl,
                                        contentDescription = stringResource(R.string.cd_locale_flag),
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(18.dp)
                                            .clip(CircleShape),
                                    )
                                }
                            } else {
                                null
                            },
                            label = {
                                Text(
                                    text = "${locale.name} (${locale.code})",
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            },
                            modifier = Modifier.testTag("locale_chip_${locale.code}"),
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun JwtTransportCard(
    modifier: Modifier = Modifier,
) {
    var selfTestResult by remember { mutableStateOf<JwtSelfTestResult?>(null) }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        tonalElevation = 1.dp,
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp)),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.gateway_jwt_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.gateway_jwt_subtitle),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            selfTestResult?.let { res ->
                val accent = if (res.passed) StatusSettledColor else StatusFailedColor
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = accent.copy(alpha = 0.1f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(12.dp)),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = res.detail,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = accent,
                        )
                        if (res.maskedTokenPreview.isNotBlank()) {
                            Text(
                                text = res.maskedTokenPreview,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            FilledTonalButton(
                onClick = { selfTestResult = PgwJwtSigner.runSelfTest() },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("verify_jwt_signer_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Verified,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.gateway_jwt_verify_cta))
            }
        }
    }
}


