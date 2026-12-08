package com.barnabas.absorb.wear.api

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * When each book's cover last changed, as the phone reports it. Cover
 * addresses carry it so the image cache can't keep showing a cover from
 * before a change, and kept copies older than it are fetched again.
 */
object CoverVersions {
    private val _versions = MutableStateFlow<Map<String, Long>>(emptyMap())
    val versions: StateFlow<Map<String, Long>> = _versions.asStateFlow()

    fun of(itemId: String): Long = _versions.value[itemId] ?: 0L

    fun note(itemId: String?, version: Long) {
        if (itemId.isNullOrEmpty() || version <= 0L) return
        val now = _versions.value
        if ((now[itemId] ?: 0L) >= version) return
        _versions.value = now + (itemId to version)
    }
}
