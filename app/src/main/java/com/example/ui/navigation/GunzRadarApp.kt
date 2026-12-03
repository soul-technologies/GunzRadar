package com.example.ui.navigation

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.Lan
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.credentials.CredentialManager
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.R
import com.example.data.preferences.GUEST_USER_ID
import com.example.data.preferences.LocalPreferencesState
import com.example.domain.model.LabToolId
import com.example.domain.model.TheftSirenStatus
import com.example.notifications.ReminderNotificationHelper
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.signOutUser
import com.example.ui.components.PinInputDialog
import com.example.ui.screens.AcademyScreen
import com.example.ui.screens.BluetoothRadarScreen
import com.example.ui.screens.DefenseHubScreen
import com.example.ui.screens.DeviceGuardScreen
import com.example.ui.screens.DnsShieldScreen
import com.example.ui.screens.LinkAndFileInspectorScreen
import com.example.ui.screens.MyNetworkScreen
import com.example.ui.screens.NetworkToolsScreen
import com.example.ui.screens.ReportsArchiveScreen
import com.example.ui.screens.SettingsBottomSheet
import com.example.ui.screens.WifiRadarScreen
import com.example.ui.screens.WifiShieldScreen
import com.example.ui.screens.lab.CryptoUtilsLabScreen
import com.example.ui.screens.lab.DeepApkAnalyzerLabScreen
import com.example.ui.screens.lab.DefaultCredLabScreen
import com.example.ui.screens.lab.HttpHeadersLabScreen
import com.example.ui.screens.lab.LearningLabScreen
import com.example.ui.screens.lab.PassiveReconLabScreen
import com.example.ui.screens.lab.PingTraceConnsLabScreen
import com.example.ui.screens.lab.PortScannerLabScreen
import com.example.ui.screens.lab.RogueDhcpArpLabScreen
import com.example.ui.screens.lab.ExtraToolsLabScreen
import com.example.ui.screens.lab.IrForgeScreen
import com.example.ui.screens.lab.NfcLabScreen
import com.example.ui.screens.lab.OffenseLabScreen
import com.example.ui.screens.lab.IrForgeScreen
import com.example.ui.screens.lab.NfcLabScreen
import com.example.ui.screens.lab.OffenseLabScreen
import com.example.ui.screens.lab.SecurityLabHubScreen
import com.example.ui.screens.lab.TlsCheckerLabScreen
import com.example.ui.screens.lab.WifiAnalyzerLabScreen
import com.example.ui.theme.GunzRadarTheme
import com.example.ui.viewmodel.DeviceGuardViewModel
import com.example.ui.viewmodel.SettingsViewModel
import com.example.util.LocaleHelper
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable data object WifiRadarRoute
@Serializable data object BluetoothRadarRoute
@Serializable data object WifiShieldRoute
@Serializable data object MyNetworkRoute
@Serializable data object DefenseHubRoute

@Serializable data object DnsShieldRoute
@Serializable data object InspectorRoute
@Serializable data object DeviceGuardRoute
@Serializable data object NetworkToolsRoute
@Serializable data object ReportsArchiveRoute
@Serializable data object AcademyRoute
@Serializable data object LearningLabRoute
@Serializable data object SecurityLabHubRoute
@Serializable data object ExtraToolsRoute
@Serializable data object OffenseLabRoute
@Serializable data object IrForgeRoute
@Serializable data object NfcLabRoute
@Serializable data object OffenseLabRoute
@Serializable data object IrForgeRoute
@Serializable data object NfcLabRoute
@Serializable data class LabToolRoute(val toolId: String, val prefillTarget: String = "")

private data class NavTab(
  val route: Any,
  val labelRes: Int,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
  val testTag: String,
)

private val GunzNavTabs =
  listOf(
    NavTab(
      route = WifiRadarRoute,
      labelRes = R.string.nav_wifi_radar,
      selectedIcon = Icons.Filled.Wifi,
      unselectedIcon = Icons.Outlined.Wifi,
      testTag = "nav_wifi_radar",
    ),
    NavTab(
      route = BluetoothRadarRoute,
      labelRes = R.string.nav_ble_radar,
      selectedIcon = Icons.Filled.Bluetooth,
      unselectedIcon = Icons.Outlined.Bluetooth,
      testTag = "nav_ble_radar",
    ),
    NavTab(
      route = WifiShieldRoute,
      labelRes = R.string.nav_wifi_shield,
      selectedIcon = Icons.Filled.Shield,
      unselectedIcon = Icons.Outlined.Shield,
      testTag = "nav_wifi_shield",
    ),
    NavTab(
      route = MyNetworkRoute,
      labelRes = R.string.nav_my_network,
      selectedIcon = Icons.Filled.Lan,
      unselectedIcon = Icons.Outlined.Lan,
      testTag = "nav_my_network",
    ),
    NavTab(
      route = DefenseHubRoute,
      labelRes = R.string.nav_defense_hub,
      selectedIcon = Icons.Filled.Security,
      unselectedIcon = Icons.Outlined.Security,
      testTag = "nav_defense_hub",
    ),
    NavTab(
      route = LearningLabRoute,
      labelRes = R.string.nav_lab,
      selectedIcon = Icons.Filled.Science,
      unselectedIcon = Icons.Outlined.Science,
      testTag = "nav_lab",
    ),
  )

@Composable
fun GunzRadarRoot(
  widthSizeClass: WindowWidthSizeClass,
  pendingNavTarget: String? = null,
  onConsumedNavTarget: () -> Unit = {},
  pendingAutoLockdownPrompt: Boolean = false,
  onConsumedAutoLockdownPrompt: () -> Unit = {},
  settingsViewModel: SettingsViewModel = hiltViewModel(),
) {
  val prefs by settingsViewModel.preferences.collectAsStateWithLifecycle()
  val baseContext = LocalContext.current
  val localizedContext =
    remember(baseContext, prefs.language) {
      LocaleHelper.localizedContext(baseContext, prefs.language)
    }
  val layoutDirection =
    remember(baseContext, prefs.language) {
      LocaleHelper.layoutDirectionFor(baseContext, prefs.language)
    }

  var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
  DisposableEffect(Unit) {
    val listener = FirebaseAuth.AuthStateListener { auth -> currentUser = auth.currentUser }
    Firebase.auth.addAuthStateListener(listener)
    onDispose { Firebase.auth.removeAuthStateListener(listener) }
  }

  CompositionLocalProvider(
    LocalContext provides localizedContext,
    LocalConfiguration provides localizedContext.resources.configuration,
    LocalLayoutDirection provides layoutDirection,
  ) {
    GunzRadarTheme(themeMode = prefs.themeMode) {
      val user = currentUser
      val isGuest = user == null && prefs.guestMode
      val showShell = user != null || isGuest
      AnimatedContent(
        targetState = showShell,
        transitionSpec = {
          fadeIn(tween(260)) togetherWith fadeOut(tween(200))
        },
        label = "auth_to_shell",
      ) { authenticatedOrGuest ->
        if (!authenticatedOrGuest) {
          AuthScreen(
            currentLanguage = prefs.language,
            onSelectLanguage = { lang -> settingsViewModel.setLanguage(lang, null) },
            onAuthSuccess = {
              settingsViewModel.setGuestMode(false)
              currentUser = Firebase.auth.currentUser
            },
            onContinueAsGuest = {
              settingsViewModel.setGuestMode(true)
            },
          )
        } else {
          val activeUserId = user?.uid ?: GUEST_USER_ID
          val activeDisplayName =
            user?.displayName ?: user?.email ?: stringResource(R.string.guest_user_label)
          if (user != null) {
            LaunchedEffect(user.uid) {
              if (prefs.guestMode) settingsViewModel.setGuestMode(false)
              settingsViewModel.syncUserOnLogin(user.uid)
            }
          }
          key(activeUserId) {
            GunzRadarShell(
              userId = activeUserId,
              userDisplayName = activeDisplayName,
              isGuest = isGuest,
              widthSizeClass = widthSizeClass,
              preferences = prefs,
              settingsViewModel = settingsViewModel,
              pendingNavTarget = pendingNavTarget,
              onConsumedNavTarget = onConsumedNavTarget,
              pendingAutoLockdownPrompt = pendingAutoLockdownPrompt,
              onConsumedAutoLockdownPrompt = onConsumedAutoLockdownPrompt,
            )
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GunzRadarShell(
  userId: String,
  userDisplayName: String,
  isGuest: Boolean,
  widthSizeClass: WindowWidthSizeClass,
  preferences: LocalPreferencesState,
  settingsViewModel: SettingsViewModel,
  pendingNavTarget: String?,
  onConsumedNavTarget: () -> Unit,
  pendingAutoLockdownPrompt: Boolean,
  onConsumedAutoLockdownPrompt: () -> Unit,
) {
  val navController = rememberNavController()
  val backStackEntry by navController.currentBackStackEntryAsState()
  val currentDestination = backStackEntry?.destination
  val snackbarHostState = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  val context = LocalContext.current
  val haptic = LocalHapticFeedback.current
  val credentialManager = remember(context) { CredentialManager.create(context) }
  val deviceGuardViewModel: DeviceGuardViewModel = hiltViewModel()
  val sirenStatus by deviceGuardViewModel.sirenStatus.collectAsStateWithLifecycle()

  var showSettings by remember { mutableStateOf(false) }
  var alarmPinError by remember { mutableStateOf<String?>(null) }
  val useNavigationRail = widthSizeClass != WindowWidthSizeClass.Compact

  val showSnackbar: (String) -> Unit = { message ->
    scope.launch { snackbarHostState.showSnackbar(message) }
  }

  LaunchedEffect(pendingNavTarget) {
    when (pendingNavTarget) {
      ReminderNotificationHelper.NAV_PUBLIC_WIFI_PROMPT -> {
        navController.navigate(WifiShieldRoute) {
          popUpTo(navController.graph.findStartDestination().id) { saveState = true }
          launchSingleTop = true
          restoreState = true
        }
        onConsumedNavTarget()
      }
      ReminderNotificationHelper.NAV_DEVICE_GUARD,
      ReminderNotificationHelper.NAV_SIREN_DISARM -> {
        navController.navigate(DeviceGuardRoute) { launchSingleTop = true }
        onConsumedNavTarget()
      }
    }
  }

  Scaffold(
    contentWindowInsets = WindowInsets.safeDrawing,
    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    topBar = {
      TopAppBar(
        title = {
          Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.primary,
          )
        },
        colors =
          TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surface,
          ),
        actions = {
          IconButton(
            onClick = { showSettings = true },
            modifier = Modifier.testTag("settings_button"),
          ) {
            Icon(
              imageVector = Icons.Filled.Settings,
              contentDescription = stringResource(R.string.action_settings),
              tint = MaterialTheme.colorScheme.onSurface,
            )
          }
        },
      )
    },
    bottomBar = {
      if (!useNavigationRail) {
        NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
          GunzNavTabs.forEach { tab ->
            val selected =
              currentDestination?.hasRoute(tab.route::class) == true ||
                (tab.route == DefenseHubRoute &&
                  (currentDestination?.hasRoute(DnsShieldRoute::class) == true ||
                    currentDestination?.hasRoute(InspectorRoute::class) == true ||
                    currentDestination?.hasRoute(DeviceGuardRoute::class) == true ||
                    currentDestination?.hasRoute(NetworkToolsRoute::class) == true ||
                    currentDestination?.hasRoute(ReportsArchiveRoute::class) == true ||
                    currentDestination?.hasRoute(AcademyRoute::class) == true)) ||
                (tab.route == LearningLabRoute &&
                  (currentDestination?.hasRoute(SecurityLabHubRoute::class) == true ||
                    currentDestination?.hasRoute(ExtraToolsRoute::class) == true ||
                    currentDestination?.hasRoute(OffenseLabRoute::class) == true ||
                    currentDestination?.hasRoute(IrForgeRoute::class) == true ||
                    currentDestination?.hasRoute(NfcLabRoute::class) == true ||
                    currentDestination?.hasRoute(OffenseLabRoute::class) == true ||
                    currentDestination?.hasRoute(IrForgeRoute::class) == true ||
                    currentDestination?.hasRoute(NfcLabRoute::class) == true ||
                    currentDestination?.hasRoute(LabToolRoute::class) == true))
            NavigationBarItem(
              selected = selected,
              alwaysShowLabel = false,
              onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                navController.navigate(tab.route) {
                  popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                  launchSingleTop = true
                  restoreState = true
                }
              },
              icon = {
                Icon(
                  imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                  contentDescription = stringResource(tab.labelRes),
                )
              },
              label = {
                Text(
                  text = stringResource(tab.labelRes),
                  maxLines = 1,
                  softWrap = false,
                  overflow = TextOverflow.Ellipsis,
                )
              },
              modifier = Modifier.testTag(tab.testTag),
            )
          }
        }
      }
    },
  ) { innerPadding ->
    Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
      if (useNavigationRail) {
        NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
          GunzNavTabs.forEach { tab ->
            val selected = currentDestination?.hasRoute(tab.route::class) == true
            NavigationRailItem(
              selected = selected,
              onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                navController.navigate(tab.route) {
                  popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                  launchSingleTop = true
                  restoreState = true
                }
              },
              icon = {
                Icon(
                  imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                  contentDescription = stringResource(tab.labelRes),
                )
              },
              label = {
                Text(
                  text = stringResource(tab.labelRes),
                  maxLines = 1,
                  softWrap = false,
                  overflow = TextOverflow.Ellipsis,
                )
              },
              modifier = Modifier.testTag(tab.testTag),
            )
          }
        }
      }

      NavHost(
        navController = navController,
        startDestination = WifiRadarRoute,
        enterTransition = {
          fadeIn(tween(240)) + slideInHorizontally(tween(260)) { fullWidth -> fullWidth / 10 }
        },
        exitTransition = {
          fadeOut(tween(180)) + slideOutHorizontally(tween(220)) { fullWidth -> -fullWidth / 12 }
        },
        popEnterTransition = {
          fadeIn(tween(240)) + slideInHorizontally(tween(260)) { fullWidth -> -fullWidth / 10 }
        },
        popExitTransition = {
          fadeOut(tween(180)) + slideOutHorizontally(tween(220)) { fullWidth -> fullWidth / 10 }
        },
        modifier = Modifier.weight(1f).fillMaxSize(),
      ) {
        composable<WifiRadarRoute> {
          WifiRadarScreen(userId = userId, onShowSnackbar = showSnackbar)
        }
        composable<BluetoothRadarRoute> {
          BluetoothRadarScreen(onShowSnackbar = showSnackbar)
        }
        composable<WifiShieldRoute> {
          WifiShieldScreen(
            userId = userId,
            onShowSnackbar = showSnackbar,
            onOpenReportsArchive = { navController.navigate(ReportsArchiveRoute) },
            onOpenNetworkTools = { navController.navigate(NetworkToolsRoute) },
            autoPromptLockdown = pendingAutoLockdownPrompt,
            onConsumedAutoPromptLockdown = onConsumedAutoLockdownPrompt,
          )
        }
        composable<MyNetworkRoute> {
          MyNetworkScreen(
            userId = userId,
            onOpenIotGuide = { navController.navigate(AcademyRoute) },
            onShowSnackbar = showSnackbar,
          )
        }
        composable<DefenseHubRoute> {
          DefenseHubScreen(
            isGuest = isGuest,
            onOpenDnsShield = { navController.navigate(DnsShieldRoute) },
            onOpenInspector = { navController.navigate(InspectorRoute) },
            onOpenDeviceGuard = { navController.navigate(DeviceGuardRoute) },
            onOpenNetworkTools = { navController.navigate(NetworkToolsRoute) },
            onOpenReportsArchive = { navController.navigate(ReportsArchiveRoute) },
            onOpenAcademy = { navController.navigate(AcademyRoute) },
            onOpenSecurityLab = { navController.navigate(SecurityLabHubRoute) },
          )
        }
        composable<DnsShieldRoute> {
          DnsShieldScreen(
            onBack = { navController.popBackStack() },
            onShowSnackbar = showSnackbar,
          )
        }
        composable<InspectorRoute> {
          LinkAndFileInspectorScreen(onBack = { navController.popBackStack() })
        }
        composable<DeviceGuardRoute> {
          DeviceGuardScreen(
            onBack = { navController.popBackStack() },
            onShowSnackbar = showSnackbar,
          )
        }
        composable<NetworkToolsRoute> {
          NetworkToolsScreen(
            onBack = { navController.popBackStack() },
            onShowSnackbar = showSnackbar,
          )
        }
        composable<ReportsArchiveRoute> {
          ReportsArchiveScreen(
            onBack = { navController.popBackStack() },
            onShowSnackbar = showSnackbar,
          )
        }
        composable<AcademyRoute> {
          AcademyScreen(onBack = { navController.popBackStack() })
        }
        composable<LearningLabRoute> {
          LearningLabScreen(
            onOpenSecurityLabHub = { navController.navigate(SecurityLabHubRoute) },
            onLaunchExerciseTool = { toolId, prefill ->
              navController.navigate(LabToolRoute(toolId = toolId.name, prefillTarget = prefill))
            },
            onShowSnackbar = showSnackbar,
          )
        }
        composable<SecurityLabHubRoute> {
          SecurityLabHubScreen(
            onBack = { navController.popBackStack() },
            onOpenTool = { toolId ->
              navController.navigate(LabToolRoute(toolId = toolId.name, prefillTarget = ""))
            },
            onOpenExtraTools = { navController.navigate(ExtraToolsRoute) },
            onOpenOffenseLab = { navController.navigate(OffenseLabRoute) },
            onOpenIrForge = { navController.navigate(IrForgeRoute) },
            onOpenNfcLab = { navController.navigate(NfcLabRoute) },
            onOpenOffenseLab = { navController.navigate(OffenseLabRoute) },
            onOpenIrForge = { navController.navigate(IrForgeRoute) },
            onOpenNfcLab = { navController.navigate(NfcLabRoute) },
            onOpenLearningLab = {
              navController.navigate(LearningLabRoute) {
                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                launchSingleTop = true
                restoreState = true
              }
            },
          )
        }
        composable<OffenseLabRoute> {
          OffenseLabScreen(onBack = { navController.popBackStack() }, onShowSnackbar = showSnackbar)
        }
        composable<IrForgeRoute> {
          IrForgeScreen(onBack = { navController.popBackStack() }, onShowSnackbar = showSnackbar)
        }
        composable<NfcLabRoute> {
          NfcLabScreen(onBack = { navController.popBackStack() }, onShowSnackbar = showSnackbar)
        }
        composable<OffenseLabRoute> {
          OffenseLabScreen(onBack = { navController.popBackStack() }, onShowSnackbar = showSnackbar)
        }
        composable<IrForgeRoute> {
          IrForgeScreen(onBack = { navController.popBackStack() }, onShowSnackbar = showSnackbar)
        }
        composable<NfcLabRoute> {
          NfcLabScreen(onBack = { navController.popBackStack() }, onShowSnackbar = showSnackbar)
        }
        composable<ExtraToolsRoute> {
          ExtraToolsLabScreen(onBack = { navController.popBackStack() }, onShowSnackbar = showSnackbar)
        }
        composable<LabToolRoute> { entry ->
          val args = entry.toRoute<LabToolRoute>()
          val tool = runCatching { LabToolId.valueOf(args.toolId) }.getOrNull() ?: LabToolId.PORT_SCANNER
          val prefill = args.prefillTarget.takeIf { it.isNotBlank() }
          val onBackClick = { navController.popBackStack(); Unit }
          when (tool) {
            LabToolId.PORT_SCANNER ->
              PortScannerLabScreen(prefillTarget = prefill, onBack = onBackClick, onShowSnackbar = showSnackbar)
            LabToolId.DEFAULT_CRED_CHECKER ->
              DefaultCredLabScreen(prefillTarget = prefill, onBack = onBackClick, onShowSnackbar = showSnackbar)
            LabToolId.TLS_CHECKER ->
              TlsCheckerLabScreen(prefillTarget = prefill, onBack = onBackClick, onShowSnackbar = showSnackbar)
            LabToolId.HTTP_HEADERS ->
              HttpHeadersLabScreen(prefillTarget = prefill, onBack = onBackClick, onShowSnackbar = showSnackbar)
            LabToolId.PASSIVE_RECON ->
              PassiveReconLabScreen(prefillTarget = prefill, onBack = onBackClick, onShowSnackbar = showSnackbar)
            LabToolId.CRYPTO_UTILS ->
              CryptoUtilsLabScreen(prefillTarget = prefill, onBack = onBackClick, onShowSnackbar = showSnackbar)
            LabToolId.APK_ANALYZER ->
              DeepApkAnalyzerLabScreen(prefillTarget = prefill, onBack = onBackClick, onShowSnackbar = showSnackbar)
            LabToolId.WIFI_ANALYZER ->
              WifiAnalyzerLabScreen(onBack = onBackClick, onShowSnackbar = showSnackbar)
            LabToolId.PING_TRACE_CONNS ->
              PingTraceConnsLabScreen(prefillTarget = prefill, onBack = onBackClick, onShowSnackbar = showSnackbar)
            LabToolId.ROGUE_DHCP_ARP ->
              RogueDhcpArpLabScreen(onBack = onBackClick, onShowSnackbar = showSnackbar)
          }
        }
      }
    }
  }

  if (showSettings) {
    SettingsBottomSheet(
      userDisplayName = userDisplayName,
      isGuest = isGuest,
      preferences = preferences,
      onSelectLanguage = { lang ->
        settingsViewModel.setLanguage(lang, if (isGuest) null else userId)
        showSnackbar(context.getString(R.string.snack_language_changed))
      },
      onSelectTheme = { mode ->
        settingsViewModel.setThemeMode(mode)
        showSnackbar(context.getString(R.string.snack_theme_changed))
      },
      onToggleDailyReminder = { enabled, hour ->
        settingsViewModel.setDailyReminder(context, enabled, hour, if (isGuest) null else userId)
      },
      onToggleGuardService = { enabled ->
        settingsViewModel.setAutoPromptPublicWifi(context, enabled)
        showSnackbar(context.getString(R.string.snack_guard_updated))
      },
      onSaveApiKeys = { sbKey, vtKey ->
        settingsViewModel.saveApiKeys(sbKey, vtKey)
        showSnackbar(context.getString(R.string.snack_keys_saved))
      },
      onSwitchToGoogleSignIn = {
        showSettings = false
        settingsViewModel.setGuestMode(false)
      },
      onSignOut = {
        showSettings = false
        if (isGuest) {
          settingsViewModel.setGuestMode(false)
        } else {
          signOutUser(credentialManager, scope)
        }
      },
      onDismiss = { showSettings = false },
    )
  }

  if (sirenStatus == TheftSirenStatus.ALARMING) {
    PinInputDialog(
      title = stringResource(R.string.siren_pin_enter_title),
      errorText = alarmPinError,
      dismissible = false,
      onSubmitPin = { entered ->
        if (deviceGuardViewModel.tryDisarmWithPin(context, entered)) {
          alarmPinError = null
          showSnackbar(context.getString(R.string.snack_siren_disarmed))
        } else {
          alarmPinError = context.getString(R.string.siren_pin_wrong)
        }
      },
      onDismiss = {},
    )
  }
}
