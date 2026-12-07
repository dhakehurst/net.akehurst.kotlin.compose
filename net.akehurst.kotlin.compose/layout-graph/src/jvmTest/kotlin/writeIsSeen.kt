package net.akehurst.kotlin.compose.layout.graph

import androidx.compose.runtime.snapshots.Snapshot

/** Whether [write] changes a snapshot state object that [read] read, as Compose decides invalidation. */
internal fun writeIsSeen(read: () -> Unit, write: () -> Unit): Boolean {
    val reads = mutableSetOf<Any>()
    val snapshot = Snapshot.takeSnapshot(readObserver = { reads.add(it) })
    try {
        snapshot.enter(read)
    } finally {
        snapshot.dispose()
    }
    val applied = mutableSetOf<Any>()
    val handle = Snapshot.registerApplyObserver { changed, _ -> applied.addAll(changed) }
    try {
        write()
        Snapshot.sendApplyNotifications()
    } finally {
        handle.dispose()
    }
    return applied.any { it in reads }
}
