package com.papyrus.app.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.papyrus.app.AppContainer
import com.papyrus.app.data.prefs.AuthSession
import com.papyrus.app.ui.screens.AccountScreen
import com.papyrus.app.ui.screens.FriendsScreen
import com.papyrus.app.ui.screens.LibraryScreen
import com.papyrus.app.ui.screens.PrototypeLabScreen
import com.papyrus.app.ui.screens.QuoteVaultScreen
import com.papyrus.app.ui.screens.ReaderScreen
import com.papyrus.app.ui.screens.RootPanelScreen
import com.papyrus.app.ui.screens.SearchScreen
import com.papyrus.app.ui.screens.SettingsScreen
import com.papyrus.app.ui.screens.StatisticsScreen
import kotlinx.coroutines.launch

sealed class PapyrusDestination(val label: String, val icon: ImageVector) {
    data object Library : PapyrusDestination("Library", Icons.Default.Book)
    data object QuoteVault : PapyrusDestination("Quote Vault", Icons.Default.FormatQuote)
    data object Search : PapyrusDestination("Search", Icons.Default.Search)
    data object Friends : PapyrusDestination("Friends & Groups", Icons.Default.Group)
    data object Account : PapyrusDestination("Account", Icons.Default.AccountCircle)
    data object Statistics : PapyrusDestination("Statistics", Icons.Default.BarChart)
    data object Settings : PapyrusDestination("Settings", Icons.Default.Settings)
    data object RootPanel : PapyrusDestination("Root Panel", Icons.Default.AdminPanelSettings)
    data object PrototypeLab : PapyrusDestination("Prototype Lab", Icons.Default.Science)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PapyrusApp(container: AppContainer) {
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val auth by container.settings.authSessionFlow.collectAsState(initial = AuthSession())
    val lastDocId by container.settings.lastOpenedDocIdFlow.collectAsState(initial = null)

    var currentDest by remember { mutableStateOf<PapyrusDestination>(PapyrusDestination.Library) }
    var activeReaderDocId by remember { mutableStateOf<String?>(null) }
    var readerSearchQuery by remember { mutableStateOf<String?>(null) }
    var searchInitialDocId by remember { mutableStateOf<String?>(null) }

    val openDocId = activeReaderDocId
    if (openDocId != null) {
        BackHandler(enabled = true) {
            activeReaderDocId = null
            readerSearchQuery = null
        }
        ReaderScreen(
            container = container,
            docId = openDocId,
            initialSearchQuery = readerSearchQuery,
            onBack = {
                activeReaderDocId = null
                readerSearchQuery = null
            },
            onOpenSearchForDoc = { dId ->
                activeReaderDocId = null
                searchInitialDocId = dId
                currentDest = PapyrusDestination.Search
            }
        )
        return
    }

    val drawerItems = buildList {
        add(PapyrusDestination.Library)
        add(PapyrusDestination.QuoteVault)
        add(PapyrusDestination.Search)
        add(PapyrusDestination.Friends)
        add(PapyrusDestination.Account)
        add(PapyrusDestination.Statistics)
        add(PapyrusDestination.Settings)
        if (auth.isRoot) add(PapyrusDestination.RootPanel)
    }

    BackHandler(enabled = currentDest != PapyrusDestination.Library || drawerState.isOpen) {
        if (drawerState.isOpen) {
            scope.launch { drawerState.close() }
        } else {
            currentDest = PapyrusDestination.Library
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet {
                Spacer(Modifier.height(16.dp))
                Text(
                    "Papyrus",
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                )
                if (auth.isSignedIn) {
                    Text(
                        "Signed in as ${auth.username}",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp)
                    )
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                drawerItems.forEach { dest ->
                    NavigationDrawerItem(
                        label = { Text(dest.label) },
                        icon = { Icon(dest.icon, contentDescription = null) },
                        selected = currentDest == dest,
                        onClick = {
                            currentDest = dest
                            scope.launch { drawerState.close() }
                        },
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                }
            }
        }
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(currentDest.label) },
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(Icons.Default.Menu, contentDescription = "Open navigation drawer")
                        }
                    }
                )
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                when (currentDest) {
                    PapyrusDestination.Library -> LibraryScreen(
                        container = container,
                        onOpenDocument = { docId ->
                            readerSearchQuery = null
                            activeReaderDocId = docId
                        }
                    )
                    PapyrusDestination.QuoteVault -> QuoteVaultScreen(
                        container = container,
                        onJumpToDocument = { docId, q ->
                            readerSearchQuery = q
                            activeReaderDocId = docId
                        }
                    )
                    PapyrusDestination.Search -> SearchScreen(
                        container = container,
                        initialDocId = searchInitialDocId,
                        onJumpToDocument = { docId, q ->
                            readerSearchQuery = q
                            activeReaderDocId = docId
                        }
                    )
                    PapyrusDestination.Friends -> FriendsScreen(
                        container = container,
                        onGoToAccount = { currentDest = PapyrusDestination.Account }
                    )
                    PapyrusDestination.Account -> AccountScreen(container = container)
                    PapyrusDestination.Statistics -> StatisticsScreen(container = container)
                    PapyrusDestination.Settings -> SettingsScreen(
                        container = container,
                        onOpenPrototypeLab = { currentDest = PapyrusDestination.PrototypeLab }
                    )
                    PapyrusDestination.RootPanel -> RootPanelScreen(container = container)
                    PapyrusDestination.PrototypeLab -> PrototypeLabScreen(
                        appsScriptClient = container.appsScriptClient,
                        initialServerUrl = auth.serverUrl,
                        authToken = auth.token.takeIf { it.isNotBlank() },
                        onSaveServerUrl = { url -> scope.launch { container.settings.setServerUrl(url) } }
                    )
                }
            }
        }
    }
}
