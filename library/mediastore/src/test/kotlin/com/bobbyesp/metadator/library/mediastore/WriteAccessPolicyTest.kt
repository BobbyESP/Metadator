/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.library.mediastore

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WriteAccessPolicyTest {
    private fun canWrite(
        sdk: Int,
        isMediaStore: Boolean = true,
        hasWriteGrant: Boolean = false,
        hasRefusalPrompt: Boolean = false,
        hasStoragePermission: Boolean = false,
    ) =
        WriteAccessPolicy.canWriteWithoutAsking(
            sdk,
            isMediaStore,
            hasWriteGrant,
            hasRefusalPrompt,
            hasStoragePermission,
        )

    @Test
    fun `android 10 shows the prompt a refused write left`() {
        assertTrue(canWrite(ANDROID_10))
        assertFalse(canWrite(ANDROID_10, hasRefusalPrompt = true))
        assertEquals(WritePrompt.RefusalPrompt, WriteAccessPolicy.promptFor(ANDROID_10, true))
    }

    @Test
    fun `a granted file needs nothing on any version`() {
        listOf(ANDROID_9, ANDROID_10, ANDROID_11).forEach { sdk ->
            assertTrue(canWrite(sdk, hasWriteGrant = true, hasRefusalPrompt = true))
            assertTrue(canWrite(sdk, isMediaStore = false, hasWriteGrant = true))
        }
    }

    @Test
    fun `android 11 asks before writing`() {
        assertFalse(canWrite(ANDROID_11))
        assertEquals(WritePrompt.WriteRequest, WriteAccessPolicy.promptFor(ANDROID_11, true))
    }

    @Test
    fun `android 9 asks for the storage permission once`() {
        assertFalse(canWrite(ANDROID_9))
        assertTrue(canWrite(ANDROID_9, hasStoragePermission = true))
        assertEquals(WritePrompt.StoragePermission, WriteAccessPolicy.promptFor(ANDROID_9, true))
    }

    @Test
    fun `a document shared read-only cannot be asked for`() {
        listOf(ANDROID_9, ANDROID_10, ANDROID_11).forEach { sdk ->
            assertFalse(canWrite(sdk, isMediaStore = false, hasStoragePermission = true))
            assertEquals(WritePrompt.None, WriteAccessPolicy.promptFor(sdk, allMediaStore = false))
        }
    }

    private companion object {
        const val ANDROID_9 = 28
        const val ANDROID_10 = 29
        const val ANDROID_11 = 30
    }
}
