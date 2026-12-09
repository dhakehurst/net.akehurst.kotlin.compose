/**
 * Copyright (C) 2025 Dr. David H. Akehurst (http://dr.david.h.akehurst.net)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *         http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

@file:OptIn(ExperimentalCoroutinesApi::class)

package net.akehurst.kotlin.compose.components.flowHolder

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlin.collections.plus
import kotlin.coroutines.EmptyCoroutineContext

/** A holder of values that reports each change of a value held in it, at any depth, as a [CompositeEvent]. */
interface MutableStateFlowHolderComposite {
    /**
     * Flow of [CompositeEvent]s: the path to each value that changed, and the value.
     * When collected, it first emits the current values, then each change.
     */
    val contentFlow: Flow<CompositeEvent>

    /**
     * Like [contentFlow], but without the events for the values that are current
     * when this property is read. Used by [OnUpdatedStart.CHANGES_ONLY].
     *
     * The default can't tell current values from changes, so it returns [contentFlow].
     * Override it to skip the current values.
     */
    val changesFlow: Flow<CompositeEvent> get() = contentFlow
}

/**
 * What `onUpdated` reports when it starts.
 */
enum class OnUpdatedStart {
    /** First report the current values, then each later change. */
    CURRENT_VALUES_FIRST,

    /** Report only the changes made after `onUpdated` is called. */
    CHANGES_ONLY,
}

private fun MutableStateFlowHolderComposite.flowFor(start: OnUpdatedStart) = when (start) {
    OnUpdatedStart.CURRENT_VALUES_FIRST -> contentFlow
    OnUpdatedStart.CHANGES_ONLY -> changesFlow
}

/** A change reported by a [MutableStateFlowHolderComposite]. */
data class CompositeEvent(
    /**
     * Where the value is: list indices and map keys from the outer holder inwards. Empty for the value of a
     * [MutableStateFlowHolder] itself.
     */
    val path: List<Any>,
    /** The new value. */
    val value: Any? = null,
)

/** A [MutableStateFlowHolder] holding [initialValue]. */
fun <T : Any?> mutableStateFlowHolderOf(initialValue: T) = MutableStateFlowHolder(initialValue)

/** Holds one value as a `StateFlow`. When the value is itself a holder, changes inside it are reported too. */
class MutableStateFlowHolder<T : Any?>(initialValue: T): MutableStateFlowHolderComposite {
    private val _mutableStateFlow = MutableStateFlow(initialValue)
    private var _listeners: MutableList<(T) -> Unit>? = null

    /** The value as a `StateFlow`. */
    val stateFlow = _mutableStateFlow.asStateFlow()

    /** The current value. */
    val value get() = _mutableStateFlow.value
    override val contentFlow get() = stateFlow.flatMapLatest { fel -> eventsFor(fel) }

    override val changesFlow: Flow<CompositeEvent>
        get() {
            // Read the current state now, so changes made before collection starts are still reported.
            val initial = stateFlow.value
            val initialChanges = (initial as? MutableStateFlowHolderComposite)?.changesFlow
            return stateFlow.withIndex().flatMapLatest { (idx, fel) ->
                when {
                    idx == 0 && fel is MutableStateFlowHolderComposite && fel === initial -> initialChanges!!
                    idx == 0 && fel !is MutableStateFlowHolderComposite && fel == initial -> emptyFlow()
                    else -> eventsFor(fel)
                }
            }
        }

    private fun eventsFor(fel: T): Flow<CompositeEvent> = when (fel) {
        is MutableStateFlowHolderComposite -> fel.contentFlow
        else -> flowOf(CompositeEvent(listOf(), fel))
    }

    /** Sets the value to the result of [provider], given the current value. */
    fun update(provider: (T) -> T) {
        _mutableStateFlow.update {
            provider.invoke(it)
        }
    }

    /** The value as Compose state. */
    @Composable
    fun collectAsState() = stateFlow.collectAsState()

    /**
     * Calls [action] for each update. [start] says whether the current values are reported first,
     * or only the changes made after this call.
     */
    fun onUpdated(scope: CoroutineScope, start: OnUpdatedStart = OnUpdatedStart.CHANGES_ONLY, action: suspend (CompositeEvent) -> Unit) {
        val flow = flowFor(start)
        scope.launch {
            flow.collect {
                action.invoke(it)
            }
        }
    }
}

/** A [MutableStateFlowHolderList] holding [initialValue]. */
fun <E : Any?> mutableStateFlowHolderListOf(initialValue: List<E>) = MutableStateFlowHolderList<E>(initialValue)

/**
 * Holds a list, each element in a holder of its own, and reports each change of an element with its index as the path.
 */
class MutableStateFlowHolderList<E : Any?>(initialValue: List<E>) : MutableStateFlowHolderComposite {

    private val _listFlow = mutableStateFlowHolderOf(initialValue.map {
        mutableStateFlowHolderOf(it)
    })

    /** The current elements. */
    val value get() = _listFlow.value.map { v -> v.value }

    /** The element holders as a `StateFlow`; it changes when elements are added or removed. */
    val listStateFlow = _listFlow.stateFlow
    override val contentFlow: Flow<CompositeEvent>
        get() = listStateFlow.flatMapLatest { list -> eventsFor(list.map { it.contentFlow }) }

    override val changesFlow: Flow<CompositeEvent>
        get() {
            // Read the current state now, so changes made before collection starts are still reported.
            val initial = listStateFlow.value
            val initialChanges = initial.map { it.changesFlow }
            return listStateFlow.withIndex().flatMapLatest { (idx, list) ->
                when {
                    idx == 0 && list === initial -> eventsFor(initialChanges)
                    else -> eventsFor(list.map { it.contentFlow })
                }
            }
        }

    private fun eventsFor(elementFlows: List<Flow<CompositeEvent>>): Flow<CompositeEvent> = when {
        elementFlows.isEmpty() -> emptyFlow()
        else -> elementFlows.mapIndexed { idx, f ->
            f.map { (ck, cv) -> CompositeEvent(listOf(idx) + ck, cv) }
        }.merge()
    }

    /**
     * Sets the element at [index] to the result of [provider], given the element (null at [index] == size, which
     * appends a new element). Fails for any other index.
     */
    fun update(index: Int, provider: (E?) -> E) {
        val size = _listFlow.value.size
        when {
            index < 0 -> error("Invalid index (< 0) for MutableStateFlowHolderList $index, size is ${size}")
            index < size -> {
                val mutableFlow = _listFlow.value[index]
                mutableFlow.update { v -> provider.invoke(v) }
            }

            index == size -> {
                val mutableFlow = mutableStateFlowHolderOf(provider.invoke(null))
                _listFlow.update { v -> v + mutableFlow }
            }

            else -> error("Invalid index (> size) for MutableStateFlowHolderList $index, size is ${size}")
        }
    }

    /**
     * Replace the whole content with the result of [provider].
     * Existing elements are updated in place, extra elements are appended,
     * and elements beyond the new size are removed.
     */
    fun updateAll(provider: (List<E>) -> List<E>) {
        val newValues = provider.invoke(value)
        newValues.forEachIndexed { idx, v ->
            update(idx) { v }
        }
        if (newValues.size < _listFlow.value.size) {
            _listFlow.update { v -> v.subList(0, newValues.size).toList() }
        }
    }

    /** Removes the element at [index]. Fails when there is none. */
    fun removeAt(index: Int) {
        val size = _listFlow.value.size
        if (index < 0 || index >= size) error("Invalid index for MutableStateFlowHolderList $index, size is ${size}")
        _listFlow.update { v -> v.filterIndexed { i, _ -> i != index } }
    }

    /** The element holders as Compose state. */
    @Composable
    fun collectAsState() = listStateFlow.collectAsState()

    /**
     * Calls [action] with the current list for each update. [start] says whether the current values
     * are reported first, or only the changes made after this call.
     */
    fun onUpdated(scope: CoroutineScope, start: OnUpdatedStart = OnUpdatedStart.CHANGES_ONLY, action: suspend (List<E>, CompositeEvent) -> Unit) {
        val flow = flowFor(start)
        scope.launch(EmptyCoroutineContext + CoroutineName("Element UpdateNotifier for MutableStateFlowHolderList ${this.hashCode()}")) {
            flow.collect { e ->
                    action.invoke(value,  e)
                }
        }
    }

}

/** A [MutableStateFlowHolderMap] holding [initialValue]. */
fun <K : Any, V> mutableStateFlowHolderMapOf(initialValue: Map<K, V>) = MutableStateFlowHolderMap<K, V>(initialValue)

/** Holds a map, each value in a holder of its own, and reports each change of a value with its key as the path. */
class MutableStateFlowHolderMap<K : Any, V>(initialValue: Map<K, V>) : MutableStateFlowHolderComposite {

    private val _mapStateFlow = mutableStateFlowHolderOf(initialValue.entries.associate { (k, v) ->
        Pair(k, mutableStateFlowHolderOf(v))
    })

    /** The current entries. */
    val value get() = _mapStateFlow.value.entries.associate { (k, v) -> Pair(k, v.value) }

    /** The value holders by key as a `StateFlow`; it changes when keys are added or removed. */
    val mapStateFlow = _mapStateFlow.stateFlow
    override val contentFlow: Flow<CompositeEvent>
        get() = mapStateFlow.flatMapLatest { map -> eventsFor(map.mapValues { (_, v) -> v.contentFlow }) }

    override val changesFlow: Flow<CompositeEvent>
        get() {
            // Read the current state now, so changes made before collection starts are still reported.
            val initial = mapStateFlow.value
            val initialChanges = initial.mapValues { (_, v) -> v.changesFlow }
            return mapStateFlow.withIndex().flatMapLatest { (idx, map) ->
                when {
                    idx == 0 && map === initial -> eventsFor(initialChanges)
                    else -> eventsFor(map.mapValues { (_, v) -> v.contentFlow })
                }
            }
        }

    private fun eventsFor(entryFlows: Map<K, Flow<CompositeEvent>>): Flow<CompositeEvent> = when {
        entryFlows.isEmpty() -> emptyFlow()
        else -> entryFlows.map { (k, f) ->
            f.map { (ck, cv) -> CompositeEvent(listOf(k) + ck, cv) }
        }.merge()
    }

    /** The holder of the value for [key], or null. */
    operator fun get(key: K) = _mapStateFlow.value[key]

    /**
     * Sets the value for [k] to the result of [provider], given the current value (null for a new key, which is
     * added).
     */
    fun update(k: K, provider: (V?) -> V) {
        var mutableFlow = _mapStateFlow.value[k]
        if (null == mutableFlow) {
            mutableFlow = mutableStateFlowHolderOf(provider.invoke(null))
            _mapStateFlow.update { v -> v + Pair(k, mutableFlow) }
        } else {
            mutableFlow.update { v -> provider.invoke(v) }
        }
    }

    /**
     * Replace the whole content with the result of [provider].
     * Existing entries are updated in place, new keys are added,
     * and keys not in the result are removed.
     */
    fun updateAll(provider: (Map<K, V>) -> Map<K, V>) {
        val newMap = provider.invoke(value)
        newMap.entries.forEach { (k, v) ->
            update(k) { v }
        }
        val removedKeys = _mapStateFlow.value.keys - newMap.keys
        if (removedKeys.isNotEmpty()) {
            _mapStateFlow.update { v -> v - removedKeys }
        }
    }

    /** Removes [key] and its value. */
    fun remove(key: K) {
        if (_mapStateFlow.value.containsKey(key)) {
            _mapStateFlow.update { v -> v - key }
        }
    }

    /** The value holders by key as Compose state. */
    @Composable
    fun collectAsState() = mapStateFlow.collectAsState()

    /**
     * Calls [action] with the current map for each update. [start] says whether the current values
     * are reported first, or only the changes made after this call.
     */
    fun onUpdated(scope: CoroutineScope, start: OnUpdatedStart = OnUpdatedStart.CHANGES_ONLY, action: suspend (Map<K, V>, CompositeEvent) -> Unit) {
        val flow = flowFor(start)
        scope.launch(EmptyCoroutineContext + CoroutineName("Element UpdateNotifier for MutableStateFlowHolderMap ${this.hashCode()}")) {
            flow.collect { e ->
                    action.invoke(value, e)
                }
        }
    }

}

/**
 * Merges the flows of several named parts into one flow of [CompositeEvent]s, with each part's name first in the path.
 */
fun mergeParts(vararg parts: Pair<Any, Flow<Any?>>): Flow<CompositeEvent> = parts.map { (k, f) ->
    f.map { v ->
        when (v) {
            is CompositeEvent -> CompositeEvent(listOf(k) + v.path, v.value)
            else -> CompositeEvent(listOf(k), v)
        }
    }
}.merge()