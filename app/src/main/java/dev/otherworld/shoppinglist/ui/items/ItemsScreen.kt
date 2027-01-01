package dev.otherworld.shoppinglist.ui.items

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentEnforcement
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.otherworld.shoppinglist.R
import dev.otherworld.shoppinglist.data.local.GuestShareState
import dev.otherworld.shoppinglist.data.prefs.Density
import dev.otherworld.shoppinglist.domain.guest.Byline
import dev.otherworld.shoppinglist.domain.guest.bylineFor
import dev.otherworld.shoppinglist.domain.model.ItemModel
import dev.otherworld.shoppinglist.domain.model.ShopAreaModel
import dev.otherworld.shoppinglist.domain.model.ShoppingListModel
import dev.otherworld.shoppinglist.domain.sort.CollapsedAreas
import dev.otherworld.shoppinglist.domain.sort.groupOpenItems
import dev.otherworld.shoppinglist.domain.sort.sortBought
import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import dev.otherworld.shoppinglist.data.photo.ItemPhotoUrls
import dev.otherworld.shoppinglist.domain.text.SmartInput
import dev.otherworld.shoppinglist.domain.text.formatListAsText
import dev.otherworld.shoppinglist.ui.common.PollEffect
import dev.otherworld.shoppinglist.ui.common.parseHexColor
import dev.otherworld.shoppinglist.ui.theme.LocalRowShade
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItemsScreen(
    onBack: () -> Unit,
    onManageAreas: () -> Unit,
    onScan: () -> Unit = {},
    onEnterPassword: (String) -> Unit = {},
    onLeft: () -> Unit = {},
    viewModel: ItemsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val photos by viewModel.photos.collectAsStateWithLifecycle()
    val copySupported by viewModel.copySupported.collectAsStateWithLifecycle()
    val scanSupported by viewModel.scanSupported.collectAsStateWithLifecycle()
    val undoOffer by viewModel.undoOffer.collectAsStateWithLifecycle()
    PollEffect { viewModel.poll() }
    var overflow by remember { mutableStateOf(false) }
    var editTarget by remember { mutableStateOf<ItemModel?>(null) }
    var showReorderAreas by rememberSaveable { mutableStateOf(false) }
    var showDisplay by rememberSaveable { mutableStateOf(false) }
    var confirmLeave by remember { mutableStateOf(false) }
    // Restore checked and Clear checked act on every ticked item at once, so they ask first (#62).
    var confirmUncheckAll by remember { mutableStateOf(false) }
    var confirmClearChecked by remember { mutableStateOf(false) }
    // The add box doubles as a search: what's typed narrows the list until it's added or cleared.
    var addText by rememberSaveable { mutableStateOf("") }
    val filter = remember(addText) { viewModel.searchKey(addText) }
    val snackbarHostState = remember { SnackbarHostState() }
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val copiedMessage = stringResource(R.string.list_copied)
    val context = LocalContext.current

    // The item a photo is being taken or picked for, and the camera's file; saved, since the
    // camera app can outlive this process.
    var photoItemId by rememberSaveable { mutableStateOf<Long?>(null) }
    var cameraTarget by rememberSaveable { mutableStateOf<Uri?>(null) }
    var viewing by remember { mutableStateOf<ItemPhotoUrls?>(null) }
    var confirmRemovePhoto by remember { mutableStateOf<ItemModel?>(null) }
    fun photoItem() = photoItemId?.let { id -> state.items.firstOrNull { it.id == id } }
    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val target = cameraTarget
        val item = photoItem()
        if (target != null) {
            if (taken && item != null) viewModel.attachPhoto(item, target) else viewModel.cameraCancelled(target)
        }
        cameraTarget = null
        photoItemId = null
    }
    val pickPicture = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { picked ->
        val item = photoItem()
        if (picked != null && item != null) viewModel.attachPhoto(item, picked)
        photoItemId = null
    }
    val noCamera = stringResource(R.string.error_no_camera)
    fun takePhotoFor(item: ItemModel) {
        val target = viewModel.newCameraTarget()
        photoItemId = item.id
        cameraTarget = target
        try {
            takePicture.launch(target)
        } catch (e: ActivityNotFoundException) {
            viewModel.cameraCancelled(target)
            cameraTarget = null
            photoItemId = null
            scope.launch { snackbarHostState.showSnackbar(noCamera) }
        }
    }
    fun choosePhotoFor(item: ItemModel) {
        photoItemId = item.id
        pickPicture.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    LaunchedEffect(state.error) {
        state.error?.let {
            snackbarHostState.showSnackbar(it.asString(context))
            viewModel.consumeError()
        }
    }
    LaunchedEffect(state.notice) {
        state.notice?.let {
            snackbarHostState.showSnackbar(it.asString(context))
            viewModel.consumeNotice()
        }
    }
    // A delete or Restore checked waits on this for about ten seconds (the Long duration) before
    // it's made (#62). The offer going early (sent first by a tick, or the screen being left)
    // cancels this, which takes the snackbar down.
    val undoLabel = stringResource(R.string.action_undo)
    LaunchedEffect(undoOffer?.id) {
        val offer = undoOffer ?: return@LaunchedEffect
        val text = when (val m = offer.message) {
            is UndoMessage.Deleted -> context.getString(R.string.undo_item_deleted, m.name)
            is UndoMessage.Cleared -> context.resources.getQuantityString(R.plurals.undo_checked_cleared, m.count, m.count)
            is UndoMessage.Restored -> context.resources.getQuantityString(R.plurals.undo_checked_restored, m.count, m.count)
        }
        val result = snackbarHostState.showSnackbar(text, actionLabel = undoLabel, duration = SnackbarDuration.Long)
        if (result == SnackbarResult.ActionPerformed) viewModel.undo(offer.id) else viewModel.sendHeld(offer.id)
    }
    // Leaving the list or the app sends what's waiting straight away, like the web app on pagehide.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.sendAllHeld() }
    LaunchedEffect(state.droppedChanges) {
        val dropped = state.droppedChanges
        if (dropped > 0) {
            snackbarHostState.showSnackbar(context.resources.getQuantityString(R.plurals.guest_changes_dropped, dropped, dropped))
            viewModel.clearDropped()
        }
    }

    val canScan = scanSupported && state.canWrite

    val areaById = remember(state.areas) { state.areas.associateBy { it.id } }
    val locale = Locale.getDefault()
    var rows by remember {
        mutableStateOf(buildRows(state.items, state.areas, state.openSort, state.boughtSort, state.collapsedAreas, locale, filter, state.showAreaHeadings))
    }
    var dragging by remember { mutableStateOf(false) }
    LaunchedEffect(state.items, state.areas, state.openSort, state.boughtSort, state.collapsedAreas, filter, state.showAreaHeadings) {
        if (!dragging) rows = buildRows(state.items, state.areas, state.openSort, state.boughtSort, state.collapsedAreas, locale, filter, state.showAreaHeadings)
    }

    val lazyListState = rememberLazyListState()
    val reorderState = rememberReorderableLazyListState(lazyListState) { from, to ->
        rows = rows.toMutableList().apply { add(to.index, removeAt(from.index)) }
    }

    fun commitReorder() {
        dragging = false
        val shown = buildRows(state.items, state.areas, state.openSort, state.boughtSort, state.collapsedAreas, locale, filter, state.showAreaHeadings)
        // With the headings hidden there's no header to take an item into another area, so a
        // drop among another area's items goes back where it was and nothing is saved (#24).
        if (!state.showAreaHeadings && movesBetweenAreas(rows, shown)) {
            rows = shown
            return
        }
        val plan = planReorder(rows)
        plan.areaMoves.forEach { (item, areaId) -> viewModel.moveToArea(item, areaId) }
        viewModel.reorder(plan.orderedIds)
        // A drop that changes nothing (above the first header, say) never updates the list, so
        // the row would stay where it was let go.
        if (plan.changesNothing(shown)) rows = shown
    }

    Box(Modifier.fillMaxSize().systemBarsPadding(), contentAlignment = Alignment.TopCenter) {
      Column(
        Modifier
            .fillMaxHeight()
            .fillMaxWidth()
            .widthIn(max = 680.dp)
            .padding(horizontal = 16.dp),
      ) {
        // Title header
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 12.dp)) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
            }
            Text(
                state.title,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(start = 4.dp),
            )
            Box {
                IconButton(onClick = { overflow = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.cd_more))
                }
                DropdownMenu(expanded = overflow, onDismissRequest = { overflow = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.menu_refresh)) }, onClick = { overflow = false; viewModel.refreshNow() })
                    // Read-only, so offered on shared read-only lists too. Writes the outstanding
                    // items in the same shape the add box parses, so a list round-trips through
                    // a chat message (mirrors the web app's "Copy list as text").
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.menu_copy_as_text)) },
                        enabled = state.items.any { !it.checked },
                        onClick = {
                            overflow = false
                            clipboard.setText(AnnotatedString(formatListAsText(state.items)))
                            // Android 13+ shows its own system "Copied" confirmation.
                            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                                scope.launch { snackbarHostState.showSnackbar(copiedMessage) }
                            }
                        },
                    )
                    // How lists look (rows, headings, images, sorts) lives in one sheet (#24).
                    // Display-only, so offered on read-only and link lists too.
                    DropdownMenuItem(text = { Text(stringResource(R.string.menu_display)) }, onClick = { overflow = false; showDisplay = true })
                    if (state.canWrite) {
                        HorizontalDivider()
                        // Areas live on the server: not for a guest list or one kept on the phone.
                        if (!state.isGuest && !state.isLocal) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.menu_manage_areas)) }, onClick = { overflow = false; onManageAreas() })
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_reorder_areas)) },
                                enabled = state.areas.size >= 2,
                                onClick = { overflow = false; showReorderAreas = true },
                            )
                        }
                        DropdownMenuItem(text = { Text(stringResource(R.string.menu_restore_checked)) }, onClick = { overflow = false; confirmUncheckAll = true })
                        DropdownMenuItem(text = { Text(stringResource(R.string.menu_clear_checked)) }, onClick = { overflow = false; confirmClearChecked = true })
                    }
                    if (state.isGuest) {
                        HorizontalDivider()
                        DropdownMenuItem(text = { Text(stringResource(R.string.menu_leave_list)) }, onClick = { overflow = false; confirmLeave = true })
                    }
                }
            }
        }

        // The list "card"
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth().weight(1f).padding(bottom = 16.dp).imePadding(),
        ) {
            Column(Modifier.fillMaxSize()) {
                if (state.isGuest) {
                    GuestBanner(
                        state = state,
                        onEnterPassword = { viewModel.passwordLink(onEnterPassword) },
                        onLeave = { confirmLeave = true },
                    )
                }
                if (state.canWrite) {
                    AddItemRow(
                        text = addText,
                        onTextChange = { addText = it },
                        onAdd = { name -> viewModel.addItem(name, null) },
                    )
                    RowDivider()
                }
                // A refresh with the list on screen shows here (#44); an empty list has the spinner.
                if (state.loading && state.items.isNotEmpty()) {
                    androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                when {
                    state.loading && state.items.isEmpty() ->
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    state.items.isEmpty() ->
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                if (state.canWrite) stringResource(R.string.items_empty_writable) else stringResource(R.string.items_empty_readonly),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(24.dp),
                            )
                        }
                    filter.isNotEmpty() && rows.none { it is Row.ItemRowData } ->
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                stringResource(R.string.items_no_matches),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(24.dp),
                            )
                        }
                    else -> Box(Modifier.fillMaxSize()) {
                        LazyColumn(
                            state = lazyListState,
                            modifier = Modifier.fillMaxSize(),
                            // Room to scroll the last item clear of the scan button.
                            contentPadding = PaddingValues(bottom = if (canScan) 80.dp else 0.dp),
                        ) {
                            items(rows, key = { it.key }) { row ->
                                ReorderableItem(reorderState, key = row.key) { _ ->
                                    when (row) {
                                        is Row.AreaHeaderRow -> SectionHeader(
                                            name = row.area?.name ?: stringResource(R.string.section_other),
                                            color = parseHexColor(row.area?.color),
                                            count = row.count,
                                            collapsed = row.collapsed,
                                            onToggle = { viewModel.toggleCollapsed(row.area?.id) },
                                        )
                                        is Row.CheckedHeaderRow -> SectionHeader(
                                            name = stringResource(R.string.section_checked),
                                            color = null,
                                            count = row.count,
                                            collapsed = row.collapsed,
                                            onToggle = viewModel::toggleCheckedCollapsed,
                                            collapseLabel = R.string.a11y_collapse_checked,
                                            expandLabel = R.string.a11y_expand_checked,
                                        )
                                        is Row.ItemRowData -> {
                                            val dragModifier = if (row.draggable && state.canWrite) {
                                                Modifier.longPressDraggableHandle(
                                                    onDragStarted = { dragging = true },
                                                    onDragStopped = { commitReorder() },
                                                )
                                            } else {
                                                Modifier
                                            }
                                            ItemRow(
                                                item = row.item,
                                                area = row.item.shopAreaId?.let { areaById[it] },
                                                showAreaName = row.showAreaName,
                                                enabled = state.canWrite,
                                                alt = row.alt,
                                                onToggle = { viewModel.toggleCheck(row.item) },
                                                onClick = { if (state.canWrite) editTarget = row.item },
                                                compact = state.density == Density.COMPACT,
                                                handleModifier = dragModifier,
                                                photoUrl = photos.urls[row.item.id]?.thumbnail,
                                                onPhotoClick = { viewing = photos.urls[row.item.id] },
                                                byline = bylineFor(row.item.attributed, row.item.checked, state.me, state.showOwnName),
                                            )
                                            RowDivider()
                                        }
                                    }
                                }
                            }
                        }
                        PinnedSectionHeader(
                            rows,
                            lazyListState,
                            onToggleArea = { viewModel.toggleCollapsed(it) },
                            onToggleChecked = viewModel::toggleCheckedCollapsed,
                        )
                    }
                }
            }
        }
      }
      // One above the other, so a message moves the button up instead of covering it.
      Column(Modifier.align(Alignment.BottomCenter).widthIn(max = 680.dp).fillMaxWidth()) {
          // Out of the way while typing, when there's little of the list left to see.
          if (canScan && WindowInsets.ime.getBottom(LocalDensity.current) == 0) {
              SmallFloatingActionButton(onClick = onScan, modifier = Modifier.align(Alignment.End).padding(end = 32.dp, bottom = 32.dp)) {
                  Icon(Icons.Outlined.PhotoCamera, contentDescription = stringResource(R.string.scan_title))
              }
          }
          SnackbarHost(snackbarHostState, modifier = Modifier.align(Alignment.CenterHorizontally))
      }
    }

    editTarget?.let { item ->
        // The photo changes under the open dialog, so it follows the live row, not the snapshot.
        val live = state.items.firstOrNull { it.id == item.id } ?: item
        ItemEditDialog(
            item = item,
            areas = state.areas,
            moveTargets = state.otherLists,
            canCopy = copySupported,
            onSave = { name, qty, areaId -> editTarget = null; viewModel.editItem(item, name, qty, areaId) },
            onMove = { target -> editTarget = null; viewModel.moveItem(item, target) },
            onCopy = { target -> editTarget = null; viewModel.copyItem(item, target) },
            onDelete = { editTarget = null; viewModel.deleteItem(item) },
            onDismiss = { editTarget = null },
            photo = if (photos.canEdit) {
                {
                    PhotoSection(
                        urls = photos.urls[live.id],
                        hasPhoto = live.imageKey != null,
                        busy = live.id in photos.busy,
                        onView = { viewing = photos.urls[live.id] },
                        onTake = { takePhotoFor(live) },
                        onChoose = { choosePhotoFor(live) },
                        onRemove = { confirmRemovePhoto = live },
                    )
                }
            } else {
                null
            },
        )
    }

    viewing?.let { urls -> PhotoViewer(urls, onDismiss = { viewing = null }) }

    confirmRemovePhoto?.let { item ->
        dev.otherworld.shoppinglist.ui.common.ConfirmDialog(
            title = stringResource(R.string.dialog_remove_photo_title),
            message = stringResource(R.string.dialog_remove_photo_message, item.name.trim()),
            confirmLabel = stringResource(R.string.photo_remove),
            onConfirm = { confirmRemovePhoto = null; viewModel.removePhoto(item) },
            onDismiss = { confirmRemovePhoto = null },
        )
    }

    if (showDisplay) {
        DisplaySheet(
            choices = DisplayChoices(
                density = state.density,
                showAreaHeadings = state.showAreaHeadings,
                showImages = photos.show,
                imagesServerTooOld = photos.serverTooOld,
                openSort = state.openSort,
                boughtSort = state.boughtSort,
            ),
            onDensity = viewModel::setDensity,
            onShowAreaHeadings = viewModel::setShowAreaHeadings,
            onShowImages = viewModel::setShowImages,
            onOpenSort = viewModel::setOpenSort,
            onBoughtSort = viewModel::setBoughtSort,
            onDismiss = { showDisplay = false },
        )
    }

    if (showReorderAreas) {
        ReorderAreasSheet(
            areas = state.areas,
            onReorder = viewModel::reorderAreas,
            onDismiss = { showReorderAreas = false },
        )
    }

    if (confirmLeave) {
        dev.otherworld.shoppinglist.ui.common.ConfirmDialog(
            title = stringResource(R.string.dialog_leave_list_title),
            message = stringResource(R.string.dialog_leave_list_message, state.title),
            confirmLabel = stringResource(R.string.action_leave),
            onConfirm = { confirmLeave = false; viewModel.leave(onLeft) },
            onDismiss = { confirmLeave = false },
        )
    }

    if (confirmUncheckAll) {
        dev.otherworld.shoppinglist.ui.common.ConfirmDialog(
            title = stringResource(R.string.menu_restore_checked),
            message = stringResource(R.string.dialog_restore_checked_message),
            confirmLabel = stringResource(R.string.action_restore),
            onConfirm = { confirmUncheckAll = false; viewModel.uncheckAll() },
            onDismiss = { confirmUncheckAll = false },
        )
    }

    if (confirmClearChecked) {
        dev.otherworld.shoppinglist.ui.common.ConfirmDialog(
            title = stringResource(R.string.menu_clear_checked),
            message = stringResource(R.string.dialog_clear_checked_message),
            onConfirm = { confirmClearChecked = false; viewModel.clearChecked() },
            onDismiss = { confirmClearChecked = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReorderAreasSheet(
    areas: List<ShopAreaModel>,
    onReorder: (List<Long>) -> Unit,
    onDismiss: () -> Unit,
) {
    // Seed once from the areas at open time (no key) so a background poll refresh can't reset an
    // in-progress drag. Every reorder — a drag drop or an accessibility action — commits
    // immediately, so the order is durable and survives rotation / process death (no reliance on
    // a dismiss-time commit).
    var order by remember { mutableStateOf(areas.sortedBy { it.sortOrder }) }
    val lazyListState = rememberLazyListState()
    val reorderState = rememberReorderableLazyListState(lazyListState) { from, to ->
        order = order.toMutableList().apply { add(to.index, removeAt(from.index)) }
    }
    val moveUpLabel = stringResource(R.string.a11y_move_up)
    val moveDownLabel = stringResource(R.string.a11y_move_down)
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 12.dp),
        ) {
            Text(
                stringResource(R.string.reorder_areas_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.size(4.dp))
            Text(
                stringResource(R.string.reorder_areas_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.size(12.dp))
            LazyColumn(
                state = lazyListState,
                modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
            ) {
                itemsIndexed(order, key = { _, area -> area.id }) { index, area ->
                    ReorderableItem(reorderState, key = area.id) { _ ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                // Screen readers can't perform the drag gesture, so expose the
                                // reorder as Move up / Move down custom actions on the row.
                                .semantics {
                                    customActions = buildList {
                                        if (index > 0) add(
                                            CustomAccessibilityAction(moveUpLabel) {
                                                val moved = order.toMutableList().apply { add(index - 1, removeAt(index)) }
                                                order = moved
                                                onReorder(moved.map { it.id })
                                                true
                                            },
                                        )
                                        if (index < order.size - 1) add(
                                            CustomAccessibilityAction(moveDownLabel) {
                                                val moved = order.toMutableList().apply { add(index + 1, removeAt(index)) }
                                                order = moved
                                                onReorder(moved.map { it.id })
                                                true
                                            },
                                        )
                                    }
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier
                                    .size(16.dp)
                                    .background(parseHexColor(area.color) ?: MaterialTheme.colorScheme.onSurfaceVariant, CircleShape),
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                area.name,
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Icon(
                                Icons.Filled.DragHandle,
                                contentDescription = stringResource(R.string.cd_drag_reorder),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.draggableHandle(
                                    onDragStopped = { onReorder(order.map { it.id }) },
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RowDivider() {
    Box(Modifier.fillMaxWidth().size(1.dp).background(MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)))
}

/**
 * A copy of the section the list is currently scrolled into, drawn over the top of the list.
 * Item rows no longer repeat the area name, so this keeps it on screen for groups that run
 * longer than the viewport. It is an overlay rather than a real `stickyHeader` because the
 * headers must stay ordinary list entries — `commitReorder` derives an item's area from the
 * header it was dropped under, so pulling them out of the list would break drag-to-recategorise.
 */
@Composable
internal fun PinnedSectionHeader(
    rows: List<Row>,
    lazyListState: LazyListState,
    onToggleArea: (Long?) -> Unit,
    onToggleChecked: () -> Unit,
) {
    val pinned by remember(rows) {
        derivedStateOf {
            rows.take(lazyListState.firstVisibleItemIndex + 1)
                .lastOrNull { it is Row.AreaHeaderRow || it is Row.CheckedHeaderRow }
        }
    }
    when (val header = pinned) {
        is Row.AreaHeaderRow ->
            SectionHeader(
                name = header.area?.name ?: stringResource(R.string.section_other),
                color = parseHexColor(header.area?.color),
                count = header.count,
                collapsed = header.collapsed,
                onToggle = { onToggleArea(header.area?.id) },
            )
        is Row.CheckedHeaderRow ->
            SectionHeader(
                name = stringResource(R.string.section_checked),
                color = null,
                count = header.count,
                collapsed = header.collapsed,
                onToggle = onToggleChecked,
                collapseLabel = R.string.a11y_collapse_checked,
                expandLabel = R.string.a11y_expand_checked,
            )
        else -> Unit
    }
}

@Composable
internal fun SectionHeader(
    name: String,
    color: Color?,
    count: Int,
    collapsed: Boolean = false,
    onToggle: (() -> Unit)? = null,
    collapseLabel: Int = R.string.a11y_collapse_area,
    expandLabel: Int = R.string.a11y_expand_area,
) {
    Row(
        Modifier
            .fillMaxWidth()
            // Card-coloured rather than a filled contrasting bar: the stripe and small caps
            // are enough to mark a section. Opaque (not transparent) so the pinned copy can
            // sit over scrolling rows.
            .background(MaterialTheme.colorScheme.surface)
            .heightIn(min = 44.dp)
            .let { modifier ->
                if (onToggle == null) modifier
                else modifier.clickable(
                    onClickLabel = stringResource(if (collapsed) expandLabel else collapseLabel),
                    onClick = onToggle,
                )
            }
            .padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Fixed height, not fillMaxHeight: this is also drawn as the pinned copy inside a
        // fillMaxSize Box, where filling the height would blow the header up to cover the list.
        Box(Modifier.width(4.dp).height(28.dp).background(color ?: MaterialTheme.colorScheme.onSurfaceVariant))
        if (onToggle != null) {
            Spacer(Modifier.width(4.dp))
            Icon(
                if (collapsed) Icons.AutoMirrored.Filled.KeyboardArrowRight else Icons.Filled.KeyboardArrowDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(4.dp))
        } else {
            Spacer(Modifier.width(12.dp))
        }
        Text(
            name.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            count.toString(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ItemRow(
    item: ItemModel,
    area: ShopAreaModel?,
    showAreaName: Boolean,
    enabled: Boolean,
    alt: Boolean,
    onToggle: () -> Unit,
    onClick: () -> Unit,
    compact: Boolean = false,
    handleModifier: Modifier = Modifier,
    photoUrl: String? = null,
    onPhotoClick: () -> Unit = {},
    byline: Byline? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (alt) LocalRowShade.current else Color.Transparent)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = if (compact) 4.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val checkbox = @Composable {
            Checkbox(
                checked = item.checked,
                onCheckedChange = { onToggle() },
                enabled = enabled,
                colors = CheckboxDefaults.colors(
                    checkedColor = MaterialTheme.colorScheme.primary,
                    uncheckedColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            )
        }
        if (compact) {
            // The 48dp min touch target is what makes rows tall. Shrink it to a 36dp box in
            // compact mode -- still a workable one-handed tap point, but far shorter rows.
            Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                CompositionLocalProvider(LocalMinimumInteractiveComponentEnforcement provides false) {
                    checkbox()
                }
            }
        } else {
            checkbox()
        }
        // Smaller in compact rows, so the photo never makes the row taller than the checkbox.
        if (photoUrl != null) {
            Spacer(Modifier.width(4.dp))
            PhotoThumb(photoUrl, if (compact) 28.dp else 32.dp, onClick = onPhotoClick)
        }
        Spacer(Modifier.width(8.dp))
        Text(
            // A name added on its own shows no amount until the server gives it the remembered one.
            item.quantity?.takeIf { it.isNotBlank() } ?: if (item.id < 0) "" else "1",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.widthIn(min = 18.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).then(handleModifier)) {
            Text(
                item.name,
                style = MaterialTheme.typography.bodyLarge,
                textDecoration = if (item.checked) TextDecoration.LineThrough else null,
                color = if (item.checked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            byline?.let { BylineText(it) }
        }
        Spacer(Modifier.width(8.dp))
        AreaTag(area, showName = showAreaName)
    }
}

/**
 * Who added or ticked an item. Only the name is cut short: the guest mark is its own text that
 * always stays in view, so a guest with a long name can't pass as a member (as on the web app).
 */
@Composable
private fun BylineText(byline: Byline) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            byline.name,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (byline.guest) {
            Spacer(Modifier.width(4.dp))
            Text(
                stringResource(R.string.item_by_guest),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 1,
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(4.dp))
                    .padding(horizontal = 4.dp),
            )
        }
    }
}

@Composable
private fun AreaTag(area: ShopAreaModel?, showName: Boolean) {
    val color = parseHexColor(area?.color) ?: MaterialTheme.colorScheme.onSurfaceVariant
    val name = area?.name ?: stringResource(R.string.section_other)
    Row(verticalAlignment = Alignment.CenterVertically) {
        // With the name hidden the dot is the only cue on the row, so it carries the
        // area name for TalkBack instead of leaving it as colour-only.
        Box(
            Modifier
                .size(8.dp)
                .background(color, CircleShape)
                .semantics { contentDescription = name },
        )
        if (showName) {
            Spacer(Modifier.width(6.dp))
            Text(
                name,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 110.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddItemRow(text: String, onTextChange: (String) -> Unit, onAdd: (String) -> Unit) {
    val canAdd = text.isNotBlank()
    val submit = {
        if (canAdd) {
            onAdd(text)
            onTextChange("")
        }
    }

    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = submit, enabled = canAdd, modifier = Modifier.size(40.dp)) {
            Icon(
                Icons.Filled.Add,
                contentDescription = stringResource(R.string.cd_add_item),
                tint = if (canAdd) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(4.dp))
        androidx.compose.foundation.text.BasicTextField(
            value = text,
            onValueChange = { new ->
                // A multi-line paste is a whole list: add one item per line straight away, like
                // the web app's paste handler. A single (possibly newline-padded) line just lands
                // in the field for editing. singleLine only shapes the IME/layout — pasted
                // newlines do arrive here.
                if (new.contains('\n')) {
                    // Only what was pasted: a search typed first mustn't join the first line.
                    val pasted = pastedText(text, new)
                    val lines = SmartInput.splitLines(pasted)
                    if (lines.size > 1) {
                        onAdd(pasted)
                        onTextChange("")
                    } else {
                        onTextChange(SmartInput.splitLines(new).firstOrNull().orEmpty())
                    }
                } else {
                    onTextChange(new)
                }
            },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.merge(TextStyle(color = MaterialTheme.colorScheme.onSurface)),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            modifier = Modifier.weight(1f).padding(vertical = 10.dp),
            decorationBox = { inner ->
                if (text.isEmpty()) {
                    Text(
                        stringResource(R.string.item_add_placeholder),
                        style = MaterialTheme.typography.bodyLarge,
                        fontStyle = FontStyle.Italic,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                inner()
            },
        )
        if (text.isNotEmpty()) {
            IconButton(onClick = { onTextChange("") }, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.cd_clear_input))
            }
        }
    }
}

@Composable
private fun ItemEditDialog(
    item: ItemModel,
    areas: List<ShopAreaModel>,
    moveTargets: List<ShoppingListModel>,
    canCopy: Boolean,
    onSave: (String, String?, Long?) -> Unit,
    onMove: (ShoppingListModel) -> Unit,
    onCopy: (ShoppingListModel) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
    photo: (@Composable () -> Unit)? = null,
) {
    var name by rememberSaveable { mutableStateOf(item.name) }
    var quantity by rememberSaveable { mutableStateOf(item.quantity.orEmpty()) }
    var areaId by remember { mutableStateOf(item.shopAreaId) }
    var pickingArea by remember { mutableStateOf(false) }
    var moveMenu by remember { mutableStateOf(false) }
    var copyMenu by remember { mutableStateOf(false) }
    val areaName = areas.firstOrNull { it.id == areaId }?.name ?: stringResource(R.string.item_no_area)

    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dialog_edit_item_title)) },
        text = {
            Column {
                androidx.compose.material3.OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.field_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.size(8.dp))
                androidx.compose.material3.OutlinedTextField(
                    value = quantity,
                    onValueChange = { quantity = it },
                    label = { Text(stringResource(R.string.field_quantity)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.size(8.dp))
                // A list with no areas (always so for one kept on the phone) has nothing to pick.
                if (areas.isNotEmpty()) {
                    TextButton(onClick = { pickingArea = true }) { Text(stringResource(R.string.item_area_label, areaName)) }
                }
                // Moves or copies right away when a target is picked (online-only), like the web
                // app's per-row "Move to list" and "Copy to list" menus; neither is part of Save.
                if (moveTargets.isNotEmpty()) {
                    Row {
                        Box {
                            TextButton(onClick = { moveMenu = true }) { Text(stringResource(R.string.item_move_to_list)) }
                            DropdownMenu(expanded = moveMenu, onDismissRequest = { moveMenu = false }) {
                                moveTargets.forEach { list ->
                                    DropdownMenuItem(text = { Text(list.title) }, onClick = { moveMenu = false; onMove(list) })
                                }
                            }
                        }
                        if (canCopy) {
                            Box {
                                TextButton(onClick = { copyMenu = true }) { Text(stringResource(R.string.item_copy_to_list)) }
                                DropdownMenu(expanded = copyMenu, onDismissRequest = { copyMenu = false }) {
                                    moveTargets.forEach { list ->
                                        DropdownMenuItem(text = { Text(list.title) }, onClick = { copyMenu = false; onCopy(list) })
                                    }
                                }
                            }
                        }
                    }
                }
                photo?.invoke()
            }
        },
        confirmButton = {
            TextButton(onClick = { if (name.isNotBlank()) onSave(name, quantity, areaId) }, enabled = name.isNotBlank()) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onDelete) { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
            }
        },
    )

    if (pickingArea) {
        AreaPickerDialog(
            areas = areas,
            selectedId = areaId,
            onSelect = {
                areaId = it
                pickingArea = false
            },
            onDismiss = { pickingArea = false },
        )
    }
}

/**
 * The areas to put an item in, as a dialog rather than a drop-down: a long list of areas (#32)
 * ran a drop-down off the bottom of the screen, where a dialog keeps clear of the system bars
 * and scrolls.
 */
@Composable
private fun AreaPickerDialog(
    areas: List<ShopAreaModel>,
    selectedId: Long?,
    onSelect: (Long?) -> Unit,
    onDismiss: () -> Unit,
) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.item_area_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                AreaChoice(stringResource(R.string.item_no_area), selectedId == null) { onSelect(null) }
                areas.sortedWith(compareBy({ it.sortOrder }, { it.id })).forEach { area ->
                    AreaChoice(area.name, selectedId == area.id) { onSelect(area.id) }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun AreaChoice(label: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onSelect, role = Role.RadioButton)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(12.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun GuestBanner(state: ItemsUiState, onEnterPassword: () -> Unit, onLeave: () -> Unit) {
    val (message, action) = when {
        state.guestState == GuestShareState.DEAD ->
            stringResource(R.string.guest_link_dead) to (stringResource(R.string.menu_leave_list) to onLeave)
        state.guestState == GuestShareState.PASSWORD_NEEDED ->
            stringResource(R.string.guest_password_changed) to (stringResource(R.string.guest_enter_password) to onEnterPassword)
        !state.canWrite -> stringResource(R.string.guest_view_only) to null
        else -> return
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        action?.let { (label, onClick) -> TextButton(onClick = onClick) { Text(label) } }
    }
    RowDivider()
}
