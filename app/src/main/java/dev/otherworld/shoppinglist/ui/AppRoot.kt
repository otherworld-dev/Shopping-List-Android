package dev.otherworld.shoppinglist.ui

import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.lifecycle.viewModelScope
import androidx.navigation.navArgument
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.otherworld.shoppinglist.data.auth.Account
import dev.otherworld.shoppinglist.data.auth.CredentialStore
import dev.otherworld.shoppinglist.data.auth.LocalMode
import dev.otherworld.shoppinglist.data.guest.GuestRepository
import dev.otherworld.shoppinglist.data.guest.PendingLinks
import dev.otherworld.shoppinglist.data.prefs.DisplayPrefs
import dev.otherworld.shoppinglist.data.prefs.StartList
import dev.otherworld.shoppinglist.domain.model.ShoppingListModel
import dev.otherworld.shoppinglist.data.repo.ListRepository
import dev.otherworld.shoppinglist.data.repo.ListSettingsRepository
import dev.otherworld.shoppinglist.data.repo.ScanCorrections
import dev.otherworld.shoppinglist.data.sync.RealtimeController
import dev.otherworld.shoppinglist.data.sync.SyncEngine
import dev.otherworld.shoppinglist.data.theme.ServerTheme
import dev.otherworld.shoppinglist.R
import dev.otherworld.shoppinglist.data.tls.CertAlertController
import dev.otherworld.shoppinglist.data.tls.CertInfo
import dev.otherworld.shoppinglist.ui.common.CertTrustDialog
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import dev.otherworld.shoppinglist.ui.areas.ManageAreasScreen
import dev.otherworld.shoppinglist.ui.items.ItemsScreen
import dev.otherworld.shoppinglist.ui.join.JoinEntryScreen
import dev.otherworld.shoppinglist.ui.join.JoinScreen
import dev.otherworld.shoppinglist.ui.lists.ListsScreen
import dev.otherworld.shoppinglist.ui.login.LoginScreen
import dev.otherworld.shoppinglist.ui.scan.ScanScreen
import dev.otherworld.shoppinglist.ui.settings.SettingsScreen
import dev.otherworld.shoppinglist.ui.share.SharingScreen
import dev.otherworld.shoppinglist.ui.tags.ManageTagsScreen
import coil.ImageLoader
import coil.annotation.ExperimentalCoilApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import androidx.compose.runtime.remember
import dev.otherworld.shoppinglist.data.sync.Destination
import dev.otherworld.shoppinglist.data.sync.SyncProblem
import dev.otherworld.shoppinglist.ui.sync.SyncDetailsDialog
import dev.otherworld.shoppinglist.ui.sync.SyncDroppedDialog
import dev.otherworld.shoppinglist.ui.sync.SyncProblemBanner
import dev.otherworld.shoppinglist.ui.sync.showsBanner
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow

object Routes {
    const val LOGIN = "login"
    const val HOME = "home"
    const val JOIN_NEW = "join-new"
}

@HiltViewModel
class AppViewModel @Inject constructor(
    credentialStore: CredentialStore,
    serverTheme: ServerTheme,
    private val realtime: RealtimeController,
    private val syncEngine: SyncEngine,
    private val certAlerts: CertAlertController,
    private val listSettings: ListSettingsRepository,
    private val scanCorrections: ScanCorrections,
    guests: GuestRepository,
    private val pendingLinks: PendingLinks,
    private val lists: ListRepository,
    localMode: LocalMode,
    private val displayPrefs: DisplayPrefs,
    private val imageLoader: ImageLoader,
) : ViewModel() {
    val account: StateFlow<Account?> = credentialStore.accountFlow
    val localMode: StateFlow<Boolean> = localMode.enabled
    val certAlert: StateFlow<CertInfo?> = certAlerts.alert
    val suppressedCert: StateFlow<CertInfo?> = certAlerts.suppressed

    /** Null until the guest lists have been read, so the first screen is never a guess. */
    val hasGuests: StateFlow<Boolean?> =
        guests.observeHasShares().stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val pendingLink: StateFlow<String?> = pendingLinks.link
    val startList: StateFlow<StartList> = displayPrefs.startList

    /** A clock for the banner's grace period, ticking only while the UI watches. */
    private val clock = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(15_000)
        }
    }

    /** The sync problem to show, your own server's first (#44); null when there's none worth showing. */
    val syncStatus: StateFlow<SyncStatus?> =
        combine(syncEngine.problems, syncEngine.forcedAt, syncEngine.pendingCount, clock) { problems, forced, waiting, now ->
            problems.entries
                .sortedBy { it.key != Destination.Own }
                .firstOrNull { showsBanner(it.value, now, forced) }
                ?.let { SyncStatus(it.key, it.value, waiting) }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val lastSynced: StateFlow<Long?> = syncEngine.lastSynced
    val droppedChange: StateFlow<SyncProblem?> = syncEngine.dropped

    fun acknowledgeDropped() = syncEngine.acknowledgeDropped()

    /** Sends what's waiting, then has the open screen pull. */
    fun syncNow() {
        viewModelScope.launch {
            syncEngine.syncNow()
            realtime.signalRefresh()
        }
    }

    fun skipStuck(destination: Destination, seq: Long) {
        viewModelScope.launch {
            syncEngine.skipStuck(destination, seq)
            realtime.signalRefresh()
        }
    }
    private val transitions = SignInTransitions()

    fun lastListId(): Long? = displayPrefs.lastListId

    /** The list to open at start-up if it's still on the phone; one that's gone is forgotten. */
    suspend fun startListModel(id: Long): ShoppingListModel? =
        lists.getList(id) ?: null.also { displayPrefs.forgetList(id) }

    private val _uploadOffer = MutableStateFlow<UploadOffer?>(null)
    val uploadOffer: StateFlow<UploadOffer?> = _uploadOffer.asStateFlow()

    /** Null before the first account value, so the one there at start-up isn't taken for a login. */
    private var wasLoggedIn: Boolean? = null

    fun navigationFor(account: Account?, hasGuests: Boolean, localMode: Boolean): NavigationAction? =
        transitions.next(loggedIn = account != null, hasGuests = hasGuests, localMode = localMode)

    fun uploadLocalLists() {
        _uploadOffer.value = null
        viewModelScope.launch { lists.uploadAllLocal() }
    }

    fun keepLocalLists() {
        _uploadOffer.value = null
    }

    fun consumeLink() = pendingLinks.consume()

    init {
        // On login: adopt the server's brand colour and open the real-time push connection.
        account
            .onEach {
                val previous = wasLoggedIn
                wasLoggedIn = it != null
                if (it != null) {
                    serverTheme.refresh()
                    realtime.ensureConnected()
                    val local = lists.localListCount()
                    if (offersUpload(previous, loggedIn = true, localLists = local)) {
                        _uploadOffer.value = UploadOffer(local, it.server.removePrefix("https://").removePrefix("http://").trimEnd('/'))
                    }
                } else {
                    serverTheme.clear()
                    // Only on a real logout: at start-up with no account the sort is local mode's own.
                    if (previous == true) {
                        listSettings.clear()
                        scanCorrections.clear()
                        displayPrefs.forgetAccountLists()
                        forgetPhotos()
                    }
                    certAlerts.onLoggedOut()
                }
                if (it == null) _uploadOffer.value = null
            }
            .launchIn(viewModelScope)

        // After the user approves a changed certificate, drain queued edits, reopen push, and
        // pull fresh data so the visible screen isn't stale.
        certAlerts.retry
            .onEach {
                syncEngine.requestSync()
                realtime.ensureConnected()
                realtime.signalRefresh()
            }
            .launchIn(viewModelScope)
    }

    fun onTrustCert() = certAlerts.trust()
    fun onDismissCert() = certAlerts.dismiss()
    fun reviewCert() = certAlerts.review()

    /** The last account's photos stay out of the next one's sight (and storage). */
    @OptIn(ExperimentalCoilApi::class)
    private fun forgetPhotos() {
        imageLoader.memoryCache?.clear()
        viewModelScope.launch(Dispatchers.IO) { imageLoader.diskCache?.clear() }
    }
}

@Composable
fun AppRoot(
    modifier: Modifier = Modifier,
    viewModel: AppViewModel = hiltViewModel(),
) {
    val account by viewModel.account.collectAsStateWithLifecycle()
    val certAlert by viewModel.certAlert.collectAsStateWithLifecycle()
    val suppressedCert by viewModel.suppressedCert.collectAsStateWithLifecycle()
    val hasGuests by viewModel.hasGuests.collectAsStateWithLifecycle()
    val pendingLink by viewModel.pendingLink.collectAsStateWithLifecycle()
    val localMode by viewModel.localMode.collectAsStateWithLifecycle()
    val uploadOffer by viewModel.uploadOffer.collectAsStateWithLifecycle()
    val syncStatus by viewModel.syncStatus.collectAsStateWithLifecycle()
    val lastSynced by viewModel.lastSynced.collectAsStateWithLifecycle()
    val droppedChange by viewModel.droppedChange.collectAsStateWithLifecycle()
    var showSyncDetails by remember { mutableStateOf(false) }
    LaunchedEffect(syncStatus == null) { if (syncStatus == null) showSyncDetails = false }
    val guestsKnown = hasGuests ?: return
    val signedIn = account != null || guestsKnown || localMode
    // Computed once and kept across rotation: NavHost resets its whole back stack whenever
    // startDestination changes, which would blow away an in-flight join (or any other screen)
    // the moment signedIn flips. SignInTransitions' LaunchedEffect below already handles every
    // later login/logout/guest-list transition, so the start destination only has to be right
    // for the very first composition.
    val start = rememberSaveable { if (signedIn) Routes.HOME else Routes.LOGIN }
    val navController = rememberNavController()
    // Saved, so a rotation or restored process (whose back stack comes back by itself) skips it.
    var startListChecked by rememberSaveable { mutableStateOf(false) }

    Column(modifier.fillMaxSize()) {
        // Persistent banner when the user dismissed a changed-certificate prompt but sync is
        // still failing — so the app never silently stops syncing without any indication.
        val certBanner = account != null && suppressedCert != null
        if (certBanner) {
            CertPausedBanner(onClick = viewModel::reviewCert)
        } else if (syncStatus != null) {
            // The certificate banner already says why nothing syncs, so this one waits behind it.
            SyncProblemBanner(onClick = { showSyncDetails = true })
        }
        val status = syncStatus
        if (showSyncDetails && status != null) {
            SyncDetailsDialog(
                problem = status.problem,
                waiting = status.waiting,
                lastSynced = lastSynced,
                onTryAgain = { showSyncDetails = false; viewModel.syncNow() },
                onSkip = { seq -> showSyncDetails = false; viewModel.skipStuck(status.destination, seq) },
                onDismiss = { showSyncDetails = false },
            )
        }
        droppedChange?.let { SyncDroppedDialog(it, onDismiss = viewModel::acknowledgeDropped) }

    NavHost(
        navController = navController,
        startDestination = start,
        // A banner above has taken the status bar's space, so the screens mustn't add it again.
        modifier = Modifier.weight(1f).then(
            if (certBanner || syncStatus != null) Modifier.consumeWindowInsets(WindowInsets.statusBars) else Modifier,
        ),
    ) {
        composable(Routes.LOGIN) { LoginScreen(onJoin = { navController.navigate(Routes.JOIN_NEW) }) }

        composable(Routes.HOME) {
            ListsScreen(
                onOpenList = { list ->
                    val title = Uri.encode(list.title)
                    navController.navigate(
                        "items/${list.id}?title=$title&canWrite=${list.canWrite}",
                    )
                },
                onShareList = { list ->
                    navController.navigate("share/${list.id}?title=${Uri.encode(list.title)}")
                },
                onManageTags = { navController.navigate("tags") },
                onOpenSettings = { navController.navigate("settings") },
                onLogIn = { navController.navigate(Routes.LOGIN) },
                onJoinList = { navController.navigate(Routes.JOIN_NEW) },
                onScan = { navController.navigate("scan") },
            )
        }

        composable(
            route = "scan?listId={listId}",
            arguments = listOf(navArgument("listId") { type = NavType.LongType; defaultValue = 0L }),
        ) {
            ScanScreen(onClose = { navController.popBackStack() })
        }

        composable(
            route = "items/{listId}?title={title}&canWrite={canWrite}",
            arguments = listOf(
                navArgument("listId") { type = NavType.LongType },
                navArgument("title") { type = NavType.StringType; defaultValue = "" },
                navArgument("canWrite") { type = NavType.BoolType; defaultValue = true },
            ),
        ) { backStackEntry ->
            val listId = backStackEntry.arguments?.getLong("listId") ?: 0L
            val title = backStackEntry.arguments?.getString("title").orEmpty()
            ItemsScreen(
                onBack = { navController.popBackStack() },
                onManageAreas = { navController.navigate("areas/$listId?title=$title") },
                onScan = { navController.navigate("scan?listId=$listId") },
                onEnterPassword = { link -> navController.navigate("join?url=${Uri.encode(link)}") },
                onLeft = { navController.popBackStack() },
            )
        }

        composable(
            route = "join?url={url}",
            arguments = listOf(navArgument("url") { type = NavType.StringType; defaultValue = "" }),
        ) {
            JoinScreen(
                onOpened = { opened ->
                    navController.navigate(Routes.HOME) { popUpTo(0) { inclusive = true } }
                    navController.navigate(
                        "items/${opened.listId}?title=${Uri.encode(opened.title)}&canWrite=${opened.canWrite}",
                    )
                },
                onClose = { navController.popBackStack() },
            )
        }

        // Stays under Join, so Cancel there comes back with what was typed; opening a list
        // resets the stack to Home anyway.
        composable(Routes.JOIN_NEW) {
            JoinEntryScreen(
                onLink = { link -> navController.navigate("join?url=${Uri.encode(link.url)}") },
                onClose = { navController.popBackStack() },
            )
        }

        composable(
            route = "areas/{listId}?title={title}",
            arguments = listOf(
                navArgument("listId") { type = NavType.LongType },
                navArgument("title") { type = NavType.StringType; defaultValue = "" },
            ),
        ) {
            ManageAreasScreen(onBack = { navController.popBackStack() })
        }

        composable(
            route = "share/{listId}?title={title}",
            arguments = listOf(
                navArgument("listId") { type = NavType.LongType },
                navArgument("title") { type = NavType.StringType; defaultValue = "" },
            ),
        ) {
            SharingScreen(onBack = { navController.popBackStack() })
        }

        composable("tags") {
            ManageTagsScreen(onBack = { navController.popBackStack() })
        }

        composable("settings") {
            SettingsScreen(onBack = { navController.popBackStack() })
        }
    }
    } // Column

    // A server certificate that changed after login: prompt to re-approve, app-wide. Gated on
    // an active account so a stale alert can't outlive logout.
    if (account != null) {
        certAlert?.let { info ->
            CertTrustDialog(
                info = info,
                showBrowserNote = false,
                onTrust = viewModel::onTrustCert,
                onDismiss = viewModel::onDismissCert,
            )
        }
    }

    // Offer to send the phone's lists to an account just logged in to.
    uploadOffer?.let { offer ->
        UploadOfferDialog(
            offer = offer,
            onUpload = viewModel::uploadLocalLists,
            onKeep = viewModel::keepLocalLists,
        )
    }

    // React to login/logout/guest-list/local-mode changes from anywhere by switching the active
    // destination. ViewModel tracks previous state and survives rotation.
    LaunchedEffect(account, guestsKnown, localMode) {
        when (viewModel.navigationFor(account, guestsKnown, localMode)) {
            // Only from the login screen: joining a list navigates on its own, and a login from
            // guest mode returns to the lists already underneath.
            NavigationAction.TO_HOME -> if (navController.currentDestination?.route == Routes.LOGIN) {
                navController.navigate(Routes.HOME) {
                    popUpTo(Routes.LOGIN) { inclusive = true }
                    launchSingleTop = true
                }
            }
            NavigationAction.TO_LOGIN -> navController.navigate(Routes.LOGIN) {
                popUpTo(0) { inclusive = true }
                launchSingleTop = true
            }
            null -> Unit
        }
    }

    LaunchedEffect(pendingLink) {
        val link = pendingLink ?: return@LaunchedEffect
        viewModel.consumeLink()
        navController.navigate("join?url=${Uri.encode(link)}")
    }

    // Open the chosen list or the one used last, on top of the lists screen so Back goes there.
    LaunchedEffect(Unit) {
        val id = listToOpenAtStart(
            alreadyChecked = startListChecked,
            startRoute = start,
            hasPendingLink = pendingLink != null,
            startList = viewModel.startList.value,
            lastListId = viewModel.lastListId(),
        )
        startListChecked = true
        if (id == null) return@LaunchedEffect
        val list = viewModel.startListModel(id) ?: return@LaunchedEffect
        navController.navigate("items/${list.id}?title=${Uri.encode(list.title)}&canWrite=${list.canWrite}")
    }
}

@Composable
private fun CertPausedBanner(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            // Edge to edge, the banner is the top of the window: its colour runs up behind the
            // status bar and its text starts below it.
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Warning, contentDescription = null)
            Spacer(Modifier.width(12.dp))
            Text(
                stringResource(R.string.cert_paused_banner),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

/** Dismissing it keeps the lists on the phone; each can still be uploaded from its menu. */
@Composable
private fun UploadOfferDialog(offer: UploadOffer, onUpload: () -> Unit, onKeep: () -> Unit) {
    AlertDialog(
        onDismissRequest = onKeep,
        title = { Text(stringResource(R.string.upload_dialog_title)) },
        text = { Text(pluralStringResource(R.plurals.upload_dialog_body, offer.count, offer.count, offer.server)) },
        confirmButton = { TextButton(onClick = onUpload) { Text(stringResource(R.string.action_upload)) } },
        dismissButton = { TextButton(onClick = onKeep) { Text(stringResource(R.string.action_keep_on_phone)) } },
    )
}

/** A sync problem as the banner shows it: where it is, what, and how much is waiting. */
data class SyncStatus(val destination: Destination, val problem: SyncProblem, val waiting: Int)
