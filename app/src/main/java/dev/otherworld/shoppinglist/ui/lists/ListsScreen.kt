package dev.otherworld.shoppinglist.ui.lists

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.otherworld.shoppinglist.R
import dev.otherworld.shoppinglist.data.local.GuestShareState
import dev.otherworld.shoppinglist.domain.model.ShoppingListModel
import dev.otherworld.shoppinglist.ui.common.ConfirmDialog
import dev.otherworld.shoppinglist.ui.common.TextEntryDialog
import dev.otherworld.shoppinglist.ui.common.asString
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import java.time.LocalDate
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListsScreen(
    onOpenList: (ShoppingListModel) -> Unit,
    onShareList: (ShoppingListModel) -> Unit,
    onManageTags: () -> Unit,
    onOpenSettings: () -> Unit,
    onLogIn: () -> Unit,
    onJoinList: () -> Unit,
    onScan: () -> Unit,
    viewModel: ListsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val scanSupported by viewModel.scanSupported.collectAsStateWithLifecycle()
    val accountLabel by viewModel.accountLabel.collectAsStateWithLifecycle()
    val serverAppMissing by viewModel.serverAppMissing.collectAsStateWithLifecycle()
    dev.otherworld.shoppinglist.ui.common.PollEffect { viewModel.poll() }
    var menuOpen by remember { mutableStateOf(false) }
    var showCreate by rememberSaveable { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<ShoppingListModel?>(null) }
    var deleteTarget by remember { mutableStateOf<ShoppingListModel?>(null) }
    var leaveTarget by remember { mutableStateOf<GuestListEntry?>(null) }
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    val snackbarHostState = remember { androidx.compose.material3.SnackbarHostState() }
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(notice) {
        notice?.let {
            snackbarHostState.showSnackbar(it.asString(context))
            viewModel.consumeNotice()
        }
    }

    Scaffold(
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        snackbarHost = { androidx.compose.material3.SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = androidx.compose.material3.TopAppBarDefaults.topAppBarColors(
                    containerColor = androidx.compose.ui.graphics.Color.Transparent,
                ),
                title = {
                    Column {
                        Text(stringResource(R.string.header_shopping_list), fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                        if (accountLabel.isNotEmpty()) {
                            Text(
                                accountLabel,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = viewModel::refreshNow) {
                        Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.cd_refresh))
                    }
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.cd_more))
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        if (state.loggedIn) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_manage_tags)) },
                                onClick = { menuOpen = false; onManageTags() },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.join_entry_title)) },
                            onClick = { menuOpen = false; onJoinList() },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.menu_settings)) },
                            onClick = { menuOpen = false; onOpenSettings() },
                        )
                        if (state.loggedIn) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_log_out)) },
                                onClick = { menuOpen = false; viewModel.logout() },
                            )
                        } else {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_log_in)) },
                                onClick = { menuOpen = false; onLogIn() },
                            )
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (scanSupported && state.loggedIn) {
                    SmallFloatingActionButton(onClick = onScan) {
                        Icon(Icons.Outlined.PhotoCamera, contentDescription = stringResource(R.string.scan_title))
                    }
                }
                if (state.canCreate) {
                    ExtendedFloatingActionButton(
                        onClick = { showCreate = true },
                        icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                        text = { Text(stringResource(R.string.fab_new_list)) },
                    )
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (serverAppMissing) ServerAppMissingBanner()
            // A refresh with lists on screen shows here (#44); an empty screen has the spinner.
            if (state.loading && state.lists.isNotEmpty()) {
                androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            Box(Modifier.fillMaxWidth().weight(1f)) {
                when {
                    state.loading && state.lists.isEmpty() -> {
                        CircularProgressIndicator(Modifier.align(Alignment.Center))
                    }
                    state.error != null && state.lists.isEmpty() -> {
                        Column(
                            modifier = Modifier.align(Alignment.Center).padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(state.error!!.asString(), textAlign = TextAlign.Center)
                        }
                    }
                    state.lists.isEmpty() -> {
                        Text(
                            stringResource(R.string.lists_empty),
                            modifier = Modifier.align(Alignment.Center).padding(24.dp),
                            textAlign = TextAlign.Center,
                        )
                    }
                    else -> {
                        androidx.compose.material3.Surface(
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .widthIn(max = 680.dp)
                                .fillMaxHeight()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            var rows by remember { mutableStateOf(buildListRows(state.sections, state.guestLists)) }
                            var dragging by remember { mutableStateOf(false) }
                            LaunchedEffect(state.sections, state.guestLists, dragging) {
                                if (!dragging) rows = buildListRows(state.sections, state.guestLists)
                            }
                            val lazyListState = rememberLazyListState()
                            val reorderState = rememberReorderableLazyListState(lazyListState) { from, to ->
                                moveWithinSection(rows, from.index, to.index)?.let { rows = it }
                            }
                            val moveUpLabel = stringResource(R.string.a11y_move_up)
                            val moveDownLabel = stringResource(R.string.a11y_move_down)
                            LazyColumn(state = lazyListState, modifier = Modifier.fillMaxSize()) {
                                items(rows, key = { it.key }) { row ->
                                    ReorderableItem(reorderState, key = row.key, enabled = row is ListsRow.Entry && state.canReorder) { _ ->
                                        when (row) {
                                            is ListsRow.Caption -> ListsCaption(stringResource(row.textRes))
                                            is ListsRow.Entry -> {
                                                val order = sectionOrder(rows, row.section)
                                                val index = order.indexOf(row.list.id)
                                                fun move(delta: Int) {
                                                    val moved = order.toMutableList().apply { add(index + delta, removeAt(index)) }
                                                    viewModel.reorderSection(row.section, moved)
                                                }
                                                ListRow(
                                                    list = row.list,
                                                    count = state.uncheckedCounts[row.list.id] ?: 0,
                                                    alt = row.alt,
                                                    onClick = { onOpenList(row.list) },
                                                    onPin = { viewModel.setPinned(row.list, !row.list.isPinned) },
                                                    onRename = { renameTarget = row.list },
                                                    onDelete = { deleteTarget = row.list },
                                                    onShare = { onShareList(row.list) },
                                                    canShare = !serverAppMissing,
                                                    // A phone-only list can go to the account once there is one.
                                                    onUpload = if (state.loggedIn && row.list.isLocal) {
                                                        { viewModel.uploadList(row.list.id) }
                                                    } else null,
                                                    handleModifier = if (state.canReorder) {
                                                        Modifier.longPressDraggableHandle(
                                                            onDragStarted = { dragging = true },
                                                            onDragStopped = {
                                                                // Held until the save completes so the row can't flash
                                                                // back to the pre-drop order while a sort switch to
                                                                // Custom is still in flight.
                                                                viewModel.reorderSection(row.section, sectionOrder(rows, row.section)) {
                                                                    dragging = false
                                                                }
                                                            },
                                                        )
                                                    } else {
                                                        Modifier
                                                    },
                                                    // Screen readers can't drag, so moving is also offered as actions.
                                                    moveActions = if (state.canReorder) buildList {
                                                        if (index > 0) add(CustomAccessibilityAction(moveUpLabel) { move(-1); true })
                                                        if (index < order.size - 1) add(CustomAccessibilityAction(moveDownLabel) { move(1); true })
                                                    } else emptyList(),
                                                )
                                            }
                                            is ListsRow.Guest -> GuestListRow(
                                                entry = row.entry,
                                                count = state.uncheckedCounts[row.entry.list.id] ?: 0,
                                                alt = row.alt,
                                                onClick = { onOpenList(row.entry.list) },
                                                onLeave = { leaveTarget = row.entry },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        TextEntryDialog(
            title = stringResource(R.string.dialog_new_list_title),
            label = stringResource(R.string.dialog_list_name_label),
            confirmLabel = stringResource(R.string.action_create),
            // Left empty, a new list is named after today, like a dated paper list (#34).
            blankValue = remember { defaultListName(LocalDate.now(), Locale.getDefault()) },
            onConfirm = { showCreate = false; viewModel.createList(it) },
            onDismiss = { showCreate = false },
        )
    }
    renameTarget?.let { target ->
        TextEntryDialog(
            title = stringResource(R.string.dialog_rename_list_title),
            label = stringResource(R.string.dialog_list_name_label),
            initialValue = target.title,
            onConfirm = { renameTarget = null; viewModel.renameList(target.id, it) },
            onDismiss = { renameTarget = null },
        )
    }
    deleteTarget?.let { target ->
        ConfirmDialog(
            title = stringResource(R.string.dialog_delete_list_title),
            message = stringResource(R.string.dialog_delete_list_message, target.title),
            onConfirm = { deleteTarget = null; viewModel.deleteList(target.id) },
            onDismiss = { deleteTarget = null },
        )
    }
    leaveTarget?.let { target ->
        ConfirmDialog(
            title = stringResource(R.string.dialog_leave_list_title),
            message = stringResource(R.string.dialog_leave_list_message, target.list.title),
            confirmLabel = stringResource(R.string.action_leave),
            onConfirm = { leaveTarget = null; target.list.guestShareId?.let(viewModel::leave) },
            onDismiss = { leaveTarget = null },
        )
    }
}

@Composable
private fun ListsCaption(text: String) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp),
    )
}

/** Nothing syncs until the server has the Shopping List app (Shopping-List#60). */
@Composable
private fun ServerAppMissingBanner() {
    androidx.compose.material3.Surface(
        shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                stringResource(R.string.server_app_missing_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.error,
            )
            Text(
                stringResource(R.string.server_app_missing_message),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun ListRow(
    list: ShoppingListModel,
    count: Int,
    alt: Boolean,
    onClick: () -> Unit,
    onPin: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onShare: () -> Unit,
    canShare: Boolean = true,
    onUpload: (() -> Unit)? = null,
    handleModifier: Modifier = Modifier,
    moveActions: List<CustomAccessibilityAction> = emptyList(),
) {
    var menu by remember { mutableStateOf(false) }
    ListItem(
        modifier = Modifier
            .clickable(onClick = onClick)
            .semantics { if (moveActions.isNotEmpty()) customActions = moveActions },
        colors = androidx.compose.material3.ListItemDefaults.colors(
            containerColor = if (alt) {
                dev.otherworld.shoppinglist.ui.theme.LocalRowShade.current
            } else {
                androidx.compose.ui.graphics.Color.Transparent
            },
        ),
        leadingContent = {
            Icon(Icons.AutoMirrored.Filled.List, contentDescription = null)
        },
        headlineContent = { Text(list.title, modifier = Modifier.fillMaxWidth().then(handleModifier)) },
        supportingContent = when {
            list.isLocal -> { { Text(stringResource(R.string.list_on_this_phone)) } }
            !list.isOwner -> { { Text(if (list.canWrite) stringResource(R.string.list_shared_with_you) else stringResource(R.string.list_shared_readonly)) } }
            else -> null
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                UncheckedCount(count)
                Box {
                    IconButton(onClick = { menu = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.cd_list_options))
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        // Pinning works on shared lists too — the pin is this user's own.
                        DropdownMenuItem(
                            text = { Text(stringResource(if (list.isPinned) R.string.menu_unpin_list else R.string.menu_pin_list)) },
                            onClick = { menu = false; onPin() },
                        )
                        onUpload?.let { upload ->
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_upload_to_account)) },
                                onClick = { menu = false; upload() },
                            )
                        }
                        if (list.isOwner) {
                            // Sharing lives on the server, which a phone-only list isn't on, and nor is
                            // one still waiting to sync (a temporary id below zero).
                            if (canShare && !list.isLocal && list.id > 0) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.action_share)) },
                                    onClick = { menu = false; onShare() },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_rename)) },
                                onClick = { menu = false; onRename() },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_delete)) },
                                onClick = { menu = false; onDelete() },
                            )
                        }
                    }
                }
            }
        },
    )
}

/** The web app's sidebar bubble: how many items are still to get, hidden when there are none. */
@Composable
private fun UncheckedCount(count: Int) {
    if (count <= 0) return
    val description = pluralStringResource(R.plurals.list_unchecked_count, count, count)
    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 24.dp, minHeight = 24.dp)
            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp))
            .padding(horizontal = 7.dp)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            count.toString(),
            color = MaterialTheme.colorScheme.onPrimary,
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

@Composable
private fun GuestListRow(entry: GuestListEntry, count: Int, alt: Boolean, onClick: () -> Unit, onLeave: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val status = when (entry.state) {
        GuestShareState.DEAD -> stringResource(R.string.guest_link_dead_short)
        GuestShareState.PASSWORD_NEEDED -> stringResource(R.string.guest_password_needed_short)
        else -> null
    }
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        colors = androidx.compose.material3.ListItemDefaults.colors(
            containerColor = if (alt) dev.otherworld.shoppinglist.ui.theme.LocalRowShade.current else androidx.compose.ui.graphics.Color.Transparent,
        ),
        leadingContent = { Icon(Icons.Filled.Link, contentDescription = null) },
        headlineContent = { Text(entry.list.title) },
        supportingContent = { Text(listOfNotNull(entry.host, status).joinToString(" · ")) },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                UncheckedCount(count)
                Box {
                    IconButton(onClick = { menu = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.cd_list_options))
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.menu_leave_list)) },
                            onClick = { menu = false; onLeave() },
                        )
                    }
                }
            }
        },
    )
}
