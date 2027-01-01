package dev.otherworld.shoppinglist.data.remote

import dev.otherworld.shoppinglist.data.remote.dto.CapabilitiesResponse
import dev.otherworld.shoppinglist.data.remote.dto.CurrentUserDto
import dev.otherworld.shoppinglist.data.remote.dto.CheckRequest
import dev.otherworld.shoppinglist.data.remote.dto.CopyAreasRequest
import dev.otherworld.shoppinglist.data.remote.dto.CreateAreaRequest
import dev.otherworld.shoppinglist.data.remote.dto.CreateItemRequest
import dev.otherworld.shoppinglist.data.remote.dto.CreateLinkRequest
import dev.otherworld.shoppinglist.data.remote.dto.CreateListRequest
import dev.otherworld.shoppinglist.data.remote.dto.CreateShareRequest
import dev.otherworld.shoppinglist.data.remote.dto.CreateTagRequest
import dev.otherworld.shoppinglist.data.remote.dto.ItemDto
import dev.otherworld.shoppinglist.data.remote.dto.ListDto
import dev.otherworld.shoppinglist.data.remote.dto.ListPreferencesRequest
import dev.otherworld.shoppinglist.data.remote.dto.MoveItemRequest
import dev.otherworld.shoppinglist.data.remote.dto.ReorderListsRequest
import dev.otherworld.shoppinglist.data.remote.dto.ReorderRequest
import dev.otherworld.shoppinglist.data.remote.dto.SettingsDto
import dev.otherworld.shoppinglist.data.remote.dto.ShareDto
import dev.otherworld.shoppinglist.data.remote.dto.ShareesResponse
import dev.otherworld.shoppinglist.data.remote.dto.ShopAreaDto
import dev.otherworld.shoppinglist.data.remote.dto.TagDto
import dev.otherworld.shoppinglist.data.remote.dto.UpdateAreaRequest
import dev.otherworld.shoppinglist.data.remote.dto.UpdateLinkRequest
import dev.otherworld.shoppinglist.data.remote.dto.UpdateListRequest
import dev.otherworld.shoppinglist.data.remote.dto.UpdateSettingsRequest
import dev.otherworld.shoppinglist.data.remote.dto.ScanDto
import dev.otherworld.shoppinglist.data.remote.dto.UpdateShareRequest
import dev.otherworld.shoppinglist.data.remote.dto.defaultAreaBody
import kotlinx.serialization.json.JsonObject
import okhttp3.MultipartBody
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.PATCH
import retrofit2.http.Part
import retrofit2.http.PUT
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * Retrofit interface for the Shopping List OCS API. Paths are relative to a placeholder base
 * URL; [OcsAuthInterceptor] rewrites the host to the connected server at request time.
 * Endpoints that return 204/empty bodies declare a [Unit] return type, which Retrofit's
 * built-in converter handles without invoking the JSON converter.
 */
interface OcsService {

    // ---- Lists ----

    @GET("ocs/v2.php/apps/shopping_list/api/v1/lists")
    suspend fun getLists(): OcsResponse<List<ListDto>>

    @POST("ocs/v2.php/apps/shopping_list/api/v1/lists")
    suspend fun createList(@Body body: CreateListRequest): OcsResponse<ListDto>

    @PUT("ocs/v2.php/apps/shopping_list/api/v1/lists/{id}")
    suspend fun updateList(@Path("id") id: Long, @Body body: UpdateListRequest): OcsResponse<ListDto>

    @DELETE("ocs/v2.php/apps/shopping_list/api/v1/lists/{id}")
    suspend fun deleteList(@Path("id") id: Long)

    /** The area a list's new items go to when no keyword places them (since server 1.12.0); see [defaultAreaBody]. */
    @PUT("ocs/v2.php/apps/shopping_list/api/v1/lists/{id}/default-area")
    suspend fun setDefaultArea(@Path("id") id: Long, @Body body: JsonObject): OcsResponse<ListDto>

    /** Per-user preference (since server 1.8.0), so pinning never changes the list for others. */
    @PATCH("ocs/v2.php/apps/shopping_list/api/v1/lists/{id}/preferences")
    suspend fun updateListPreferences(@Path("id") id: Long, @Body body: ListPreferencesRequest)

    /** This user's own order for one section of their lists (since server 1.10.0). */
    @POST("ocs/v2.php/apps/shopping_list/api/v1/lists/reorder")
    suspend fun reorderLists(@Body body: ReorderListsRequest)

    @GET("ocs/v2.php/apps/shopping_list/api/v1/settings")
    suspend fun getSettings(): OcsResponse<SettingsDto>

    @PATCH("ocs/v2.php/apps/shopping_list/api/v1/settings")
    suspend fun updateSettings(@Body body: UpdateSettingsRequest): OcsResponse<SettingsDto>

    // ---- Items ----

    @GET("ocs/v2.php/apps/shopping_list/api/v1/lists/{listId}/items")
    suspend fun getItems(@Path("listId") listId: Long): OcsResponse<List<ItemDto>>

    @POST("ocs/v2.php/apps/shopping_list/api/v1/lists/{listId}/items")
    suspend fun createItem(
        @Path("listId") listId: Long,
        @Body body: CreateItemRequest,
    ): OcsResponse<ItemDto>

    @PUT("ocs/v2.php/apps/shopping_list/api/v1/lists/{listId}/items/{id}")
    suspend fun updateItem(
        @Path("listId") listId: Long,
        @Path("id") id: Long,
        @Body body: JsonObject,
    ): OcsResponse<ItemDto>

    @PUT("ocs/v2.php/apps/shopping_list/api/v1/lists/{listId}/items/{id}/check")
    suspend fun checkItem(
        @Path("listId") listId: Long,
        @Path("id") id: Long,
        @Body body: CheckRequest,
    ): OcsResponse<ItemDto>

    @DELETE("ocs/v2.php/apps/shopping_list/api/v1/lists/{listId}/items/{id}")
    suspend fun deleteItem(@Path("listId") listId: Long, @Path("id") id: Long)

    @DELETE("ocs/v2.php/apps/shopping_list/api/v1/lists/{listId}/items/checked")
    suspend fun clearChecked(@Path("listId") listId: Long)

    @POST("ocs/v2.php/apps/shopping_list/api/v1/lists/{listId}/items/uncheck-all")
    suspend fun uncheckAll(@Path("listId") listId: Long)

    @POST("ocs/v2.php/apps/shopping_list/api/v1/lists/{listId}/items/reorder")
    suspend fun reorder(@Path("listId") listId: Long, @Body body: ReorderRequest)

    @POST("ocs/v2.php/apps/shopping_list/api/v1/lists/{listId}/items/{id}/move")
    suspend fun moveItem(
        @Path("listId") listId: Long,
        @Path("id") id: Long,
        @Body body: MoveItemRequest,
    )

    /** Puts a copy of the item on another list, which files it as a move does (#29). */
    @POST("ocs/v2.php/apps/shopping_list/api/v1/lists/{listId}/items/{id}/copy")
    suspend fun copyItem(
        @Path("listId") listId: Long,
        @Path("id") id: Long,
        @Body body: MoveItemRequest,
    )

    /** Attaches a photo, replacing any earlier one (since server 1.9.0); one file in "image". */
    @Multipart
    @POST("ocs/v2.php/apps/shopping_list/api/v1/lists/{listId}/items/{id}/image")
    suspend fun uploadItemImage(
        @Path("listId") listId: Long,
        @Path("id") id: Long,
        @Part image: MultipartBody.Part,
    ): OcsResponse<ItemDto>

    @DELETE("ocs/v2.php/apps/shopping_list/api/v1/lists/{listId}/items/{id}/image")
    suspend fun removeItemImage(
        @Path("listId") listId: Long,
        @Path("id") id: Long,
    ): OcsResponse<ItemDto>

    // ---- Shop areas ----

    @GET("ocs/v2.php/apps/shopping_list/api/v1/lists/{listId}/areas")
    suspend fun getAreas(@Path("listId") listId: Long): OcsResponse<List<ShopAreaDto>>

    @POST("ocs/v2.php/apps/shopping_list/api/v1/lists/{listId}/areas")
    suspend fun createArea(
        @Path("listId") listId: Long,
        @Body body: CreateAreaRequest,
    ): OcsResponse<ShopAreaDto>

    @PUT("ocs/v2.php/apps/shopping_list/api/v1/lists/{listId}/areas/{id}")
    suspend fun updateArea(
        @Path("listId") listId: Long,
        @Path("id") id: Long,
        @Body body: UpdateAreaRequest,
    ): OcsResponse<ShopAreaDto>

    @DELETE("ocs/v2.php/apps/shopping_list/api/v1/lists/{listId}/areas/{id}")
    suspend fun deleteArea(@Path("listId") listId: Long, @Path("id") id: Long)

    @POST("ocs/v2.php/apps/shopping_list/api/v1/lists/{listId}/areas/copy")
    suspend fun copyAreas(
        @Path("listId") listId: Long,
        @Body body: CopyAreasRequest,
    ): OcsResponse<List<ShopAreaDto>>

    @POST("ocs/v2.php/apps/shopping_list/api/v1/lists/{listId}/areas/apply-keywords")
    suspend fun applyKeywords(@Path("listId") listId: Long): OcsResponse<List<ShopAreaDto>>

    // ---- Shares ----

    @GET("ocs/v2.php/apps/shopping_list/api/v1/lists/{listId}/shares")
    suspend fun getShares(@Path("listId") listId: Long): OcsResponse<List<ShareDto>>

    @POST("ocs/v2.php/apps/shopping_list/api/v1/lists/{listId}/shares")
    suspend fun createShare(
        @Path("listId") listId: Long,
        @Body body: CreateShareRequest,
    ): OcsResponse<ShareDto>

    @PUT("ocs/v2.php/apps/shopping_list/api/v1/shares/{id}")
    suspend fun updateShare(@Path("id") id: Long, @Body body: UpdateShareRequest): OcsResponse<ShareDto>

    @DELETE("ocs/v2.php/apps/shopping_list/api/v1/shares/{id}")
    suspend fun deleteShare(@Path("id") id: Long)

    @POST("ocs/v2.php/apps/shopping_list/api/v1/lists/{listId}/shares/link")
    suspend fun createLink(
        @Path("listId") listId: Long,
        @Body body: CreateLinkRequest,
    ): OcsResponse<ShareDto>

    @PUT("ocs/v2.php/apps/shopping_list/api/v1/shares/{id}/link")
    suspend fun updateLink(@Path("id") id: Long, @Body body: UpdateLinkRequest): OcsResponse<ShareDto>

    @DELETE("ocs/v2.php/apps/shopping_list/api/v1/shares/{id}/link")
    suspend fun deleteLink(@Path("id") id: Long)

    /** Nextcloud's own user/group search for sharing, the one the web app's share dialog uses. */
    @GET("ocs/v2.php/apps/files_sharing/api/v1/sharees")
    suspend fun searchSharees(
        @Query("search") search: String,
        @Query("itemType") itemType: String = "file",
        @Query("perPage") perPage: Int = 10,
    ): OcsResponse<ShareesResponse>

    // ---- Reading a list from a photo (only when the capabilities have listScan) ----

    /** Sends a photo of a list to be read; one file in "image". */
    @Multipart
    @POST("ocs/v2.php/apps/shopping_list/api/v1/scans")
    suspend fun startScan(@Part image: MultipartBody.Part): OcsResponse<ScanDto>

    @GET("ocs/v2.php/apps/shopping_list/api/v1/scans/{id}")
    suspend fun getScan(@Path("id") id: Long): OcsResponse<ScanDto>

    @DELETE("ocs/v2.php/apps/shopping_list/api/v1/scans/{id}")
    suspend fun deleteScan(@Path("id") id: Long)

    // ---- Tags (global per-user; backend has no item-tag assignment endpoint) ----

    @GET("ocs/v2.php/apps/shopping_list/api/v1/tags")
    suspend fun getTags(): OcsResponse<List<TagDto>>

    @POST("ocs/v2.php/apps/shopping_list/api/v1/tags")
    suspend fun createTag(@Body body: CreateTagRequest): OcsResponse<TagDto>

    @DELETE("ocs/v2.php/apps/shopping_list/api/v1/tags/{id}")
    suspend fun deleteTag(@Path("id") id: Long)

    // ---- Server capabilities (for notify_push discovery) ----

    @GET("ocs/v2.php/cloud/capabilities")
    suspend fun capabilities(): OcsResponse<CapabilitiesResponse>

    @GET("ocs/v2.php/cloud/user")
    suspend fun currentUser(): OcsResponse<CurrentUserDto>
}
