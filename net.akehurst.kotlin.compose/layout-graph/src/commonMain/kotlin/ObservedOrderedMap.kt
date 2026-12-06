package net.akehurst.kotlin.compose.layout.graph

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.snapshots.Snapshot

/**
 * A map that keeps the order in which keys were added (like `mutableMapOf()`) and that Compose observes:
 * reading it in a composition, a `derivedStateOf` or a `snapshotFlow` reads a snapshot state, and every change
 * (through the map, its views, their iterators or entries) writes that state. A change reads nothing, and
 * equals, hashCode and toString are not observed.
 *
 * Unlike `mutableStateMapOf()`, whose iteration order depends on the keys' hashes, the order stays the order of
 * insertion, so a graph is laid out the same way however it is stored. The entries themselves are not held in
 * snapshots: a change is seen at once by every thread, so change it on the UI thread.
 */
internal class ObservedOrderedMap<K, V>(initial: Map<out K, V> = emptyMap()) : MutableMap<K, V> {
    private val map = LinkedHashMap<K, V>(initial)
    private val version = mutableIntStateOf(0)

    private fun read() {
        version.intValue
    }

    private fun changed() {
        // The increment reads the version too. Not observed, or a composition that builds a graph would depend on
        // what it writes, and run again for ever.
        Snapshot.withoutReadObservation { version.intValue++ }
    }

    override val size: Int get() = map.size.also { read() }
    override fun isEmpty(): Boolean = map.isEmpty().also { read() }
    override fun containsKey(key: K): Boolean = map.containsKey(key).also { read() }
    override fun containsValue(value: V): Boolean = map.containsValue(value).also { read() }
    override fun get(key: K): V? = map[key].also { read() }

    override fun put(key: K, value: V): V? = map.put(key, value).also { changed() }
    override fun remove(key: K): V? {
        val had = map.containsKey(key)
        return map.remove(key).also { if (had) changed() }
    }

    override fun putAll(from: Map<out K, V>) {
        if (from.isEmpty()) return
        map.putAll(from)
        changed()
    }

    override fun clear() {
        if (map.isEmpty()) return
        map.clear()
        changed()
    }

    override val keys: MutableSet<K> = object : AbstractMutableSet<K>() {
        override val size: Int get() = this@ObservedOrderedMap.size
        override fun contains(element: K): Boolean = containsKey(element)
        override fun iterator(): MutableIterator<K> = observed(map.keys.iterator())
        override fun add(element: K): Boolean = throw UnsupportedOperationException("Add to the map, not to its keys")
    }

    override val values: MutableCollection<V> = object : AbstractMutableCollection<V>() {
        override val size: Int get() = this@ObservedOrderedMap.size
        override fun iterator(): MutableIterator<V> = observed(map.values.iterator())
        override fun add(element: V): Boolean = throw UnsupportedOperationException("Add to the map, not to its values")
    }

    override val entries: MutableSet<MutableMap.MutableEntry<K, V>> = object : AbstractMutableSet<MutableMap.MutableEntry<K, V>>() {
        override val size: Int get() = this@ObservedOrderedMap.size
        override fun iterator(): MutableIterator<MutableMap.MutableEntry<K, V>> {
            val inner = observed(map.entries.iterator())
            return object : MutableIterator<MutableMap.MutableEntry<K, V>> {
                override fun hasNext(): Boolean = inner.hasNext()
                override fun next(): MutableMap.MutableEntry<K, V> = ObservedEntry(inner.next())
                override fun remove() = inner.remove()
            }
        }

        override fun add(element: MutableMap.MutableEntry<K, V>): Boolean =
            throw UnsupportedOperationException("Add to the map, not to its entries")
    }

    private fun <E> observed(inner: MutableIterator<E>): MutableIterator<E> {
        read()
        return object : MutableIterator<E> {
            override fun hasNext(): Boolean = inner.hasNext()
            override fun next(): E = inner.next()
            override fun remove() {
                inner.remove()
                changed()
            }
        }
    }

    private inner class ObservedEntry(private val inner: MutableMap.MutableEntry<K, V>) : MutableMap.MutableEntry<K, V> {
        override val key: K get() = inner.key
        override val value: V get() = inner.value
        override fun setValue(newValue: V): V = inner.setValue(newValue).also { changed() }
        override fun equals(other: Any?): Boolean = other is Map.Entry<*, *> && other.key == key && other.value == value
        override fun hashCode(): Int = key.hashCode() xor value.hashCode()
        override fun toString(): String = "$key=$value"
    }

    // Not observed, like GraphLayoutCompoundGraph.equals: Compose compares composable parameters with equals.
    override fun equals(other: Any?): Boolean {
        if (other === this) return true
        if (other !is Map<*, *>) return false
        return Snapshot.withoutReadObservation { map == other }
    }

    override fun hashCode(): Int = map.hashCode()
    override fun toString(): String = map.toString()
}
