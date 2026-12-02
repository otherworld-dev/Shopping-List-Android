package dev.otherworld.shoppinglist.data.repo

import dev.otherworld.shoppinglist.domain.model.ItemModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * A change shown at once but not yet made, while its Undo snackbar is up (#62). [hide] holds items
 * being deleted, [uncheck] items being put back on the list.
 */
data class PendingChange(
    val id: Long,
    val listId: Long,
    val hide: Set<Long> = emptySet(),
    val uncheck: Set<Long> = emptySet(),
)

/**
 * The phone's items with the changes still waiting on Undo laid over them, so a refresh or push
 * update in the meantime doesn't bring deleted items back or tick restored ones again. A port of
 * the web app's `applyPending`.
 */
internal fun applyPending(listId: Long, items: List<ItemModel>, pending: List<PendingChange>): List<ItemModel> {
    var result = items
    for (change in pending) {
        if (change.listId != listId) continue
        if (change.hide.isNotEmpty()) result = result.filter { it.id !in change.hide }
        if (change.uncheck.isNotEmpty()) {
            result = result.map {
                if (it.id in change.uncheck && it.checked) {
                    it.copy(checked = false, checkedBy = null, checkedByName = null, checkedByGuest = false)
                } else {
                    it
                }
            }
        }
    }
    return result
}

/**
 * Deletes, Clear checked and Restore checked wait here until their Undo snackbar goes, the same
 * as the web app. Nothing is written to Room or queued for the server until then, so Undo only
 * has to drop the change: the items, who ticked them and when are all still there. Sending
 * writes the change to Room and the offline queue as before, which deals with the server.
 */
@Singleton
class PendingChanges @Inject constructor() {
    private class Held(var change: PendingChange, val send: suspend (PendingChange) -> Unit)

    private val _changes = MutableStateFlow<List<PendingChange>>(emptyList())

    /** What's laid over the items on screen right now. */
    val changes: StateFlow<List<PendingChange>> = _changes.asStateFlow()

    private val lock = Any()
    private val waiting = LinkedHashMap<Long, Held>()
    private var nextId = 0L

    // One send at a time, so a flush waits for one already under way before anything newer is queued.
    private val sending = Mutex()

    // Outlives the screen, so a change sent on the way out still gets written.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Shows [hide] and [uncheck] on [listId] at once; [send] makes the change for real later, given
     * the change as it is by then (see [remapItem]). Returns its id.
     */
    fun hold(
        listId: Long,
        hide: Set<Long> = emptySet(),
        uncheck: Set<Long> = emptySet(),
        send: suspend (PendingChange) -> Unit,
    ): Long {
        val change = synchronized(lock) {
            val change = PendingChange(++nextId, listId, hide, uncheck)
            waiting[change.id] = Held(change, send)
            change
        }
        _changes.update { it + change }
        return change.id
    }

    /** Undo: drops the change if it's still waiting. False when it has already gone to be sent. */
    fun undo(id: Long): Boolean {
        val held = synchronized(lock) { waiting.remove(id) } ?: return false
        _changes.update { list -> list.filterNot { it.id == held.change.id } }
        return true
    }

    /**
     * An item added on the phone reached the server and swapped its temporary id for [realId]
     * while a change to it waits. Both ids are kept, so the row stays hidden (or unticked) on
     * either side of the swap and the send finds it by its new id.
     */
    fun remapItem(tempId: Long, realId: Long) {
        fun PendingChange.remapped() = copy(
            hide = if (tempId in hide) hide + realId else hide,
            uncheck = if (tempId in uncheck) uncheck + realId else uncheck,
        )
        synchronized(lock) { waiting.values.forEach { it.change = it.change.remapped() } }
        _changes.update { list -> list.map { it.remapped() } }
    }

    /** The snackbar went without Undo: makes the change, if it's still waiting. */
    suspend fun send(id: Long) = sendWhere { it.id == id }

    /** Makes every change waiting on [listId] (or on any list, if null) before something newer on it. */
    suspend fun flush(listId: Long? = null) = sendWhere { listId == null || it.listId == listId }

    /** [flush] for everything, without waiting, for when the screen is left or the app goes to the background. */
    fun flushInBackground() {
        if (synchronized(lock) { waiting.isEmpty() }) return
        scope.launch { flush() }
    }

    private suspend fun sendWhere(match: (PendingChange) -> Boolean) = withContext(NonCancellable) {
        sending.withLock {
            val taken = synchronized(lock) {
                val ids = waiting.values.filter { match(it.change) }.map { it.change.id }
                ids.mapNotNull { waiting.remove(it) }
            }
            for (held in taken) {
                // A failed write leaves Room as it was, so dropping the overlay shows the items as they
                // still are; the others waiting go on regardless.
                runCatching { held.send(held.change) }
                // Laid over the items until Room has the change, so nothing flickers back in between.
                _changes.update { list -> list.filterNot { it.id == held.change.id } }
            }
        }
    }
}
