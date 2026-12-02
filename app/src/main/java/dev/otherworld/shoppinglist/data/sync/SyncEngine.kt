package dev.otherworld.shoppinglist.data.sync

import android.os.SystemClock
import androidx.room.withTransaction
import dev.otherworld.shoppinglist.data.auth.CredentialStore
import dev.otherworld.shoppinglist.data.guest.GuestSendResult
import dev.otherworld.shoppinglist.data.guest.GuestSender
import dev.otherworld.shoppinglist.data.guest.GuestShareMarks
import dev.otherworld.shoppinglist.data.local.AppDatabase
import dev.otherworld.shoppinglist.data.local.GuestShareState
import dev.otherworld.shoppinglist.data.local.MutationEntity
import dev.otherworld.shoppinglist.data.local.toEntity
import dev.otherworld.shoppinglist.data.local.toModel
import dev.otherworld.shoppinglist.data.prefs.DisplayPrefs
import dev.otherworld.shoppinglist.data.remote.OcsService
import dev.otherworld.shoppinglist.data.remote.dto.CheckRequest
import dev.otherworld.shoppinglist.data.remote.dto.CreateItemRequest
import dev.otherworld.shoppinglist.data.remote.dto.CreateListRequest
import dev.otherworld.shoppinglist.data.remote.dto.ListPreferencesRequest
import dev.otherworld.shoppinglist.data.remote.dto.ReorderListsRequest
import dev.otherworld.shoppinglist.data.remote.dto.ReorderRequest
import dev.otherworld.shoppinglist.data.remote.dto.UpdateAreaRequest
import dev.otherworld.shoppinglist.data.remote.dto.UpdateItemRequest
import dev.otherworld.shoppinglist.data.remote.dto.updateItemBody
import dev.otherworld.shoppinglist.data.remote.dto.UpdateListRequest
import dev.otherworld.shoppinglist.data.remote.dto.UpdateSettingsRequest
import dev.otherworld.shoppinglist.domain.text.SmartInput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import retrofit2.HttpException
import dev.otherworld.shoppinglist.data.repo.PendingChanges
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Drains the FIFO mutation queue to the server. Mutations reference local row ids; the real
 * server id is resolved at drain time. Creates run first (FIFO), so by the time a dependent
 * op runs the temp id has been remapped to the server id (in Room and in the queue).
 *
 * Each change goes to a [Destination]: the user's own server, or the server behind one share
 * link. Changes keep their order within a destination, and a failure pauses only its own
 * destination for the rest of the drain, so one server being down never holds up another.
 *
 * Error policy (see [SyncErrorPolicy]): network errors pause the destination (retry on
 * reconnect); 404s are discarded (deleted elsewhere); server errors (5xx, 429) are transient and
 * retry WITHOUT burning an attempt, so a restarting server never costs queued changes; only
 * genuine rejections count toward [MAX_ATTEMPTS] before being discarded. A [SyncBackoff]
 * cooldown per destination spaces failed drains out, so a burst of requestSync calls (a
 * multi-line paste) can't exhaust a mutation's attempts inside a second.
 */
@Singleton
class SyncEngine @Inject constructor(
    private val service: OcsService,
    private val db: AppDatabase,
    private val connectivity: ConnectivityObserver,
    private val json: Json,
    private val smartInput: SmartInput,
    private val guestSender: GuestSender,
    private val shareMarks: GuestShareMarks,
    private val credentialStore: CredentialStore,
    private val displayPrefs: DisplayPrefs,
    private val appStatus: ServerAppStatus,
    private val pending: PendingChanges,
) {
    private val itemDao = db.itemDao()
    private val listDao = db.listDao()
    private val areaDao = db.areaDao()
    private val mutationDao = db.mutationDao()
    private val shareDao = db.guestShareDao()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val backoffs = mutableMapOf<Destination, SyncBackoff>()
    private fun backoff(d: Destination) = backoffs.getOrPut(d) { SyncBackoff() }

    private val _syncing = MutableStateFlow(false)
    val syncing: StateFlow<Boolean> = _syncing.asStateFlow()

    /**
     * What's stopping each destination's queue, cleared once the destination sends again. The
     * change named in a problem is the one at the front, which everything after it waits behind
     * (#44): before this, a change the server kept failing held the queue up with no sign of it.
     */
    private val _problems = MutableStateFlow<Map<Destination, SyncProblem>>(emptyMap())
    val problems: StateFlow<Map<Destination, SyncProblem>> = _problems.asStateFlow()

    /**
     * The last change given up on (dropped after [MAX_ATTEMPTS] rejections). Held until the user
     * has seen it, since a background drain can drop one while no screen is listening.
     */
    private val _dropped = MutableStateFlow<SyncProblem?>(null)
    val dropped: StateFlow<SyncProblem?> = _dropped.asStateFlow()

    /** Wall-clock time the own server last had every queued change, null until it has this run. */
    private val _lastSynced = MutableStateFlow<Long?>(null)
    val lastSynced: StateFlow<Long?> = _lastSynced.asStateFlow()

    /** When the user last asked for a sync, so its problems show without waiting. */
    private val _forcedAt = MutableStateFlow<Long?>(null)
    val forcedAt: StateFlow<Long?> = _forcedAt.asStateFlow()

    val pendingCount get() = mutationDao.count()

    /** Fire-and-forget drain request. */
    fun requestSync() {
        scope.launch { drain() }
    }

    /**
     * Sends everything now, for the refresh button: skips the cooldowns, and doesn't trust the
     * phone's idea of being offline (it can be wrong after a network switch), letting the request
     * itself say. Returns how many changes are still waiting.
     */
    suspend fun syncNow(): Int {
        drain(force = true)
        // Stamped after, so a problem this very drain found counts as one the user asked about.
        _forcedAt.value = System.currentTimeMillis()
        return mutationDao.all().size
    }

    fun acknowledgeDropped() {
        _dropped.value = null
    }

    /**
     * Gives up on change [seq] at the front of [d]'s queue, so the ones behind it can go. Only
     * that change goes, unless it's adding an item: the item and everything queued for it go too,
     * as the server never had it. A list that was never created can't be skipped: its items'
     * changes all hang on it. Returns false when it can't be skipped, or when [seq] is no longer
     * at the front (it was sent while the dialog was open), so a different change is never lost.
     */
    suspend fun skipStuck(d: Destination, seq: Long): Boolean {
        val skipped = mutex.withLock {
            val shares = listDao.guestLists().associate { it.id to it.guestShareId }
            val m = mutationDao.all().firstOrNull { destinationOf(it, shares) == d } ?: return@withLock false
            if (m.seq != seq) return@withLock false
            if (m.entity == MutationEntities.LIST && m.type == MutationTypes.CREATE) return@withLock false
            db.withTransaction {
                if (m.type == MutationTypes.CREATE && m.entity == MutationEntities.ITEM) {
                    mutationDao.deleteByTarget(MutationEntities.ITEM, m.targetId)
                    itemDao.deleteById(m.targetId)
                } else {
                    mutationDao.deleteBySeq(m.seq)
                }
            }
            _problems.update { it - d }
            backoff(d).recordSuccess()
            true
        }
        if (skipped) requestSync()
        return skipped
    }

    /**
     * Drains the queue once. A destination that fails (offline, down, rate limited, waiting for a
     * password) is skipped for the rest of this drain while the others carry on. Returns true only
     * when the queue fully drained; [SyncWorker] schedules a retry otherwise. [force] is a drain
     * the user asked for: see [syncNow].
     */
    suspend fun drain(force: Boolean = false): Boolean = mutex.withLock {
        if (!force && !connectivity.isOnline.value) return false
        _syncing.value = true
        try {
            val now = SystemClock.elapsedRealtime()
            val blocked = mutableSetOf<Destination>()
            if (credentialStore.current() == null) {
                blocked += Destination.Own
                _problems.update { it - Destination.Own }
            }
            shareDao.all().filter { it.state != GuestShareState.OK }.forEach { blocked += Destination.Guest(it.id) }
            if (!force) backoffs.forEach { (d, b) -> if (!b.isReady(now)) blocked += d }
            var ownChecked = false
            while (true) {
                val guestListShares = listDao.guestLists().associate { it.id to it.guestShareId }
                val m = firstRunnable(mutationDao.all(), { destinationOf(it, guestListShares) }, blocked) ?: break
                val d = destinationOf(m, guestListShares)
                // Without the server app every change 404s and would be dropped as deleted
                // elsewhere, so the own server's first change waits until it's known to be there.
                // Asked here rather than up front, so guest changes ahead of it aren't held up.
                if (d == Destination.Own && !ownChecked) {
                    ownChecked = true
                    val blocker = appStatus.syncBlocker()
                    if (blocker != null) {
                        backoff(d).recordFailure(SystemClock.elapsedRealtime())
                        val problem = if (isServerAppMissing(blocker)) {
                            SyncProblem(SyncProblemKind.APP_MISSING, detailOf(blocker), stuckChange(m))
                        } else {
                            problemOf(blocker, stuckChange(m))
                        }
                        setProblem(d, problem)
                        blocked += d
                        continue
                    }
                }
                when (d) {
                    Destination.Orphan -> mutationDao.deleteBySeq(m.seq)
                    else -> if (!sendOne(m, d, force)) blocked += d
                }
            }
            if (Destination.Own !in blocked && credentialStore.current() != null) {
                // Nothing of the own server's is left (it was never blocked, so it ran dry).
                _problems.update { it - Destination.Own }
                _lastSynced.value = System.currentTimeMillis()
            }
            // A queue can also empty without sending (a guest list left, its changes dropped).
            val shares = listDao.guestLists().associate { it.id to it.guestShareId }
            val queued = mutationDao.all().map { destinationOf(it, shares) }.toSet()
            _problems.update { it.filterKeys { d -> d in queued } }
            mutationDao.oldest() == null
        } finally {
            _syncing.value = false
        }
    }

    /** Records [d]'s latest problem, keeping when the run of failures began. */
    private fun setProblem(d: Destination, problem: SyncProblem) {
        _problems.update { it + (d to problem.copy(since = it[d]?.since ?: problem.since)) }
    }

    /** The front change's description for a problem; its name is looked up while the row exists. */
    private suspend fun stuckChange(m: MutationEntity): StuckChange {
        val name = when (m.entity) {
            MutationEntities.ITEM -> itemDao.getById(m.targetId)?.name
            MutationEntities.LIST -> listDao.getById(m.targetId)?.title
            else -> listDao.getById(m.listId)?.title
        }
        return StuckChange(m.seq, m.entity, m.type, name)
    }

    /** Sends one change; false when its destination must wait for the rest of this drain. */
    private suspend fun sendOne(m: MutationEntity, d: Destination, force: Boolean): Boolean {
        // Described before sending: a successful create renames the row's id underneath it.
        val change = stuckChange(m)
        val outcome = runCatching {
            if (d is Destination.Guest) executeGuest(m, d.shareId) else { execute(m); false }
        }
        val now = SystemClock.elapsedRealtime()
        if (outcome.isSuccess) {
            backoff(d).recordSuccess()
            _problems.update { it - d }
            if (!outcome.getOrThrow()) mutationDao.deleteBySeq(m.seq)
            return true
        }
        val error = outcome.exceptionOrNull()
        val action = failureAction(error, d)
        when (action) {
            // These have their own word on the screen (the guest banner); Discard isn't a problem.
            is FailureAction.MarkDead, is FailureAction.MarkReadOnly,
            is FailureAction.MarkPasswordNeeded, FailureAction.Discard -> Unit
            else -> setProblem(d, problemOf(error, change))
        }
        return when (action) {
            is FailureAction.MarkDead -> { shareMarks.dead(action.shareId); false }
            is FailureAction.MarkReadOnly -> { shareMarks.readOnly(action.shareId); false }
            is FailureAction.MarkPasswordNeeded -> { shareMarks.passwordNeeded(action.shareId); false }
            // Network down: retry on reconnect.
            is FailureAction.Halt -> {
                if (action.backoff) backoff(d).recordFailure(now)
                false
            }
            // Gone on the server, benign; unless the server app itself has gone, which 404s too.
            FailureAction.Discard -> if (d == Destination.Own && !appStatus.check()) {
                backoff(d).recordFailure(now)
                false
            } else {
                mutationDao.deleteBySeq(m.seq)
                true
            }
            // Server trouble, not this mutation's fault: cool down with the attempt count untouched.
            FailureAction.Transient -> { backoff(d).recordFailure(now); false }
            FailureAction.CountAttempt -> {
                backoff(d).recordFailure(now)
                // A drain the user asked for skips the cooldown, so it doesn't count towards giving
                // up: a few quick taps on Refresh would otherwise drop the change.
                val attempts = if (force) m.attempts else m.attempts + 1
                if (!force && attempts >= MAX_ATTEMPTS) {
                    mutationDao.deleteBySeq(m.seq)
                    // Gave up: held until seen, and no longer what's holding the queue up.
                    _dropped.value = _problems.value[d]
                    _problems.update { it - d }
                    true
                } else {
                    mutationDao.update(m.copy(attempts = attempts))
                    false
                }
            }
        }
    }

    /**
     * Sends one guest change. True when its queue row was kept: a ticked create's row becomes the
     * tick (same seq, so it goes next), which then retries alone and never re-creates the item.
     */
    private suspend fun executeGuest(m: MutationEntity, shareId: Long): Boolean {
        val share = shareDao.getById(shareId) ?: return false
        val localAreas = areaDao.getByList(m.listId).map { it.toModel() }
        val result = guestSender.send(m, share, localAreas) as? GuestSendResult.Created ?: return false
        result.detectedAreaId?.let { area ->
            itemDao.getById(m.targetId)?.let { row -> if (row.shopAreaId == null) itemDao.upsert(row.copy(shopAreaId = area)) }
        }
        return db.withTransaction {
            remapItemId(
                tempId = m.targetId, realId = result.localId, updatedAt = result.updatedAt,
                quantity = result.quantity, shopAreaId = result.serverAreaId,
            )
            if (!result.tickPending) return@withTransaction false
            // Re-read: the remap has already rewritten this row's targetId.
            val row = mutationDao.getBySeq(m.seq) ?: return@withTransaction false
            mutationDao.update(
                row.copy(
                    type = MutationTypes.CHECK,
                    targetId = result.localId,
                    payload = json.encodeToString(CheckPayload.serializer(), CheckPayload(true)),
                    attempts = 0,
                ),
            )
            true
        }
    }

    private suspend fun execute(m: MutationEntity) {
        when (m.entity) {
            MutationEntities.ITEM -> executeItem(m)
            MutationEntities.LIST -> executeList(m)
            MutationEntities.AREA -> executeArea(m)
        }
    }

    private suspend fun executeArea(m: MutationEntity) {
        when (m.type) {
            MutationTypes.REORDER -> {
                // No bulk area-reorder endpoint: push each area's sortOrder. Re-running the whole
                // loop on retry is idempotent. Areas deleted on the server (404) are skipped; other
                // failures propagate so drain halts/retries.
                val p = json.decodeFromString<ReorderPayload>(m.payload)
                p.sortedIds.forEachIndexed { index, areaId ->
                    runCatching { service.updateArea(m.listId, areaId, UpdateAreaRequest(sortOrder = index)) }
                        .onFailure { e -> if (e !is HttpException || e.code() != 404) throw e }
                }
            }
        }
    }

    private suspend fun executeItem(m: MutationEntity) {
        when (m.type) {
            MutationTypes.CREATE -> {
                val p = json.decodeFromString<ItemCreatePayload>(m.payload)
                val areaId = if (p.detectArea) detectQueuedArea(m, p) else p.shopAreaId
                val created = service.createItem(
                    m.listId,
                    CreateItemRequest(
                        p.name, p.quantity, p.unit, areaId, p.areaExplicit, p.checked,
                        quantityExplicit = p.quantityExplicit,
                    ),
                ).ocs.data
                remapItemId(
                    tempId = m.targetId, realId = created.id, updatedAt = created.updatedAt,
                    quantity = created.quantity, shopAreaId = created.shopAreaId,
                )
                // The server gives a new item the photo it remembers for that name.
                takeImageKey(created.id, created.imageKey)
                // An explicit area assignment makes the server learn this name -> area; pull the
                // updated keywords back so the next auto-detect picks them up immediately.
                if (p.areaExplicit) refreshAreas(m.listId)
            }
            MutationTypes.UPDATE -> {
                val p = json.decodeFromString<ItemUpdatePayload>(m.payload)
                val updated = service.updateItem(
                    m.listId, m.targetId,
                    updateItemBody(
                        json,
                        UpdateItemRequest(p.name, p.quantity, p.unit, p.shopAreaId, p.sortOrder, p.areaExplicit, p.quantityExplicit),
                        p.clearArea,
                    ),
                ).ocs.data
                // A rename can bring the photo remembered for the new name.
                if (p.name != null) takeImageKey(m.targetId, updated.imageKey)
                if (p.areaExplicit == true) refreshAreas(m.listId)
            }
            MutationTypes.CHECK -> {
                val p = json.decodeFromString<CheckPayload>(m.payload)
                service.checkItem(m.listId, m.targetId, CheckRequest(p.checked))
            }
            MutationTypes.DELETE -> service.deleteItem(m.listId, m.targetId)
            MutationTypes.REORDER -> {
                val p = json.decodeFromString<ReorderPayload>(m.payload)
                service.reorder(m.listId, ReorderRequest(p.sortedIds))
            }
            MutationTypes.CLEAR_CHECKED -> service.clearChecked(m.listId)
            MutationTypes.UNCHECK_ALL -> service.uncheckAll(m.listId)
        }
    }

    private suspend fun executeList(m: MutationEntity) {
        when (m.type) {
            MutationTypes.CREATE -> {
                val p = json.decodeFromString<TitlePayload>(m.payload)
                val created = service.createList(CreateListRequest(p.title)).ocs.data
                remapListId(tempId = m.targetId, realId = created.id)
            }
            MutationTypes.RENAME -> {
                val p = json.decodeFromString<TitlePayload>(m.payload)
                service.updateList(m.targetId, UpdateListRequest(p.title))
            }
            MutationTypes.UPDATE_PREFERENCES -> {
                val p = json.decodeFromString<PinPayload>(m.payload)
                service.updateListPreferences(m.targetId, ListPreferencesRequest(p.isPinned))
            }
            MutationTypes.REORDER_LISTS -> {
                val ids = json.decodeFromString<ListOrderPayload>(m.payload).idsToSend()
                if (ids.isNotEmpty()) service.reorderLists(ReorderListsRequest(ids))
            }
            MutationTypes.UPDATE_SETTINGS -> {
                val p = json.decodeFromString<SettingsPayload>(m.payload)
                service.updateSettings(UpdateSettingsRequest(listSort = p.listSort))
            }
            MutationTypes.DELETE -> service.deleteList(m.targetId)
        }
    }

    /**
     * Detects the area for an item that was added before its list's areas reached the phone,
     * fetching them first if they still haven't. The local row takes the area too, unless the
     * user has already given it one.
     */
    private suspend fun detectQueuedArea(m: MutationEntity, p: ItemCreatePayload): Long? {
        if (areaDao.getByList(m.listId).isEmpty()) refreshAreas(m.listId)
        val areas = areaDao.getByList(m.listId).map { it.toModel() }
        val areaId = areaForQueuedCreate(p, areas, smartInput) ?: return null
        itemDao.getById(m.targetId)?.let { row ->
            if (row.shopAreaId == null) itemDao.upsert(row.copy(shopAreaId = areaId))
        }
        return areaId
    }

    /** Re-fetches a list's shop areas (e.g. after the server learned a new keyword). */
    private suspend fun refreshAreas(listId: Long) {
        if (listId <= 0) return
        val areas = runCatching { service.getAreas(listId).ocs.data }.getOrNull() ?: return
        db.withTransaction {
            areaDao.deleteByList(listId)
            areaDao.upsertAll(areas.map { it.toEntity(listId) })
        }
    }

    /** The photo the server chose for an item; only photo changes ever set it on the phone. */
    private suspend fun takeImageKey(itemId: Long, imageKey: String?) {
        val row = itemDao.getById(itemId) ?: return
        if (row.imageKey != imageKey) itemDao.update(row.copy(imageKey = imageKey))
    }

    /** Swap a temp item id for the real server id across Room and the queue. */
    /**
     * Swap a temp item id for the real server id across Room and the queue. [quantity] is what
     * the server gave the item, which fills in a name added without an amount; a row that has
     * one (typed, or a merge queued behind the create) keeps it.
     */
    private suspend fun remapItemId(tempId: Long, realId: Long, updatedAt: String?, quantity: String?, shopAreaId: Long?) {
        if (tempId == realId) return
        // Before Room swaps the ids, so a row waiting on Undo never shows between the two.
        pending.remapItem(tempId, realId)
        db.withTransaction {
            val temp = itemDao.getById(tempId) ?: return@withTransaction
            itemDao.deleteById(tempId)
            itemDao.upsert(
                temp.copy(
                    id = realId, updatedAt = updatedAt, quantity = temp.quantity ?: quantity,
                    shopAreaId = areaAfterCreate(temp.shopAreaId, shopAreaId),
                ),
            )
            mutationDao.remapTarget(MutationEntities.ITEM, tempId, realId)
            remapReorderIds(tempId, realId)
        }
    }

    /** Swap a temp list id for the real server id across Room and the queue. */
    private suspend fun remapListId(tempId: Long, realId: Long) {
        if (tempId == realId) return
        db.withTransaction {
            val temp = listDao.getById(tempId) ?: return@withTransaction
            listDao.deleteById(tempId)
            listDao.upsert(temp.copy(id = realId))
            itemDao.remapListId(tempId, realId)
            areaDao.remapListId(tempId, realId)
            mutationDao.remapTarget(MutationEntities.LIST, tempId, realId)
            mutationDao.remapListId(tempId, realId)
            remapListOrderIds(tempId, realId)
        }
        displayPrefs.remapList(tempId, realId)
    }

    /** Rewrite any queued reorder payloads that reference the old (temp) item id. */
    private suspend fun remapReorderIds(oldId: Long, newId: Long) {
        for (mutation in mutationDao.reorderMutations()) {
            val p = json.decodeFromString<ReorderPayload>(mutation.payload)
            if (oldId in p.sortedIds) {
                val updated = p.copy(sortedIds = p.sortedIds.map { if (it == oldId) newId else it })
                mutationDao.update(mutation.copy(payload = json.encodeToString(ReorderPayload.serializer(), updated)))
            }
        }
    }

    /** Rewrite queued list orders that still hold a list's temp id. */
    private suspend fun remapListOrderIds(oldId: Long, newId: Long) {
        for (mutation in mutationDao.byType(MutationTypes.REORDER_LISTS)) {
            val updated = json.decodeFromString<ListOrderPayload>(mutation.payload).remapped(oldId, newId) ?: continue
            mutationDao.update(mutation.copy(payload = json.encodeToString(ListOrderPayload.serializer(), updated)))
        }
    }

    private companion object {
        const val MAX_ATTEMPTS = 3
    }
}
