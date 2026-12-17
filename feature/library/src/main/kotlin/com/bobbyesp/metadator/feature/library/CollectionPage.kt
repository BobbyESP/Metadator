/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.library

import com.bobbyesp.metadator.core.model.TrackCollection

internal sealed interface CollectionPage {
    data object Loading : CollectionPage

    /**
     * The library loaded and holds no collection with the page's key, for instance after an edit.
     */
    data object Missing : CollectionPage

    data class Ready(val collection: TrackCollection) : CollectionPage
}

internal fun collectionPage(
    loading: Boolean,
    collections: List<TrackCollection>,
    key: String,
): CollectionPage {
    if (loading) return CollectionPage.Loading
    val collection = collections.firstOrNull { it.key == key } ?: return CollectionPage.Missing
    return CollectionPage.Ready(collection)
}
