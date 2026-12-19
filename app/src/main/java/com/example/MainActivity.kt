package com.example

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.MainViewModel
import com.example.ui.components.TikSaverSplashOverlay
import com.example.ui.screens.AboutScreen
import com.example.ui.screens.DownloadsScreen
import com.example.ui.screens.HelpSupportScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.PrivacyPolicyScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TermsOfServiceScreen
import com.example.ui.theme.TikSaverTheme
import com.example.util.IntentUtils
import kotlinx.coroutines.delay

private enum class MainTab(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    HOME(
        labelRes = R.string.nav_home,
        selectedIcon = Icons.Rounded.Home,
        unselectedIcon = Icons.Outlined.Home,
        testTag = "nav_home"
    ),
    DOWNLOADS(
        labelRes = R.string.nav_downloads,
        selectedIcon = Icons.Rounded.Download,
        unselectedIcon = Icons.Outlined.Download,
        testTag = "nav_downloads"
    ),
    SETTINGS(
        labelRes = R.string.nav_settings,
        selectedIcon = Icons.Rounded.Settings,
        unselectedIcon = Icons.Outlined.Settings,
        testTag = "nav_settings"
    )
}

private enum class SecondaryScreen {
    NONE,
    ABOUT,
    PRIVACY_POLICY,
    TERMS_OF_SERVICE,
    HELP_SUPPORT
}

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels {
        val app = application as TikSaverApp
        MainViewModel.Factory(app.downloadRepository, app.settingsDataStore)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        handleShareIntent(intent)

        setContent {
            val preferences by viewModel.preferences.collectAsStateWithLifecycle()

            TikSaverTheme(
                themeMode = preferences.themeMode,
                accentColor = preferences.accentColor,
                dynamicColor = preferences.dynamicColor
            ) {
                TikSaverRoot(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShareIntent(intent)
    }

    private fun handleShareIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.action == Intent.ACTION_SEND && intent.type?.startsWith("text/") == true) {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
                ?: intent.clipData?.getItemAt(0)?.coerceToText(this)?.toString()
            if (!sharedText.isNullOrBlank()) {
                viewModel.handleIncomingShareText(sharedText)
                // Consume the intent so rotation does not re-trigger the share
                intent.action = Intent.ACTION_MAIN
                intent.removeExtra(Intent.EXTRA_TEXT)
            }
        }
    }
}

@Composable
private fun TikSaverRoot(viewModel: MainViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val homeState by viewModel.homeState.collectAsStateWithLifecycle()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val latestDownload by viewModel.latestDownload.collectAsStateWithLifecycle()
    val missingFileIds by viewModel.missingFileIds.collectAsStateWithLifecycle()
    val storageStats by viewModel.storageStats.collectAsStateWithLifecycle()
    val navigateToHomeTrigger by viewModel.navigateToHomeTrigger.collectAsStateWithLifecycle()

    var currentTab by rememberSaveable { mutableStateOf(MainTab.HOME) }
    var secondaryScreen by rememberSaveable { mutableStateOf(SecondaryScreen.NONE) }
    var legalFromAbout by rememberSaveable { mutableStateOf(false) }
    var showSplash by rememberSaveable { mutableStateOf(true) }

    val closeLegal: () -> Unit = {
        secondaryScreen = if (legalFromAbout) SecondaryScreen.ABOUT else SecondaryScreen.NONE
        legalFromAbout = false
    }

    // Brief purple splash screen transitioning straight to Home
    LaunchedEffect(Unit) {
        if (showSplash) {
            delay(650L)
            showSplash = false
        }
    }

    // Jump straight to Home when a share intent arrives while app is open
    LaunchedEffect(navigateToHomeTrigger) {
        if (navigateToHomeTrigger > 0L) {
            currentTab = MainTab.HOME
            secondaryScreen = SecondaryScreen.NONE
            legalFromAbout = false
        }
    }

    // Check clipboard on resume when auto-paste preference is enabled
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.onClipboardChecked(IntentUtils.readClipboardText(context))
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useRail = maxWidth >= 600.dp

                val showChrome = secondaryScreen == SecondaryScreen.NONE

                val contentBlock: @Composable (Modifier) -> Unit = { contentModifier ->
                    Crossfade(
                        targetState = Pair(currentTab, secondaryScreen),
                        animationSpec = tween(durationMillis = 180),
                        label = "screen_crossfade",
                        modifier = contentModifier
                    ) { (tab, secondary) ->
                        when (secondary) {
                            SecondaryScreen.ABOUT -> AboutScreen(
                                onBack = { secondaryScreen = SecondaryScreen.NONE },
                                onOpenPrivacyPolicy = {
                                    legalFromAbout = true
                                    secondaryScreen = SecondaryScreen.PRIVACY_POLICY
                                },
                                onOpenTerms = {
                                    legalFromAbout = true
                                    secondaryScreen = SecondaryScreen.TERMS_OF_SERVICE
                                }
                            )
                            SecondaryScreen.PRIVACY_POLICY -> PrivacyPolicyScreen(
                                onBack = closeLegal
                            )
                            SecondaryScreen.TERMS_OF_SERVICE -> TermsOfServiceScreen(
                                onBack = closeLegal
                            )
                            SecondaryScreen.HELP_SUPPORT -> HelpSupportScreen(
                                onBack = { secondaryScreen = SecondaryScreen.NONE }
                            )
                            SecondaryScreen.NONE -> when (tab) {
                                MainTab.HOME -> HomeScreen(
                                    state = homeState,
                                    latestDownload = latestDownload,
                                    onLinkChanged = { viewModel.onLinkChanged(it, fromShare = false) },
                                    onPasteClicked = {
                                        val clip = IntentUtils.readClipboardText(context)
                                        if (clip.isNullOrBlank()) {
                                            Toast.makeText(
                                                context,
                                                context.getString(R.string.clipboard_empty),
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        } else {
                                            viewModel.onLinkChanged(clip, fromShare = false)
                                        }
                                    },
                                    onClearClicked = viewModel::clearLink,
                                    onPrimaryActionClicked = viewModel::startPrimaryAction,
                                    onCancelClicked = viewModel::cancelDownload,
                                    onApplyClipboardLink = viewModel::applyDetectedClipboardLink,
                                    onDismissClipboardLink = viewModel::dismissDetectedClipboardLink,
                                    onOpenDownloadsTab = { currentTab = MainTab.DOWNLOADS }
                                )
                                MainTab.DOWNLOADS -> DownloadsScreen(
                                    downloads = downloads,
                                    missingFileIds = missingFileIds,
                                    onDeleteVideo = viewModel::deleteDownload,
                                    onGoToHome = { currentTab = MainTab.HOME }
                                )
                                MainTab.SETTINGS -> SettingsScreen(
                                    preferences = preferences,
                                    storageStats = storageStats,
                                    onRefreshStorage = viewModel::refreshStorageStats,
                                    onThemeModeChange = viewModel::setThemeMode,
                                    onAccentColorChange = viewModel::setAccentColor,
                                    onDynamicColorChange = viewModel::setDynamicColor,
                                    onWifiOnlyChange = viewModel::setWifiOnly,
                                    onAutoPasteChange = viewModel::setAutoPasteLink,
                                    onExtractMetadataChange = viewModel::setExtractMetadata,
                                    onClearHistory = viewModel::clearHistory,
                                    onOpenPrivacyPolicy = {
                                        legalFromAbout = false
                                        secondaryScreen = SecondaryScreen.PRIVACY_POLICY
                                    },
                                    onOpenTerms = {
                                        legalFromAbout = false
                                        secondaryScreen = SecondaryScreen.TERMS_OF_SERVICE
                                    },
                                    onOpenHelp = {
                                        legalFromAbout = false
                                        secondaryScreen = SecondaryScreen.HELP_SUPPORT
                                    },
                                    onOpenAbout = {
                                        legalFromAbout = false
                                        secondaryScreen = SecondaryScreen.ABOUT
                                    }
                                )
                            }
                        }
                    }
                }

                Scaffold(
                    contentWindowInsets = WindowInsets.safeDrawing,
                    bottomBar = {
                        if (!useRail && showChrome) {
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                            ) {
                                MainTab.entries.forEach { tab ->
                                    val selected = currentTab == tab
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { currentTab = tab },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                contentDescription = stringResource(tab.labelRes)
                                            )
                                        },
                                        label = {
                                            Text(
                                                text = stringResource(tab.labelRes),
                                                maxLines = 1
                                            )
                                        },
                                        modifier = Modifier.testTag(tab.testTag)
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    if (useRail && showChrome) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        ) {
                            NavigationRail(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                            ) {
                                MainTab.entries.forEach { tab ->
                                    val selected = currentTab == tab
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = { currentTab = tab },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                contentDescription = stringResource(tab.labelRes)
                                            )
                                        },
                                        label = {
                                            Text(
                                                text = stringResource(tab.labelRes),
                                                maxLines = 1
                                            )
                                        },
                                        modifier = Modifier.testTag(tab.testTag)
                                    )
                                }
                            }
                            contentBlock(Modifier.weight(1f).fillMaxSize())
                        }
                    } else {
                        contentBlock(
                            Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        )
                    }
                }
            }
        }

        // Splash overlay matching launcher icon background
        TikSaverSplashOverlay(visible = showSplash)
    }
}
