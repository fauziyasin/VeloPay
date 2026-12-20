package com.example

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.VeloPayRepository
import com.example.model.isSafeGatewayRedirectUrl
import com.example.network.TwoC2pGatewayClient
import com.example.notifications.PaymentNotificationManager
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.signOutSafely
import com.example.ui.screens.AlertsScreen
import com.example.ui.screens.CheckoutScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.WalletsScreen
import com.example.ui.theme.VeloPayTheme
import com.example.viewmodel.UiState
import com.example.viewmodel.VeloPayViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

private const val ROUTE_WALLETS = "wallets"
private const val ROUTE_CHECKOUT = "checkout"
private const val ROUTE_HISTORY = "history"
private const val ROUTE_ALERTS = "alerts"

private data class NavDestinationItem(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
)

private val TopLevelDestinations = listOf(
    NavDestinationItem(
        route = ROUTE_WALLETS,
        labelRes = R.string.nav_wallets,
        selectedIcon = Icons.Rounded.AccountBalanceWallet,
        unselectedIcon = Icons.Outlined.AccountBalanceWallet,
        testTag = "nav_wallets",
    ),
    NavDestinationItem(
        route = ROUTE_CHECKOUT,
        labelRes = R.string.nav_checkout,
        selectedIcon = Icons.Rounded.Payments,
        unselectedIcon = Icons.Outlined.Payments,
        testTag = "nav_checkout",
    ),
    NavDestinationItem(
        route = ROUTE_HISTORY,
        labelRes = R.string.nav_history,
        selectedIcon = Icons.AutoMirrored.Rounded.ReceiptLong,
        unselectedIcon = Icons.AutoMirrored.Outlined.ReceiptLong,
        testTag = "nav_history",
    ),
    NavDestinationItem(
        route = ROUTE_ALERTS,
        labelRes = R.string.nav_alerts,
        selectedIcon = Icons.Rounded.Notifications,
        unselectedIcon = Icons.Outlined.Notifications,
        testTag = "nav_alerts",
    ),
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            VeloPayTheme {
                VeloPayRoot()
            }
        }
    }
}

@Composable
fun VeloPayRoot() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(
            onAuthSuccess = { currentUser = Firebase.auth.currentUser }
        )
    } else {
        key(user.uid) {
            VeloPayAuthenticatedShell(
                currentUserId = user.uid,
                userDisplayName = user.displayName.orEmpty(),
                userEmail = user.email.orEmpty(),
            )
        }
    }
}

@Composable
private fun VeloPayAuthenticatedShell(
    currentUserId: String,
    userDisplayName: String,
    userEmail: String,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val notificationManager = remember(context) {
        PaymentNotificationManager(context.applicationContext)
    }

    val viewModel: VeloPayViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                VeloPayViewModel(
                    repository = VeloPayRepository(db),
                    gatewayClient = TwoC2pGatewayClient(),
                    notificationManager = PaymentNotificationManager(app.applicationContext),
                    currentUserId = currentUserId,
                )
            }
        }
    )

    val walletsState by viewModel.walletsState.collectAsStateWithLifecycle()
    val transactionsState by viewModel.transactionsState.collectAsStateWithLifecycle()
    val notificationsState by viewModel.notificationsState.collectAsStateWithLifecycle()
    val actionState by viewModel.actionState.collectAsStateWithLifecycle()
    val gatewayInitState by viewModel.gatewayInitState.collectAsStateWithLifecycle()

    val unreadAlertsCount = remember(notificationsState) {
        (notificationsState as? UiState.Success)?.data?.count { !it.readFlag } ?: 0
    }

    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    var preselectedCheckoutWalletId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(actionState.snackbarMessage) {
        val msg = actionState.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeSnackbar()
    }

    val openVerifiedConsentUrl: (String) -> Unit = { url ->
        if (isSafeGatewayRedirectUrl(url)) {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            }.onFailure {
                viewModel.showMessage("No browser available to open 2C2P consent page.")
            }
        } else {
            viewModel.showMessage("Blocked untrusted redirect URL.")
        }
    }

    LaunchedEffect(actionState.pendingConsentUrl) {
        val url = actionState.pendingConsentUrl ?: return@LaunchedEffect
        viewModel.consumeConsentUrl()
        openVerifiedConsentUrl(url)
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination

    val navigateToTab: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useNavigationRail) {
                    NavigationBar {
                        TopLevelDestinations.forEach { item ->
                            val selected = currentDestination?.hierarchy?.any { it.route == item.route } == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateToTab(item.route) },
                                icon = {
                                    NavTabIcon(
                                        item = item,
                                        selected = selected,
                                        unreadCount = if (item.route == ROUTE_ALERTS) unreadAlertsCount else 0,
                                    )
                                },
                                label = { Text(stringResource(item.labelRes)) },
                                modifier = Modifier.testTag(item.testTag),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavigationRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        Spacer(Modifier.weight(0.2f))
                        TopLevelDestinations.forEach { item ->
                            val selected = currentDestination?.hierarchy?.any { it.route == item.route } == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateToTab(item.route) },
                                icon = {
                                    NavTabIcon(
                                        item = item,
                                        selected = selected,
                                        unreadCount = if (item.route == ROUTE_ALERTS) unreadAlertsCount else 0,
                                    )
                                },
                                label = { Text(stringResource(item.labelRes)) },
                                modifier = Modifier.testTag(item.testTag),
                            )
                        }
                        Spacer(Modifier.weight(1f))
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = ROUTE_WALLETS,
                    modifier = Modifier.weight(1f),
                ) {
                    composable(ROUTE_WALLETS) {
                        WalletsScreen(
                            walletsState = walletsState,
                            actionState = actionState,
                            gatewayInitState = gatewayInitState,
                            isGatewayConfigured = viewModel.isGatewayConfigured,
                            gatewayEndpoint = viewModel.gatewayClient.gatewayEndpointDisplay(),
                            defaultUserName = userDisplayName,
                            defaultUserEmail = userEmail,
                            onSelectLocale = { code -> viewModel.selectGatewayLocale(code) },
                            onRefreshLocales = { viewModel.refreshGatewayInitialization() },
                            onStartTokenization = { channel, currency, alias, name, email, mobile, onDone ->
                                viewModel.startTokenizationWithoutAuth(
                                    channel = channel,
                                    currency = currency,
                                    aliasLabel = alias,
                                    customerName = name,
                                    customerEmail = email,
                                    mobileNo = mobile,
                                    onComplete = onDone,
                                )
                            },
                            onPayWithWallet = { wallet ->
                                preselectedCheckoutWalletId = wallet.id
                                navigateToTab(ROUTE_CHECKOUT)
                            },
                            onPollWalletStatus = { wallet ->
                                viewModel.pollWalletBindingStatus(wallet)
                            },
                            onSetDefaultWallet = { walletId ->
                                viewModel.setDefaultWallet(walletId)
                            },
                            onRevokeWallet = { wallet ->
                                viewModel.revokeWallet(wallet)
                            },
                            onCopyMessage = { msg -> viewModel.showMessage(msg) },
                        )
                    }

                    composable(ROUTE_CHECKOUT) {
                        CheckoutScreen(
                            walletsState = walletsState,
                            preselectedWalletId = preselectedCheckoutWalletId,
                            actionState = actionState,
                            isGatewayConfigured = viewModel.isGatewayConfigured,
                            gatewayEndpoint = viewModel.gatewayClient.gatewayEndpointDisplay(),
                            defaultCustomerName = userDisplayName,
                            defaultCustomerEmail = userEmail,
                            onNavigateToWallets = { navigateToTab(ROUTE_WALLETS) },
                            onExecutePayment = { wallet, amountCents, desc, name, email, onDone ->
                                viewModel.executeTokenizedPayment(
                                    wallet = wallet,
                                    amountCents = amountCents,
                                    description = desc,
                                    customerName = name,
                                    customerEmail = email,
                                    onComplete = {
                                        onDone()
                                        navigateToTab(ROUTE_HISTORY)
                                    },
                                )
                            },
                        )
                    }

                    composable(ROUTE_HISTORY) {
                        HistoryScreen(
                            transactionsState = transactionsState,
                            actionState = actionState,
                            onPollTransaction = { tx -> viewModel.pollTransactionStatus(tx) },
                            onOpenConsentUrl = openVerifiedConsentUrl,
                        )
                    }

                    composable(ROUTE_ALERTS) {
                        AlertsScreen(
                            notificationsState = notificationsState,
                            gatewayInitState = gatewayInitState,
                            notificationManager = notificationManager,
                            isGatewayConfigured = viewModel.isGatewayConfigured,
                            gatewayEndpoint = viewModel.gatewayClient.gatewayEndpointDisplay(),
                            userDisplayName = userDisplayName,
                            userEmail = userEmail,
                            onSelectLocale = { code -> viewModel.selectGatewayLocale(code) },
                            onRefreshLocales = { viewModel.refreshGatewayInitialization() },
                            onMarkNotificationRead = { id -> viewModel.markNotificationRead(id) },
                            onMarkAllRead = { viewModel.markAllNotificationsRead() },
                            onSignOutClick = {
                                signOutSafely(
                                    credentialManager = credentialManager,
                                    scope = scope,
                                )
                            },
                            onPermissionMessage = { msg -> viewModel.showMessage(msg) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NavTabIcon(
    item: NavDestinationItem,
    selected: Boolean,
    unreadCount: Int,
) {
    val iconVector = if (selected) item.selectedIcon else item.unselectedIcon
    val label = stringResource(item.labelRes)
    if (unreadCount > 0) {
        BadgedBox(
            badge = {
                Badge {
                    Text(if (unreadCount > 99) "99+" else unreadCount.toString())
                }
            }
        ) {
            Icon(imageVector = iconVector, contentDescription = label)
        }
    } else {
        Icon(imageVector = iconVector, contentDescription = label)
    }
}
