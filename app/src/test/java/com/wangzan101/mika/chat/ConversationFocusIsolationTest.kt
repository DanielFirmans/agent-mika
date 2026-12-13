package com.wangzan101.mika.chat

import com.wangzan101.mika.core.agent.Turn
import com.wangzan101.mika.settings.FocusProfileStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ConversationFocusIsolationTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun stampsActiveFocusIsolatesListingMovesWithoutDuplicationAndDeletesCleanly() {
        var activeProfile = FocusProfileStore.DEFAULT_WORK_ID
        val dir = File(tmp.root, "conversations")
        val s1 = ConversationStore(dir).apply { bindActiveFocusProvider { activeProfile } }

        // Save one conversation under Work and one under Private
        val workChat = "chat-work-1"
        s1.append(workChat, Turn("Work task", "Done", "succeeded", atMs = 1_000L))

        activeProfile = FocusProfileStore.DEFAULT_PRIVATE_ID
        val privateChat = "chat-private-1"
        s1.append(privateChat, Turn("Private note", "Noted", "succeeded", atMs = 2_000L))

        // Reload fresh ConversationStore to verify .focus persistence on disk
        val s2 = ConversationStore(dir)
        val all = s2.list(includeArchived = true)
        assertEquals(2, all.size)

        val workFiltered = all.filter { matchesFocusProfile(it.focusProfileId, FocusProfileStore.DEFAULT_WORK_ID) }
        val privateFiltered = all.filter { matchesFocusProfile(it.focusProfileId, FocusProfileStore.DEFAULT_PRIVATE_ID) }
        assertEquals(listOf(workChat), workFiltered.map { it.id })
        assertEquals(listOf(privateChat), privateFiltered.map { it.id })

        // Move chat-work-1 from Work to Private without duplicating it
        assertTrue(s2.setFocusProfile(workChat, FocusProfileStore.DEFAULT_PRIVATE_ID))
        val afterMove = s2.list(includeArchived = true)
        assertEquals(2, afterMove.size)
        assertTrue(afterMove.none { matchesFocusProfile(it.focusProfileId, FocusProfileStore.DEFAULT_WORK_ID) })
        assertEquals(
            setOf(workChat, privateChat),
            afterMove.filter { matchesFocusProfile(it.focusProfileId, FocusProfileStore.DEFAULT_PRIVATE_ID) }.map { it.id }.toSet(),
        )

        // Legacy unstamped (null) conversation maps cleanly to DEFAULT_WORK_ID
        assertNull(s2.focusProfileId("non-existent"))
        assertTrue(matchesFocusProfile(null, FocusProfileStore.DEFAULT_WORK_ID))
        assertFalse(matchesFocusProfile(null, FocusProfileStore.DEFAULT_PRIVATE_ID))

        // Deleting a conversation removes its .focus sidecar file
        assertTrue(File(dir, "$workChat.focus").isFile)
        s2.delete(workChat)
        assertFalse(File(dir, "$workChat.focus").exists())
    }
}
