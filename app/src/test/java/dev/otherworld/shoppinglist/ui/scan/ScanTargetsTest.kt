package dev.otherworld.shoppinglist.ui.scan

import dev.otherworld.shoppinglist.domain.model.Permission
import dev.otherworld.shoppinglist.domain.model.ShoppingListModel
import org.junit.Assert.assertEquals
import org.junit.Test

class ScanTargetsTest {
    private fun list(id: Long, permission: Int = Permission.WRITE, guestShareId: Long? = null, isLocal: Boolean = false) =
        ShoppingListModel(id, "List $id", permission, isOwner = false, guestShareId = guestShareId, isLocal = isLocal)

    private val all = listOf(
        list(1),
        list(2, permission = Permission.READ),
        list(3, guestShareId = 30),
        list(4, guestShareId = 40),
        list(5, isLocal = true),
    )

    @Test
    fun `offers every list that can be added to`() {
        assertEquals(listOf(1L, 3L, 5L), scanTargetLists(all, loggedIn = true, deadShares = setOf(40)).map { it.id })
    }

    @Test
    fun `logged out, an old account's lists aren't offered`() {
        assertEquals(listOf(3L, 5L), scanTargetLists(all, loggedIn = false, deadShares = setOf(40)).map { it.id })
    }
}
