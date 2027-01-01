package dev.otherworld.shoppinglist.data.repo

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.otherworld.shoppinglist.domain.scan.Correction
import dev.otherworld.shoppinglist.domain.scan.ScanRow
import dev.otherworld.shoppinglist.domain.scan.learnCorrections
import dev.otherworld.shoppinglist.domain.text.SmartInput
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/**
 * What the user has put right in scanned lists, to offer when their writing is misread the same
 * way again. Kept on this phone and never sent anywhere.
 */
@Singleton
class ScanCorrections @Inject constructor(
    @ApplicationContext context: Context,
    private val json: Json,
    private val smartInput: SmartInput,
) {
    private val prefs = context.getSharedPreferences("scan_corrections", Context.MODE_PRIVATE)

    private val _all = MutableStateFlow(load())

    /** Newest first. */
    val all: StateFlow<List<Correction>> = _all.asStateFlow()

    /** Learns from [rows] having been put on a list. */
    fun learn(rows: List<ScanRow>) {
        val now = learnCorrections(_all.value, rows, smartInput)
        if (now == _all.value) return
        _all.value = now
        prefs.edit().putString(KEY, json.encodeToString(now)).apply()
    }

    fun clear() {
        _all.value = emptyList()
        prefs.edit().clear().apply()
    }

    private fun load(): List<Correction> =
        prefs.getString(KEY, null)?.let { runCatching { json.decodeFromString<List<Correction>>(it) }.getOrNull() }.orEmpty()

    private companion object {
        const val KEY = "corrections"
    }
}
