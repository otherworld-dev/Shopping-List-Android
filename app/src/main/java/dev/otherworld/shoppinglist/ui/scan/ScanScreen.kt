package dev.otherworld.shoppinglist.ui.scan

import android.content.ActivityNotFoundException
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.CallMerge
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.toSize
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import dev.otherworld.shoppinglist.R
import dev.otherworld.shoppinglist.data.photo.ItemPhotoUrls
import dev.otherworld.shoppinglist.domain.scan.Cut
import dev.otherworld.shoppinglist.domain.scan.JoinOffer
import dev.otherworld.shoppinglist.domain.scan.MAX_COLUMNS
import dev.otherworld.shoppinglist.domain.scan.Page
import dev.otherworld.shoppinglist.domain.scan.PhotoLayout
import dev.otherworld.shoppinglist.domain.scan.ScanRow
import dev.otherworld.shoppinglist.domain.scan.addCut
import dev.otherworld.shoppinglist.domain.scan.addPoint
import dev.otherworld.shoppinglist.domain.scan.moveCorner
import dev.otherworld.shoppinglist.domain.scan.moveCut
import dev.otherworld.shoppinglist.domain.scan.movePoint
import dev.otherworld.shoppinglist.domain.scan.removePoint
import dev.otherworld.shoppinglist.ui.common.ConfirmDialog
import dev.otherworld.shoppinglist.ui.common.asString
import dev.otherworld.shoppinglist.ui.items.PhotoViewer
import dev.otherworld.shoppinglist.ui.lists.defaultListName
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/** Turns a photo of a list into items: take or choose one, check what was read, pick where it goes. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScanScreen(onClose: () -> Unit, viewModel: ScanViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val targets by viewModel.targets.collectAsStateWithLifecycle()
    val hasCorrections by viewModel.hasCorrections.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(state.added) {
        state.added?.let {
            // A toast, as it has to outlive this screen.
            val message = context.resources.getQuantityString(R.plurals.scan_added, it.count, it.count, it.listTitle)
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            onClose()
        }
    }

    // Saved, since the camera app can outlive this process.
    var cameraTarget by rememberSaveable { mutableStateOf<Uri?>(null) }
    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        cameraTarget?.let { if (taken) viewModel.usePhoto(it) else viewModel.cameraCancelled(it) }
        cameraTarget = null
    }
    val pickPicture = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { picked ->
        if (picked != null) viewModel.usePhoto(picked)
    }
    val noCamera = stringResource(R.string.error_no_camera)

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                title = { Text(stringResource(R.string.scan_title)) },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
            )
        },
    ) { padding ->
        Box(
            // Consumed, as the keyboard's height includes the navigation bar that's in the padding.
            Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                state.error?.let { Text(it.asString(), color = MaterialTheme.colorScheme.error) }
                val photo = state.photo
                val rows = state.rows
                if (photo == null) {
                    ChoosePhoto(
                        onTake = {
                            val target = viewModel.newCameraTarget()
                            cameraTarget = target
                            try {
                                takePicture.launch(target)
                            } catch (e: ActivityNotFoundException) {
                                viewModel.cameraCancelled(target)
                                cameraTarget = null
                                Toast.makeText(context, noCamera, Toast.LENGTH_SHORT).show()
                            }
                        },
                        onChoose = {
                            pickPicture.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                    )
                    if (hasCorrections) ForgetCorrections(onForget = viewModel::forgetCorrections)
                } else {
                    val choosing = rows == null && !state.reading
                    if (choosing) {
                        ColumnPhoto(photo, state.layout, onEdit = viewModel::editLayout)
                    } else {
                        ScannedPhoto(state.pagePhoto ?: photo)
                    }
                    if (choosing) {
                        Button(onClick = viewModel::read, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.scan_read))
                        }
                    } else if (rows == null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator()
                            Text(stringResource(R.string.scan_reading))
                        }
                    } else {
                        CheckItems(
                            rows = rows,
                            joinFor = state::joinFor,
                            onEdit = viewModel::editRow,
                            onJoin = viewModel::joinRow,
                            onAcceptJoin = viewModel::acceptJoin,
                            onRemove = viewModel::removeRow,
                            onAdd = viewModel::addRow,
                        )
                        targets?.let {
                            // From inside a list, that's the one they're for, unless it's gone since.
                            val startList = it.lists.firstOrNull { list -> list.id == viewModel.startListId }
                            if (startList != null) {
                                AddButton(state.lines.size, enabled = !state.adding, onClick = { viewModel.addTo(startList) })
                            } else {
                                ChooseTarget(
                                    targets = it,
                                    itemCount = state.lines.size,
                                    busy = state.adding,
                                    onAddToNew = viewModel::addToNew,
                                    onAddTo = viewModel::addTo,
                                )
                            }
                        }
                    }
                    TextButton(onClick = viewModel::startOver, enabled = !state.adding) {
                        Text(stringResource(R.string.scan_another))
                    }
                }
            }
        }
    }
}

@Composable
private fun ChoosePhoto(onTake: () -> Unit, onChoose: () -> Unit) {
    Text(stringResource(R.string.scan_intro))
    Text(stringResource(R.string.scan_tip), color = MaterialTheme.colorScheme.onSurfaceVariant)
    Button(onClick = onTake, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.photo_take)) }
    OutlinedButton(onClick = onChoose, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.photo_choose)) }
}

/** The photo above the text, to check one against the other. A tap shows it full screen. */
@Composable
private fun ScannedPhoto(photo: Uri) {
    var viewing by remember { mutableStateOf(false) }
    AsyncImage(
        model = photo,
        contentDescription = stringResource(R.string.scan_photo),
        contentScale = ContentScale.Fit,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 280.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable { viewing = true },
    )
    if (viewing) {
        PhotoViewer(ItemPhotoUrls(thumbnail = photo.toString(), full = photo.toString()), onDismiss = { viewing = false })
    }
}

/** Says that corrections are remembered, and lets them go. */
@Composable
private fun ForgetCorrections(onForget: () -> Unit) {
    var asking by rememberSaveable { mutableStateOf(false) }
    Text(stringResource(R.string.scan_corrections), color = MaterialTheme.colorScheme.onSurfaceVariant)
    TextButton(onClick = { asking = true }) { Text(stringResource(R.string.scan_forget_corrections)) }
    if (asking) {
        ConfirmDialog(
            title = stringResource(R.string.scan_forget_title),
            message = stringResource(R.string.scan_forget_message),
            confirmLabel = stringResource(R.string.action_forget),
            onConfirm = {
                asking = false
                onForget()
            },
            onDismiss = { asking = false },
        )
    }
}

/**
 * The photo with corners to drag in to where the page is, and a line on it at each cut, to drag to
 * the gaps between the columns and bend around the writing. It zooms with two fingers, and the lines stay as thin, to put them right
 * where they go.
 */
@Composable
private fun ColumnPhoto(
    photo: Uri,
    layout: PhotoLayout,
    onEdit: ((PhotoLayout) -> PhotoLayout) -> Unit,
) {
    val cuts = layout.cuts
    val context = LocalContext.current
    var frame by remember { mutableStateOf(IntSize.Zero) }
    var zoom by remember(photo) { mutableStateOf(PhotoZoom()) }
    // A photo is the same way round in every language.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        // Above the photo, out of the way of dragging.
        if (cuts.isNotEmpty()) RemoveCuts(cuts, zoom, frame.toSize(), onRemove = { index -> onEdit { it.copy(cuts = it.cuts - it.cuts[index]) } })
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .onSizeChanged { frame = it }
                .pointerInput(photo) {
                    awaitEachGesture {
                        do {
                            // Seen before the lines and the page, so neither takes a pinch for a drag.
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.changes.count { it.pressed } > 1) {
                                val centre = event.calculateCentroid(useCurrent = false)
                                // There's none yet when both fingers have only just come down.
                                if (centre.isSpecified) {
                                    zoom = zoom.changed(frame.toSize(), centre, event.calculatePan(), event.calculateZoom())
                                }
                                event.changes.forEach { it.consume() }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                }
                .then(
                    // One finger moves it once it's zoomed. Until then that scrolls the page.
                    if (!zoom.isZoomed) {
                        Modifier
                    } else {
                        Modifier.pointerInput(photo) {
                            detectDragGestures { change, by ->
                                change.consume()
                                zoom = zoom.changed(frame.toSize(), pan = by)
                            }
                        }
                    },
                ),
        ) {
            AsyncImage(
                // Larger than it's shown, to be sharp when zoomed.
                model = remember(photo) {
                    ImageRequest.Builder(context).data(photo).size(ZOOM_PIXELS).precision(Precision.INEXACT).build()
                },
                contentDescription = stringResource(R.string.scan_photo),
                contentScale = ContentScale.FillWidth,
                modifier = Modifier.fillMaxWidth().graphicsLayer {
                    transformOrigin = TransformOrigin(0f, 0f)
                    scaleX = zoom.scale
                    scaleY = zoom.scale
                    translationX = zoom.corner.x
                    translationY = zoom.corner.y
                },
            )
            LayoutLines(layout, zoom, frame.toSize(), onEdit, Modifier.matchParentSize())
        }
    }
    ChooseColumns(
        lines = cuts.size,
        isWhole = layout.page == Page.WHOLE,
        onWhole = { onEdit { it.copy(page = Page.WHOLE) } },
        // Zoomed in, a new line goes in the part that's showing.
        onAdd = {
            val near = if (zoom.isZoomed) zoom.middle(frame.toSize()) else null
            onEdit { it.copy(cuts = addCut(it.cuts, near, it.page)) }
        },
    )
}

private const val ZOOM_PIXELS = 3072

/** A remove button over each of [cuts] whose top is showing. */
@Composable
private fun RemoveCuts(cuts: List<Cut>, zoom: PhotoZoom, frame: Size, onRemove: (Int) -> Unit) {
    Box(Modifier.fillMaxWidth().height(LINE_TOUCH)) {
        cuts.forEachIndexed { index, cut ->
            val across = zoom.toFrame(cut.at(zoom.top(frame)), 0f, frame).x
            if (across in 0f..frame.width) {
                IconButton(
                    onClick = { onRemove(index) },
                    modifier = Modifier.offset {
                        val size = LINE_TOUCH.toPx()
                        IntOffset((across - size / 2).coerceIn(0f, max(0f, frame.width - size)).roundToInt(), 0)
                    },
                ) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = stringResource(R.string.scan_remove_line, index + 1),
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(24.dp).background(MaterialTheme.colorScheme.primary, CircleShape).padding(4.dp),
                    )
                }
            }
        }
    }
}

/** What a finger came down on. */
private sealed interface Grabbed {
    data class Line(val cut: Int) : Grabbed
    data class Point(val cut: Int, val point: Int) : Grabbed
    data class Corner(val corner: Int) : Grabbed
}

/**
 * The lines, to drag whole or by a point, and the page, to drag by its corners. A tap on a line
 * gives it another point, and a tap on a point takes that off.
 */
@Composable
private fun LayoutLines(
    layout: PhotoLayout,
    zoom: PhotoZoom,
    frame: Size,
    onEdit: ((PhotoLayout) -> PhotoLayout) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colour = MaterialTheme.colorScheme.primary
    // Read by gestures that go on while these change.
    val nowLayout by rememberUpdatedState(layout)
    val nowZoom by rememberUpdatedState(zoom)
    val nowFrame by rememberUpdatedState(frame)
    val edit by rememberUpdatedState(onEdit)
    val reach = with(LocalDensity.current) { (LINE_TOUCH / 2).toPx() }

    fun grab(at: Offset): Grabbed? {
        val cuts = nowLayout.cuts
        val points = cuts.flatMapIndexed { c, cut ->
            cut.points.indices.map { p -> Grabbed.Point(c, p) to handle(cut, p, nowZoom, nowFrame, reach / 2) }
        }
        val corners = nowLayout.page.corners.indices.mapNotNull { corner ->
            cornerHandle(nowLayout.page, corner, nowZoom, nowFrame, reach / 2)?.let { Grabbed.Corner(corner) to it }
        }
        (points + corners).map { (what, place) -> what to (place - at).getDistance() }
            .filter { it.second <= reach }.minByOrNull { it.second }?.let { return it.first }
        val (across, down) = nowZoom.toPhoto(at, nowFrame)
        return cuts.mapIndexed { c, cut -> Grabbed.Line(c) to abs(cut.at(down) - across) * nowFrame.width * nowZoom.scale }
            .filter { it.second <= reach }.minByOrNull { it.second }?.first
    }

    fun move(what: Grabbed, by: Offset) {
        if (nowFrame.isEmpty()) return
        val across = by.x / (nowFrame.width * nowZoom.scale)
        val down = by.y / (nowFrame.height * nowZoom.scale)
        edit {
            when (what) {
                is Grabbed.Line -> it.copy(cuts = moveCut(it.cuts, what.cut, across, it.page))
                is Grabbed.Point -> it.copy(cuts = movePoint(it.cuts, what.cut, what.point, across, down, it.page))
                is Grabbed.Corner -> moveCorner(it, what.corner, across, down)
            }
        }
    }

    Box(
        modifier
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val what = grab(down.position) ?: return@awaitEachGesture
                    // Taken here, so neither the photo nor the page moves with it.
                    val dragged = awaitTouchSlopOrCancellation(down.id) { change, over ->
                        change.consume()
                        move(what, over)
                    }
                    if (dragged != null) {
                        drag(dragged.id) {
                            move(what, it.positionChange())
                            it.consume()
                        }
                        return@awaitEachGesture
                    }
                    val up = currentEvent.changes.firstOrNull { it.id == down.id && it.changedToUp() } ?: return@awaitEachGesture
                    if (up.uptimeMillis - down.uptimeMillis > viewConfiguration.longPressTimeoutMillis) return@awaitEachGesture
                    up.consume()
                    val tapped = nowZoom.toPhoto(up.position, nowFrame).y
                    edit {
                        when (what) {
                            is Grabbed.Line -> it.copy(cuts = addPoint(it.cuts, what.cut, tapped))
                            is Grabbed.Point -> it.copy(cuts = removePoint(it.cuts, what.cut, what.point, it.page))
                            is Grabbed.Corner -> it
                        }
                    }
                }
            }
            .drawBehind {
                val page = Path().apply {
                    layout.page.corners.forEachIndexed { i, corner ->
                        val (x, y) = zoom.toFrame(corner.across, corner.down, frame)
                        if (i == 0) moveTo(x, y) else lineTo(x, y)
                    }
                    close()
                }
                // What's left out is dimmed.
                clipPath(page, ClipOp.Difference) { drawRect(Color.Black, alpha = 0.55f) }
                drawPath(page, colour, style = Stroke(2.dp.toPx()))
                layout.cuts.forEach { cut ->
                    val line = Path().apply {
                        cut.points.forEachIndexed { i, point ->
                            val (x, y) = zoom.toFrame(point.across, point.down, frame)
                            if (i == 0) moveTo(x, y) else lineTo(x, y)
                        }
                    }
                    drawPath(line, colour, style = Stroke(2.dp.toPx()))
                    cut.points.indices.forEach { i ->
                        // See-through, to see what it's being put on.
                        val centre = handle(cut, i, zoom, frame, reach / 2)
                        drawCircle(colour, reach / 2, centre, alpha = 0.2f)
                        drawCircle(colour, reach / 2, centre, style = Stroke(2.dp.toPx()))
                    }
                }
                // Squares, to tell them from the circles of a line.
                layout.page.corners.indices.forEach { corner ->
                    val centre = cornerHandle(layout.page, corner, zoom, frame, reach / 2) ?: return@forEach
                    val square = Size(reach, reach)
                    val topLeft = centre - Offset(reach / 2, reach / 2)
                    drawRoundRect(colour, topLeft, square, CornerRadius(4.dp.toPx()), alpha = 0.2f)
                    drawRoundRect(colour, topLeft, square, CornerRadius(4.dp.toPx()), style = Stroke(3.dp.toPx()))
                }
            },
    ) {
        // Only for a screen reader, to move them with.
        layout.cuts.forEachIndexed { index, cut ->
            val middle = cut.at(0.5f)
            Slider(
                label = stringResource(R.string.scan_column_line, index + 1),
                value = middle,
                centre = Offset(zoom.toFrame(middle, 0f, frame).x, frame.height / 2),
                onSet = { to -> onEdit { it.copy(cuts = moveCut(it.cuts, index, to - middle, it.page)) } },
            )
        }
    }
}

/** An unseen control at [centre] that a screen reader can set from 0 to 1. */
@Composable
private fun Slider(label: String, value: Float, centre: Offset, onSet: (Float) -> Unit) {
    Box(
        Modifier
            .offset { (centre - Offset(LINE_TOUCH.toPx() / 2, LINE_TOUCH.toPx() / 2)).round() }
            .size(LINE_TOUCH)
            .semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..1f)
                setProgress { to ->
                    onSet(to)
                    true
                }
            },
    )
}

/** Where the handle for a [corner] is in the frame, moved in by [radius] at its edges. Null when it's out of sight. */
private fun cornerHandle(page: Page, corner: Int, zoom: PhotoZoom, frame: Size, radius: Float): Offset? {
    val (across, down) = page.corners[corner]
    val at = zoom.toFrame(across, down, frame)
    // A little over, as a corner on the very edge can be rounded to just past it.
    if (frame.minDimension < radius * 2 || at.x !in -1f..frame.width + 1 || at.y !in -1f..frame.height + 1) return null
    return Offset(at.x.coerceIn(radius, frame.width - radius), at.y.coerceIn(radius, frame.height - radius))
}

/** Where the handle for a point of [cut] is in the frame. Those at the ends are moved in by [radius], to be whole. */
private fun handle(cut: Cut, point: Int, zoom: PhotoZoom, frame: Size, radius: Float): Offset {
    val (across, down) = cut.points[point]
    val inset = when (point) {
        0 -> radius
        cut.points.lastIndex -> -radius
        else -> 0f
    }
    return zoom.toFrame(across, down, frame) + Offset(0f, inset)
}

/** Wide enough to get hold of. */
private val LINE_TOUCH = 48.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChooseColumns(
    lines: Int,
    isWhole: Boolean,
    onWhole: () -> Unit,
    onAdd: () -> Unit,
) {
    Text(stringResource(R.string.scan_columns), color = MaterialTheme.colorScheme.onSurfaceVariant)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = onAdd, enabled = lines < MAX_COLUMNS - 1) { Text(stringResource(R.string.scan_add_line)) }
        TextButton(onClick = onWhole, enabled = !isWhole) { Text(stringResource(R.string.scan_whole_photo)) }
    }
}

/** Each item in its own field to fix, with what else it might be under it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CheckItems(
    rows: List<ScanRow>,
    joinFor: (ScanRow) -> JoinOffer?,
    onEdit: (Int, String) -> Unit,
    onJoin: (Int) -> Unit,
    onAcceptJoin: (JoinOffer) -> Unit,
    onRemove: (Int) -> Unit,
    onAdd: () -> Unit,
) {
    Text(
        stringResource(R.string.scan_items_label),
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.semantics { heading() },
    )
    Text(stringResource(R.string.scan_check), color = MaterialTheme.colorScheme.onSurfaceVariant)
    rows.forEachIndexed { index, row ->
        key(row.id) {
            Column {
                OutlinedTextField(
                    value = row.text,
                    onValueChange = { onEdit(row.id, it) },
                    singleLine = true,
                    trailingIcon = {
                        Row {
                            if (index > 0) {
                                IconButton(onClick = { onJoin(row.id) }) {
                                    Icon(Icons.AutoMirrored.Filled.CallMerge, contentDescription = stringResource(R.string.scan_join))
                                }
                            }
                            IconButton(onClick = { onRemove(row.id) }) {
                                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.cd_remove))
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth(),
                )
                val join = joinFor(row)
                if (row.choices.isNotEmpty() || join != null) {
                    Text(
                        stringResource(R.string.scan_did_you_mean),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    FlowRow(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.choices.forEach { option ->
                            FilterChip(selected = option == row.text, onClick = { onEdit(row.id, option) }, label = { Text(option) })
                        }
                    }
                    if (join != null) {
                        SuggestionChip(
                            onClick = { onAcceptJoin(join) },
                            label = { Text(pluralStringResource(R.plurals.scan_join_as, join.rows.size, join.rows.size, join.name)) },
                        )
                    }
                }
            }
        }
    }
    TextButton(onClick = onAdd) { Text(stringResource(R.string.cd_add_item)) }
}

@Composable
private fun ChooseTarget(
    targets: ScanTargets,
    itemCount: Int,
    busy: Boolean,
    onAddToNew: (String) -> Unit,
    onAddTo: (dev.otherworld.shoppinglist.domain.model.ShoppingListModel) -> Unit,
) {
    var chosenId by rememberSaveable { mutableLongStateOf(0L) }
    var useNew by rememberSaveable { mutableStateOf(true) }
    var name by rememberSaveable { mutableStateOf("") }
    val chosen = targets.lists.firstOrNull { it.id == chosenId }
    val toNew = targets.canCreate && (useNew || targets.lists.isEmpty())
    val blankName = remember { defaultListName(LocalDate.now(), Locale.getDefault()) }

    Column(Modifier.selectableGroup()) {
        if (targets.canCreate) {
            TargetOption(stringResource(R.string.scan_new_list), selected = toNew, onClick = { useNew = true })
            if (toNew) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.dialog_list_name_label)) },
                    supportingText = if (name.isBlank()) {
                        { Text(stringResource(R.string.field_blank_name, blankName)) }
                    } else {
                        null
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(start = 48.dp),
                )
            }
        }
        if (targets.lists.isNotEmpty()) {
            TargetOption(stringResource(R.string.scan_existing_list), selected = !toNew, onClick = { useNew = false })
            if (!toNew) {
                var open by remember { mutableStateOf(false) }
                Box(Modifier.padding(start = 48.dp)) {
                    OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            chosen?.title ?: stringResource(R.string.scan_choose_list),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                            textAlign = TextAlign.Start,
                        )
                        Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                    }
                    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                        targets.lists.forEach { list ->
                            DropdownMenuItem(text = { Text(list.title) }, onClick = { open = false; chosenId = list.id })
                        }
                    }
                }
            }
        }
    }
    AddButton(
        itemCount = itemCount,
        enabled = !busy && (toNew || chosen != null),
        onClick = { if (toNew) onAddToNew(name.trim().ifEmpty { blankName }) else chosen?.let(onAddTo) },
    )
}

@Composable
private fun AddButton(itemCount: Int, enabled: Boolean, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled && itemCount > 0, modifier = Modifier.fillMaxWidth()) {
        Text(pluralStringResource(R.plurals.scan_add, itemCount, itemCount))
    }
}

@Composable
private fun TargetOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 8.dp),
    ) {
        RadioButton(selected = selected, onClick = null, modifier = Modifier.padding(horizontal = 12.dp))
        Text(label)
    }
}
