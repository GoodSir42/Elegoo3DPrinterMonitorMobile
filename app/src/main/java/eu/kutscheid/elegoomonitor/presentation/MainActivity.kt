package eu.kutscheid.elegoomonitor.presentation

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import eu.kutscheid.elegoomonitor.R
import eu.kutscheid.elegoomonitor.presentation.notification.RequestNotificationPermission
import eu.kutscheid.elegoomonitor.ui.theme.ElegooMonitorTheme
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

class MainActivity : ComponentActivity() {
    /**
     * Destination a deep link (e.g. a widget tap) asked for, until the nav stack has shown it. The
     * activity is singleTask, so later links arrive via [onNewIntent] and reuse the existing stack.
     */
    private var pendingDeepLink by mutableStateOf<DeepLink?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        DeepLinks.from(intent)?.let { pendingDeepLink = it }
    }

    // LoadingIndicator is still behind the expressive opt-in.
    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // On recreation the restored back stack already reflects the link.
        if (savedInstanceState == null) pendingDeepLink = DeepLinks.from(intent)
        enableEdgeToEdge()
        setContent {
            ElegooMonitorTheme {
                // Create a back stack, specifying the key the app should start with
                val backStack = rememberNavBackStack(Destination.InitialLoading)
                // Discovery keeps retrying while this is missing and picks up once it is granted.
                val localNetworkPermission = rememberLocalNetworkPermissionState()
                // Finished-print notifications from the widget refresh; asked after the network one.
                RequestNotificationPermission(enabled = localNetworkPermission.isGranted)
                val printerViewModel = koinViewModel<PrinterInfoViewModel>()
                val printerList by printerViewModel.printerInfo.collectAsStateWithLifecycle()

                val hasPrinters = printerList.isNotEmpty()
                val deepLink = pendingDeepLink
                LaunchedEffect(hasPrinters, deepLink) {
                    if (backStack.last() == Destination.InitialLoading) {
                        // A deep link waits here too: until discovery finds printers there's nothing to show.
                        if (!hasPrinters) return@LaunchedEffect
                        backStack.clear()
                        backStack.add(Destination.PrinterList)
                    }
                    if (deepLink != null) {
                        backStack.navigateTo(deepLink)
                        pendingDeepLink = null
                    }
                }

                SharedTransitionLayout {
                    CompositionLocalProvider(LocalSharedTransitionScope provides this) {
                        NavDisplay(
                            backStack = backStack,
                            onBack = { backStack.removeLastOrNull() }
                        ) { key ->
                            when (key) {
                                is Destination.InitialLoading -> NavEntry(key) {
                                    Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                                        Column(
                                            verticalArrangement = Arrangement.Center,
                                            modifier = Modifier
                                                .padding(innerPadding)
                                                .fillMaxSize()
                                                .padding(16.dp)
                                        ) {
                                            if (localNetworkPermission.isGranted) {
                                                Text(
                                                    stringResource(R.string.main_scanning_and_waiting),
                                                    style = MaterialTheme.typography.headlineLarge,
                                                    textAlign = TextAlign.Center,
                                                    modifier = Modifier.align(Alignment.CenterHorizontally)
                                                )
                                                LoadingIndicator(
                                                    modifier = Modifier
                                                        .size(120.dp)
                                                        .align(
                                                            Alignment.CenterHorizontally
                                                        )
                                                )
                                            } else {
                                                Text(
                                                    stringResource(R.string.local_network_permission_rationale),
                                                    style = MaterialTheme.typography.headlineSmall,
                                                    textAlign = TextAlign.Center,
                                                    modifier = Modifier.align(Alignment.CenterHorizontally)
                                                )
                                                Button(
                                                    onClick = localNetworkPermission::request,
                                                    shapes = ButtonDefaults.shapes(),
                                                    modifier = Modifier
                                                        .padding(top = 24.dp)
                                                        .align(Alignment.CenterHorizontally)
                                                ) {
                                                    Text(stringResource(R.string.local_network_permission_grant))
                                                }
                                            }
                                        }
                                    }
                                }

                                is Destination.PrinterList -> NavEntry(key) {
                                    val scrollBehavior =
                                        TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
                                    Scaffold(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .nestedScroll(scrollBehavior.nestedScrollConnection),
                                        contentWindowInsets = WindowInsets(),
                                        topBar = {
                                            MediumFlexibleTopAppBar(
                                                scrollBehavior = scrollBehavior,
                                                title = { Text(stringResource(R.string.app_name)) },
                                                actions = {
                                                    IconButton(
                                                        onClick = { backStack.add(Destination.LicenseOverview) },
                                                        shapes = IconButtonDefaults.shapes(),
                                                    ) {
                                                        Icon(
                                                            painterResource(R.drawable.ic_info),
                                                            contentDescription = stringResource(R.string.licenses)
                                                        )
                                                    }
                                                },
                                                modifier = Modifier.sharedBounds(topBar())
                                            )
                                        }
                                    ) { innerPadding ->
                                        PrinterListScreen(
                                            printers = printerList,
                                            onPrinterSelected = { printerId ->
                                                backStack.add(Destination.PrinterDetail(printerId))
                                            },
                                            contentPadding = innerPadding,
                                        )
                                    }
                                }

                                is Destination.PrinterDetail -> NavEntry(key) {
                                    val viewModel =
                                        koinViewModel<PrinterDetailViewModel>(
                                            key = "detail_${key.printerId}",
                                            parameters = {
                                                parametersOf(key.printerId)
                                            })
                                    val printer by viewModel.printer.collectAsStateWithLifecycle()
                                    val videoStreamUrl by viewModel.videoStreamUrl.collectAsStateWithLifecycle()

                                    val scrollBehavior =
                                        TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
                                    Scaffold(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .nestedScroll(scrollBehavior.nestedScrollConnection),
                                        contentWindowInsets = WindowInsets(),
                                        topBar = {
                                            MediumFlexibleTopAppBar(
                                                scrollBehavior = scrollBehavior,
                                                subtitle = printer?.let { { Text(it.type.displayName) } },
                                            title = {
                                                printer?.let { (val id, val name) ->
                                                    Text(
                                                        name,
                                                        modifier = Modifier.sharedBounds(
                                                            printerNameKey(id)
                                                        )
                                                    )
                                                }
                                            }, navigationIcon = {
                                                    IconButton(
                                                        onClick = { backStack.removeLastOrNull() },
                                                        shapes = IconButtonDefaults.shapes(),
                                                    ) {
                                                    Icon(
                                                        painterResource(R.drawable.ic_arrow_back),
                                                        contentDescription = stringResource(R.string.back)
                                                    )
                                                }
                                            },
                                            modifier = Modifier.sharedBounds(topBar())
                                        )
                                    }) { innerPadding ->

                                        printer?.let {
                                            PrinterDetailScreen(
                                                printer = it,
                                                videoStreamUrl = videoStreamUrl,
                                                onLightChange = viewModel::setLight,
                                                contentPadding = innerPadding + WindowInsets.systemBars.only(
                                                    WindowInsetsSides.Bottom
                                                ).asPaddingValues()
                                            )
                                        }
                                    }
                                }

                                is Destination.LicenseOverview -> NavEntry(key) {
                                    Scaffold(
                                        modifier = Modifier.fillMaxSize(),
                                        topBar = {
                                            TopAppBar(
                                                title = { Text(stringResource(R.string.licenses)) },
                                                navigationIcon = {
                                                    IconButton(
                                                        onClick = { backStack.removeLastOrNull() },
                                                        shapes = IconButtonDefaults.shapes(),
                                                    ) {
                                                        Icon(
                                                            painterResource(R.drawable.ic_arrow_back),
                                                            contentDescription = stringResource(R.string.back)
                                                        )
                                                    }
                                                }
                                            )
                                        }
                                    ) { innerPadding ->
                                        LicenseOverviewScreen(
                                            modifier = Modifier.padding(
                                                innerPadding
                                            )
                                        )
                                    }
                                }

                                else -> NavEntry(key) {
                                    Text("Unknown destination")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
