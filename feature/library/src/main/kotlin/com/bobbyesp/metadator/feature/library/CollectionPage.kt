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

internal fun collectionPage(collection: TrackCollection?): CollectionPage =
    collection?.let(CollectionPage::Ready) ?: CollectionPage.Missing
