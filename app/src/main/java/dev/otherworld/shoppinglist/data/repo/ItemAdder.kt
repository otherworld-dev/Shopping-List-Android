package dev.otherworld.shoppinglist.data.repo

import androidx.room.withTransaction
import dev.otherworld.shoppinglist.data.local.AppDatabase
import dev.otherworld.shoppinglist.data.local.toModel
import dev.otherworld.shoppinglist.data.sync.SyncEngine
import dev.otherworld.shoppinglist.domain.model.ItemModel
import dev.otherworld.shoppinglist.domain.model.ShopAreaModel
import dev.otherworld.shoppinglist.domain.scan.withoutPlus
import dev.otherworld.shoppinglist.domain.text.SmartInput
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Adds typed, pasted or scanned lines to a list with the web app's smart behaviour: parse the
 * quantity out of the text, auto-detect a shop area, and merge into an existing unchecked item
 * of the same name instead of creating a duplicate, or else untick a ticked-off one.
 */
@Singleton
class ItemAdder @Inject constructor(
    private val db: AppDatabase,
    private val lists: ListRepository,
    private val items: ItemRepository,
    private val pending: PendingChanges,
    private val smartInput: SmartInput,
    private val sync: SyncEngine,
) {
    /**
     * Adds [lines] in order, so a later line merges into an item an earlier line just created —
     * the same as the web app's paste handler, which awaits each create before the next.
     *
     * With [amountsAreTotals] the lines say how many are wanted, not how many more, so an item
     * in [current] takes the amount of its line, unless that has a plus ("+4 Milk"). Lines for
     * the same thing still add up.
     */
    suspend fun add(
        listId: Long,
        lines: List<String>,
        areas: List<ShopAreaModel>,
        current: List<ItemModel>,
        explicitAreaId: Long?,
        defaultAreaId: Long?,
        amountsAreTotals: Boolean = false,
    ) {
        // Room's flow won't have re-emitted between lines, so track the batch's own
        // creates/merges locally for duplicate detection.
        var existing = current
        // Those no line has been for yet.
        val replaceable = if (amountsAreTotals) current.mapTo(mutableSetOf<Long>()) { it.id } else mutableSetOf<Long>()
        for (line in lines) {
            val more = if (amountsAreTotals) withoutPlus(line) else null
            val replace = if (more == null) replaceable else emptySet<Long>()
            when (val plan = smartInput.planAdd(more ?: line, areas, existing, explicitAreaId, defaultAreaId, replace)) {
                null -> Unit
                is SmartInput.AddPlan.Create -> {
                    val created = items.createItem(
                        listId = listId,
                        name = plan.name,
                        quantity = plan.quantity,
                        shopAreaId = plan.shopAreaId,
                        areaExplicit = plan.areaExplicit,
                        checked = plan.checked,
                        // With no areas known yet there was nothing to detect against.
                        detectAreaOnSync = areas.isEmpty(),
                        areaIsListDefault = plan.areaIsDefault,
                    )
                    existing = existing + created
                }
                is SmartInput.AddPlan.Merge -> {
                    val replaced = replaceable.remove(plan.target.id) && more == null
                    if (replaced && plan.newName == null && plan.quantity == plan.target.quantity.orEmpty()) continue
                    items.updateItem(
                        plan.target,
                        name = plan.newName,
                        quantity = plan.quantity,
                        quantityExplicit = if (replaced) true else null,
                    )
                    existing = existing.map {
                        if (it.id == plan.target.id) it.copy(name = plan.newName ?: it.name, quantity = plan.quantity) else it
                    }
                }
                is SmartInput.AddPlan.Recycle -> {
                    replaceable -= plan.target.id
                    // A typed amount is the one the name gets next time; a bare name keeps the old one.
                    if (plan.quantity != null) {
                        items.updateItem(plan.target, quantity = plan.quantity, quantityExplicit = true)
                    }
                    items.check(plan.target, checked = false)
                    existing = existing.map {
                        if (it.id == plan.target.id) it.copy(checked = false, quantity = plan.quantity ?: it.quantity) else it
                    }
                }
            }
        }
    }

    /**
     * Adds the [lines] of a scanned list to the list [listId], whether or not it's on screen.
     * Its amounts are totals, so scanning it twice doesn't double them. False when the list is gone.
     */
    suspend fun addToList(listId: Long, lines: List<String>): Boolean {
        // What's waiting on Undo there goes first, so nothing merges into an item about to be deleted.
        pending.flush(listId)
        val added = db.withTransaction { addToStored(listId, lines) }
        // Those asked for on the way couldn't see changes that weren't committed yet.
        sync.requestSync()
        return added
    }

    /**
     * Makes a list called [title] with [lines] on it. All in one transaction: the list's
     * temporary id is swapped for the server's once it syncs, and an item added after that
     * under the old one would be on no list at all.
     */
    suspend fun addToNewList(title: String, lines: List<String>) {
        db.withTransaction { addToStored(lists.createList(title), lines) }
        sync.requestSync()
    }

    private suspend fun addToStored(listId: Long, lines: List<String>): Boolean {
        val list = lists.getList(listId) ?: return false
        add(
            listId = listId,
            lines = lines,
            areas = db.areaDao().getByList(listId).map { it.toModel() },
            current = db.itemDao().getByList(listId).map { it.toModel() },
            explicitAreaId = null,
            defaultAreaId = list.defaultAreaId,
            amountsAreTotals = true,
        )
        return true
    }
}
