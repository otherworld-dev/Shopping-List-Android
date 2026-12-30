package dev.otherworld.shoppinglist.ui.scan

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.otherworld.shoppinglist.R
import dev.otherworld.shoppinglist.data.auth.CredentialStore
import dev.otherworld.shoppinglist.data.auth.LocalMode
import dev.otherworld.shoppinglist.data.guest.GuestRepository
import dev.otherworld.shoppinglist.data.local.GuestShareState
import dev.otherworld.shoppinglist.data.photo.PhotoDecodeException
import dev.otherworld.shoppinglist.data.photo.PhotoProcessor
import dev.otherworld.shoppinglist.data.photo.PhotoTooLargeException
import dev.otherworld.shoppinglist.data.repo.ItemAdder
import dev.otherworld.shoppinglist.data.repo.ListRepository
import dev.otherworld.shoppinglist.data.repo.ScanCorrections
import dev.otherworld.shoppinglist.data.repo.ScanFailedException
import dev.otherworld.shoppinglist.data.repo.ScanRepository
import dev.otherworld.shoppinglist.domain.model.ShoppingListModel
import dev.otherworld.shoppinglist.domain.scan.Cut
import dev.otherworld.shoppinglist.domain.scan.CutPoint
import dev.otherworld.shoppinglist.domain.scan.JoinOffer
import dev.otherworld.shoppinglist.domain.scan.Page
import dev.otherworld.shoppinglist.domain.scan.PhotoLayout
import dev.otherworld.shoppinglist.domain.scan.ScanRow
import dev.otherworld.shoppinglist.domain.scan.acceptJoin
import dev.otherworld.shoppinglist.domain.scan.joinRow
import dev.otherworld.shoppinglist.ui.common.UiText
import dev.otherworld.shoppinglist.ui.common.errorText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import retrofit2.HttpException
import java.io.IOException
import java.util.Locale
import javax.inject.Inject

/** Where scanned items can go. */
data class ScanTargets(
    /** Lists this user can add to, A to Z. */
    val lists: List<ShoppingListModel> = emptyList(),
    /** Logged in, or using the app without an account. */
    val canCreate: Boolean = false,
)

data class ScanUiState(
    /** The photo being read or checked; null until there is one. */
    val photo: Uri? = null,
    /** Just the page from it, once that's been sent; null when all of it was. */
    val pagePhoto: Uri? = null,
    /** The part of the photo to read, and its columns (see Columns.kt). */
    val layout: PhotoLayout = PhotoLayout(),
    val reading: Boolean = false,
    /** What was read, as the user has it now; null until the photo has been read. */
    val rows: List<ScanRow>? = null,
    /** Rows that may be one item between them, as they were when that was worked out. */
    val joins: List<JoinOffer> = emptyList(),
    val adding: Boolean = false,
    val error: UiText? = null,
    /** Set once the items are on a list, for the screen to say so and close. */
    val added: ScanAdded? = null,
) {
    /** What to offer to join a row with those under it as. */
    fun joinFor(row: ScanRow): JoinOffer? = joins.firstOrNull { it.rows.first().id == row.id && it.fits(rows.orEmpty()) }

    /** What there is to add. */
    val lines: List<String> get() = rows.orEmpty().map { it.text.trim() }.filter { it.isNotEmpty() }
}

data class ScanAdded(val count: Int, val listTitle: String)

/** The lists that can be added to: the ones shown on the lists screen, less any that are view only. */
internal fun scanTargetLists(
    lists: List<ShoppingListModel>,
    loggedIn: Boolean,
    deadShares: Set<Long>,
): List<ShoppingListModel> = lists.filter { list ->
    list.canWrite && if (list.isGuest) list.guestShareId !in deadShares else loggedIn || list.isLocal
}

@HiltViewModel
class ScanViewModel @Inject constructor(
    private val scans: ScanRepository,
    private val photos: PhotoProcessor,
    private val adder: ItemAdder,
    private val corrections: ScanCorrections,
    lists: ListRepository,
    guests: GuestRepository,
    credentialStore: CredentialStore,
    localMode: LocalMode,
    private val saved: SavedStateHandle,
) : ViewModel() {

    /** The list the scan was started from, or 0 from the lists screen. */
    val startListId: Long = saved.get<Long>("listId") ?: 0L

    val targets: StateFlow<ScanTargets?> = combine(
        lists.observeLists(), guests.observeShares(), credentialStore.accountFlow, localMode.enabled,
    ) { all, shares, account, local ->
        val dead = shares.filter { it.state == GuestShareState.DEAD }.map { it.id }.toSet()
        val collator = java.text.Collator.getInstance(Locale.getDefault())
        ScanTargets(
            lists = scanTargetLists(all, loggedIn = account != null, deadShares = dead)
                .sortedWith { a, b -> collator.compare(a.title, b.title) },
            canCreate = account != null || local,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    // Kept over the app being closed in the background, so what's been checked isn't lost.
    private val _state = MutableStateFlow(
        ScanUiState(
            photo = saved[KEY_PHOTO],
            pagePhoto = saved[KEY_PAGE_PHOTO],
            layout = PhotoLayout(
                cuts = saved.get<ArrayList<String>>(KEY_CUTS).orEmpty().map { Cut.restore(it) },
                page = saved.get<FloatArray>(KEY_PAGE)?.let { page -> Page(page.toList().chunked(2) { (x, y) -> CutPoint(x, y) }) } ?: Page.WHOLE,
            ),
            rows = saved.get<ArrayList<String>>(KEY_ROWS)?.mapIndexed { i, row -> ScanRow.restore(i, row) },
        ),
    )
    val state: StateFlow<ScanUiState> = _state.asStateFlow()

    /** Whether there are corrections from earlier scans to forget. */
    val hasCorrections: StateFlow<Boolean> = corrections.all.map { it.isNotEmpty() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), corrections.all.value.isNotEmpty())

    fun forgetCorrections() = corrections.clear()

    private var reading: Job? = null

    init {
        // Closed part way through reading: the server has carried on, if it got the photo.
        val photo = _state.value.photo
        val under = saved.get<LongArray>(KEY_SCANS)
        if (photo != null && under != null && _state.value.rows == null) read(photo) { under.toList() }
        findJoins()
    }

    fun newCameraTarget(): Uri = photos.newCameraTarget()

    fun cameraCancelled(target: Uri) = photos.discard(target)

    /** A photo to read, once the user has said where its columns are. */
    fun usePhoto(photo: Uri) {
        startOver()
        saved[KEY_PHOTO] = photo
        _state.value = ScanUiState(photo = photo)
        val before = PhotoLayout(page = Page.INSET)
        editLayout { before }
        viewModelScope.launch {
            val page = try {
                photos.findPage(photo)
            } catch (e: PhotoDecodeException) {
                // Said when it's sent.
                null
            } ?: return@launch
            // Not once the user has started on it, or on another.
            if (_state.value.photo == photo && !_state.value.reading) editLayout { if (it == before) it.copy(page = page) else it }
        }
    }

    /** Changes what's read, with the functions for that in Columns.kt. */
    fun editLayout(edit: (PhotoLayout) -> PhotoLayout) {
        val layout = edit(_state.value.layout)
        saved[KEY_CUTS] = ArrayList(layout.cuts.map(Cut::save))
        saved[KEY_PAGE] = layout.page.corners.flatMap { listOf(it.across, it.down) }.toFloatArray()
        _state.update { it.copy(layout = layout) }
    }

    /** Sends the photo off, and again after it went wrong. */
    fun read() {
        val photo = _state.value.photo ?: return
        if (_state.value.reading) return
        val layout = _state.value.layout
        showPage(photo, layout.page)
        read(photo) { scans.start(photo, layout).also { saved[KEY_SCANS] = it.toLongArray() } }
    }

    /** Swaps the photo that's shown for just the [page] that's read. */
    private fun showPage(photo: Uri, page: Page) {
        setPagePhoto(null)
        if (page == Page.WHOLE) return
        viewModelScope.launch {
            val shown = try {
                photos.savePage(photo, page)
            } catch (e: IOException) {
                // All of it does as well.
                return@launch
            }
            val now = _state.value
            // Sent again with another page meanwhile, or given up on.
            if (now.photo == photo && now.layout.page == page) setPagePhoto(shown) else photos.discard(shown)
        }
    }

    private fun setPagePhoto(shown: Uri?) {
        _state.value.pagePhoto?.let(photos::discard)
        saved[KEY_PAGE_PHOTO] = shown
        _state.update { it.copy(pagePhoto = shown) }
    }

    private fun read(photo: Uri, start: suspend () -> List<Long>) {
        _state.update { it.copy(reading = true, error = null) }
        reading = viewModelScope.launch {
            try {
                val lines = scans.await(start())
                forgetScans()
                if (lines.isEmpty()) {
                    setPagePhoto(null)
                    photos.discard(photo)
                    saved[KEY_PHOTO] = null
                    _state.value = ScanUiState(error = UiText(R.string.scan_nothing_found))
                } else {
                    setRows(lines.mapIndexed { i, line -> ScanRow(i, line.text, line) })
                    _state.update { it.copy(reading = false) }
                    findJoins()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                forgetScans()
                // The photo stays, to try again with.
                _state.update { it.copy(reading = false, error = scanErrorText(e)) }
            }
        }
    }

    /** The server needn't keep a scan that's been read, or that nobody is waiting for. */
    private fun forgetScans() {
        saved.get<LongArray>(KEY_SCANS)?.let { scans.forget(it.toList()) }
        saved[KEY_SCANS] = null
    }

    fun editRow(id: Int, text: String) = setRows(
        // One item to a row, whatever is pasted.
        _state.value.rows.orEmpty().map { if (it.id == id) it.copy(text = text.replace(LINE_BREAKS, " ")) else it },
    )

    fun removeRow(id: Int) = setRows(_state.value.rows.orEmpty().filter { it.id != id })

    /** Puts a row on the end of the one above, and looks again at what the two of them might be. */
    fun joinRow(id: Int) {
        val before = _state.value.rows.orEmpty()
        val index = before.indexOfFirst { it.id == id }
        if (index < 1) return
        setRows(joinRow(before, id))
        val joined = before[index - 1].id
        val read = _state.value.rows.orEmpty().firstOrNull { it.id == joined }?.read ?: return
        viewModelScope.launch {
            val line = scans.suggest(listOf(read.text)).single()
            // Unless it's been joined again, or is gone.
            setRows(_state.value.rows?.map { if (it.id == joined && it.read == read) it.copy(read = line) else it } ?: return@launch)
        }
    }

    fun acceptJoin(offer: JoinOffer) {
        setRows(acceptJoin(_state.value.rows.orEmpty(), offer))
    }

    private fun findJoins() {
        val rows = _state.value.rows ?: return
        viewModelScope.launch {
            val joins = scans.joins(rows)
            _state.update { it.copy(joins = joins) }
        }
    }

    fun addRow() {
        val rows = _state.value.rows.orEmpty()
        setRows(rows + ScanRow(id = (rows.maxOfOrNull { it.id } ?: -1) + 1, text = ""))
    }

    private fun setRows(rows: List<ScanRow>) {
        saved[KEY_ROWS] = ArrayList(rows.map(ScanRow::save))
        _state.update { it.copy(rows = rows) }
    }

    /** Back to choosing a photo. */
    fun startOver() {
        reading?.cancel()
        forgetScans()
        setPagePhoto(null)
        _state.value.photo?.let(photos::discard)
        saved[KEY_PHOTO] = null
        saved[KEY_CUTS] = null
        saved[KEY_PAGE] = null
        saved[KEY_ROWS] = null
        _state.value = ScanUiState()
    }

    fun addTo(list: ShoppingListModel) = add(list.title) { adder.addToList(list.id, it) }

    fun addToNew(title: String) = add(title) {
        adder.addToNewList(title, it)
        true
    }

    private fun add(title: String, action: suspend (List<String>) -> Boolean) {
        val lines = _state.value.lines
        val rows = _state.value.rows.orEmpty()
        if (lines.isEmpty() || _state.value.adding) return
        _state.update { it.copy(adding = true, error = null) }
        viewModelScope.launch {
            // Leaving the screen half way mustn't lose it.
            val done = withContext(NonCancellable) {
                action(lines).also { if (it) corrections.learn(rows) }
            }
            _state.update {
                if (done) it.copy(added = ScanAdded(lines.size, title)) else it.copy(adding = false, error = UiText(R.string.scan_list_gone))
            }
        }
    }

    override fun onCleared() {
        forgetScans()
        _state.value.pagePhoto?.let(photos::discard)
        _state.value.photo?.let(photos::discard)
    }

    private companion object {
        const val KEY_PHOTO = "photo"
        const val KEY_PAGE_PHOTO = "pagePhoto"
        const val KEY_CUTS = "cuts"
        const val KEY_PAGE = "page"
        const val KEY_SCANS = "scans"
        const val KEY_ROWS = "rows"
        val LINE_BREAKS = Regex("[\\r\\n]+")
    }
}

/** What to say when a photo of a list couldn't be read. */
internal fun scanErrorText(error: Throwable): UiText = when {
    // Both are IOExceptions, which otherwise mean there's no connection.
    error is PhotoDecodeException -> UiText(R.string.error_photo_unsupported)
    error is PhotoTooLargeException || error is HttpException && error.code() == 413 -> UiText(R.string.error_photo_too_large)
    error is ScanFailedException -> UiText(R.string.scan_failed)
    error is HttpException && error.code() == 412 -> UiText(R.string.scan_unavailable)
    error is HttpException && error.code() == 429 -> UiText(R.string.scan_too_many)
    else -> errorText(error)
}
