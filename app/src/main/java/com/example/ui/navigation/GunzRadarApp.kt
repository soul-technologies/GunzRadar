package com.example.ui.navigation

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.Lan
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.credentials.CredentialManager
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.data.preferences.LocalPreferencesState
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.signOutUser
import com.example.ui.screens.BluetoothRadarScreen
import com.example.ui.screens.MyNetworkScreen
import com.example.ui.screens.SettingsBottomSheet
import com.example.ui.screens.WifiRadarScreen
import com.example.ui.screens.WifiShieldScreen
import com.example.ui.theme.GunzRadarTheme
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

private data class NavTab(
  val route: Any,
  val labelRes: Int,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
  val testTag: String,
)

private const val GUEST_USER_ID = "guest"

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
  )

@Composable
fun GunzRadarRoot(
  widthSizeClass: WindowWidthSizeClass,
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
      if (user == null && !isGuest) {
        AuthScreen(
          currentLanguage = prefs.language,
          onSelectLanguage = { lang -> settingsViewModel.setLanguage(lang, null) },
          onAuthSuccess = { currentUser = Firebase.auth.currentUser },
          activityContext = baseContext,
          onContinueAsGuest = { settingsViewModel.setGuestMode(true) },
        )
      } else {
        if (user != null) {
          LaunchedEffect(user.uid) {
            settingsViewModel.syncUserOnLogin(user.uid)
          }
        }
        key(user?.uid ?: "guest") {
          GunzRadarShell(
            userId = user?.uid ?: GUEST_USER_ID,
            userDisplayName =
              user?.displayName ?: user?.email ?: stringResource(R.string.auth_guest_user),
            isGuest = isGuest,
            onExitGuest = { settingsViewModel.setGuestMode(false) },
            widthSizeClass = widthSizeClass,
            preferences = prefs,
            settingsViewModel = settingsViewModel,
          )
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
  onExitGuest: () -> Unit,
  widthSizeClass: WindowWidthSizeClass,
  preferences: LocalPreferencesState,
  settingsViewModel: SettingsViewModel,
) {
  val navController = rememberNavController()
  val backStackEntry by navController.currentBackStackEntryAsState()
  val currentDestination = backStackEntry?.destination
  val snackbarHostState = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  val context = LocalContext.current
  val credentialManager = remember(context) { CredentialManager.create(context) }

  var showSettings by remember { mutableStateOf(false) }
  val useNavigationRail = widthSizeClass != WindowWidthSizeClass.Compact

  val showSnackbar: (String) -> Unit = { message ->
    scope.launch { snackbarHostState.showSnackbar(message) }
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
            val selected = currentDestination?.hasRoute(tab.route::class) == true
            NavigationBarItem(
              selected = selected,
              onClick = {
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
              label = { Text(text = stringResource(tab.labelRes)) },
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
              label = { Text(text = stringResource(tab.labelRes)) },
              modifier = Modifier.testTag(tab.testTag),
            )
          }
        }
      }

      NavHost(
        navController = navController,
        startDestination = WifiRadarRoute,
        modifier = Modifier.weight(1f).fillMaxSize(),
      ) {
        composable<WifiRadarRoute> {
          WifiRadarScreen(userId = userId, onShowSnackbar = showSnackbar)
        }
        composable<BluetoothRadarRoute> {
          BluetoothRadarScreen()
        }
        composable<WifiShieldRoute> {
          WifiShieldScreen(userId = userId, onShowSnackbar = showSnackbar)
        }
        composable<MyNetworkRoute> {
          MyNetworkScreen(userId = userId)
        }
      }
    }
  }

  if (showSettings) {
    SettingsBottomSheet(
      userDisplayName = userDisplayName,
      preferences = preferences,
      onSelectLanguage = { lang -> settingsViewModel.setLanguage(lang, if (isGuest) null else userId) },
      onSelectTheme = { mode -> settingsViewModel.setThemeMode(mode) },
      onToggleDailyReminder = { enabled, hour ->
        settingsViewModel.setDailyReminder(context, enabled, hour, if (isGuest) null else userId)
      },
      onSignOut = {
        showSettings = false
        if (isGuest) {
          onExitGuest()
        } else {
          signOutUser(credentialManager, scope)
        }
      },
      onDismiss = { showSettings = false },
    )
  }
}
