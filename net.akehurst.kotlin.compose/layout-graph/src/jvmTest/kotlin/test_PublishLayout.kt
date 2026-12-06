package net.akehurst.kotlin.compose.layout.graph

import androidx.compose.runtime.mutableStateOf
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * An outdated layout result must not be stored over a newer one. Otherwise the view waits for a layout of its
 * current inputs that never comes (seen as Compose UI tests timing out while the view is still laying out).
 */
class test_PublishLayout {

    @Test
    fun stores_the_result_of_the_newest_layout() {
        val newest = mutableStateOf<String?>("a")
        val computed = mutableStateOf<String?>(null)
        assertTrue(publishLayout(newest, "a") { computed.value = "a" })
        assertEquals("a", computed.value)
    }

    @Test
    fun does_not_store_a_result_once_a_newer_layout_has_started() {
        val newest = mutableStateOf<String?>("b")
        val computed = mutableStateOf<String?>(null)
        assertFalse(publishLayout(newest, "a") { computed.value = "a" })
        assertEquals(null, computed.value)
    }

    @Test
    fun does_not_store_a_result_over_one_stored_meanwhile_by_a_newer_layout() {
        val newest = mutableStateOf<String?>("a")
        val computed = mutableStateOf<String?>(null)
        val published = publishLayout(newest, "a") {
            // Layout "b" starts and stores its result on another thread while "a" is storing its own.
            thread {
                newest.value = "b"
                computed.value = "b"
            }.join()
            computed.value = "a"
        }
        assertFalse(published)
        assertEquals("b", computed.value)
        assertEquals("b", newest.value)
    }
}
