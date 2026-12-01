package dev.otherworld.shoppinglist.data.repo

import dev.otherworld.shoppinglist.domain.model.ItemModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

// Undo for deletes, Clear checked and Restore checked (#62): the change shows at once and is
// only made once its snackbar goes. Ported from the web app's pendingChanges tests, plus the hold.
class PendingChangesTest {

    private fun item(id: Long, checked: Boolean = false) = ItemModel(
        id = id,
        listId = 1,
        name = "item $id",
        quantity = null,
        unit = null,
        shopAreaId = null,
        checked = checked,
        checkedBy = if (checked) "adam" else null,
        sortOrder = id.toInt(),
        updatedAt = if (checked) "2026-12-01T10:00:00Z" else null,
        checkedByName = if (checked) "Adam" else null,
    )

    @Test
    fun `keeps items waiting to be deleted off a refreshed list`() {
        val items = listOf(item(1), item(2, true), item(3, true))
        val result = applyPending(1, items, listOf(PendingChange(1, 1, hide = setOf(2, 3))))
        assertEquals(listOf(1L), result.map { it.id })
    }

    @Test
    fun `leaves other lists alone`() {
        val items = listOf(item(1), item(2, true))
        assertSame(items, applyPending(1, items, listOf(PendingChange(1, 2, hide = setOf(2)))))
    }

    @Test
    fun `shows items waiting to be put back as unticked, with nobody ticking them`() {
        val result = applyPending(1, listOf(item(1, true), item(2, true)), listOf(PendingChange(1, 1, uncheck = setOf(1))))
        assertFalse(result[0].checked)
        assertNull(result[0].checkedBy)
        assertNull(result[0].checkedByName)
        assertTrue(result[1].checked)
    }

    @Test
    fun `lays several waiting changes over the same list`() {
        val result = applyPending(
            1,
            listOf(item(1, true), item(2, true), item(3)),
            listOf(PendingChange(1, 1, hide = setOf(2)), PendingChange(2, 1, uncheck = setOf(1))),
        )
        assertEquals(listOf(1L to false, 3L to false), result.map { it.id to it.checked })
    }

    @Test
    fun `undo drops the change without sending it`() = runTest {
        val pending = PendingChanges()
        var sent = 0
        val id = pending.hold(1, hide = setOf(2)) { sent++ }
        assertEquals(1, pending.changes.value.size)

        assertTrue(pending.undo(id))
        pending.flush()

        assertEquals(0, sent)
        assertTrue(pending.changes.value.isEmpty())
    }

    @Test
    fun `undone items come back exactly as they were`() = runTest {
        val pending = PendingChanges()
        val room = listOf(item(1, true), item(2, true))
        val id = pending.hold(1, uncheck = setOf(1, 2)) { }
        assertTrue(applyPending(1, room, pending.changes.value).none { it.checked })

        pending.undo(id)

        assertEquals(room, applyPending(1, room, pending.changes.value))
    }

    @Test
    fun `sending makes the change once, and undo is then too late`() = runTest {
        val pending = PendingChanges()
        var sent = 0
        val id = pending.hold(1, hide = setOf(2)) { sent++ }

        pending.send(id)
        pending.send(id)

        assertEquals(1, sent)
        assertFalse(pending.undo(id))
        assertTrue(pending.changes.value.isEmpty())
    }

    @Test
    fun `a flush sends only the list asked for, in the order held`() = runTest {
        val pending = PendingChanges()
        val order = mutableListOf<String>()
        pending.hold(1, uncheck = setOf(1)) { order += "restore" }
        pending.hold(2, hide = setOf(5)) { order += "other list" }
        pending.hold(1, hide = setOf(2)) { order += "delete" }

        pending.flush(1)

        assertEquals(listOf("restore", "delete"), order)
        assertEquals(listOf(2L), pending.changes.value.map { it.listId })
    }

    @Test
    fun `stays laid over the items until the send has finished`() = runTest {
        val pending = PendingChanges()
        val gate = CompletableDeferred<Unit>()
        val id = pending.hold(1, hide = setOf(2)) { gate.await() }

        val job = launch { pending.send(id) }
        testScheduler.runCurrent()
        assertEquals(1, pending.changes.value.size)

        gate.complete(Unit)
        job.join()
        assertTrue(pending.changes.value.isEmpty())
    }

    @Test
    fun `a flush waits for a send already under way, so nothing newer overtakes it`() = runTest {
        val pending = PendingChanges()
        val gate = CompletableDeferred<Unit>()
        val order = mutableListOf<String>()
        val id = pending.hold(1, uncheck = setOf(1)) { gate.await(); order += "restore" }

        launch { pending.send(id) }
        testScheduler.runCurrent()
        val tick = launch { pending.flush(1); order += "tick" }
        testScheduler.runCurrent()
        assertTrue(order.isEmpty())

        gate.complete(Unit)
        tick.join()
        assertEquals(listOf("restore", "tick"), order)
    }

    @Test
    fun `a failed send drops the change and the rest still go`() = runTest {
        val pending = PendingChanges()
        var sent = 0
        pending.hold(1, hide = setOf(1)) { error("disk full") }
        pending.hold(1, hide = setOf(2)) { sent++ }

        pending.flush(1)

        assertEquals(1, sent)
        assertTrue(pending.changes.value.isEmpty())
    }

    @Test
    fun `an item that reaches the server while waiting stays hidden and is sent by its new id`() = runTest {
        val pending = PendingChanges()
        var deleted: Set<Long> = emptySet()
        val id = pending.hold(1, hide = setOf(-7)) { deleted = it.hide }

        pending.remapItem(-7, 42)

        assertTrue(applyPending(1, listOf(item(42)), pending.changes.value).isEmpty())
        pending.send(id)
        assertTrue(42L in deleted)
    }
}
