package dev.otherworld.shoppinglist.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Minimal slice of /cloud/capabilities needed to discover the notify_push WebSocket endpoint. */
@Serializable
data class CapabilitiesResponse(
    val capabilities: CapabilitiesBlock = CapabilitiesBlock(),
)

@Serializable
data class CapabilitiesBlock(
    @SerialName("notify_push") val notifyPush: NotifyPushCaps? = null,
    val theming: ThemingCaps? = null,
    @SerialName("shopping_list") val shoppingList: ShoppingListCaps? = null,
)

@Serializable
data class ThemingCaps(
    /** The instance's primary brand colour, e.g. "#3B8338". */
    val color: String? = null,
    @SerialName("color-element") val colorElement: String? = null,
    @SerialName("color-element-bright") val colorElementBright: String? = null,
    val name: String? = null,
)

@Serializable
data class NotifyPushCaps(
    val endpoints: NotifyPushEndpoints? = null,
)

@Serializable
data class NotifyPushEndpoints(
    val websocket: String? = null,
)

/** What this server's copy of the Shopping List app can do (since server app 1.9.0). */
@Serializable
data class ShoppingListCaps(
    val version: String? = null,
    val features: List<String> = emptyList(),
    val itemImages: ItemImagesCaps? = null,
    /** Set while the server has an AI that can read a list from a photo. */
    val listScan: ListScanCaps? = null,
)

/** The server's limits for item photos (since server app 1.9.0). */
@Serializable
data class ItemImagesCaps(
    val maxUploadBytes: Long = DEFAULT_MAX_UPLOAD_BYTES,
    val maxSide: Int = 1280,
    val thumbSide: Int = 160,
) {
    companion object {
        const val DEFAULT_MAX_UPLOAD_BYTES = 10L * 1024 * 1024
    }
}

/** The server's limits for a photo of a list. */
@Serializable
data class ListScanCaps(
    val maxUploadBytes: Long = ItemImagesCaps.DEFAULT_MAX_UPLOAD_BYTES,
    val maxSide: Int = 1600,
)

/** A photo of a list being read: [lines] is what was on it, once [status] is [DONE]. */
@Serializable
data class ScanDto(
    val id: Long,
    val status: String,
    val lines: List<String> = emptyList(),
) {
    companion object {
        const val DONE = "done"
        const val FAILED = "failed"
    }
}

/** Whether the server keeps each user's list order (server app 1.10.0 and later). */
fun CapabilitiesBlock.supportsListOrder(): Boolean = shoppingList?.features?.contains("list-order") == true

/** Whether the server can keep a photo on an item (server app 1.9.0 and later). */
fun CapabilitiesBlock.supportsItemImages(): Boolean = shoppingList?.features?.contains("item-images") == true

/** Whether the server turns invite codes into share links (server app 1.10.0 and later). */
fun CapabilitiesBlock.supportsInviteCodes(): Boolean = shoppingList?.features?.contains("invite-codes") == true

/** Whether the server keeps who added and ticked items, guests' names too (server app 1.10.0 and later). */
fun CapabilitiesBlock.supportsGuestNames(): Boolean = shoppingList?.features?.contains("guest-names") == true

/** Whether a list can have a default area for items no keyword places (server app 1.12.0 and later). */
fun CapabilitiesBlock.supportsDefaultArea(): Boolean = shoppingList?.features?.contains("default-area") == true

/** Whether the server can copy an item to another list (#29). */
fun CapabilitiesBlock.supportsCopyItem(): Boolean = shoppingList?.features?.contains("copy-item") == true
