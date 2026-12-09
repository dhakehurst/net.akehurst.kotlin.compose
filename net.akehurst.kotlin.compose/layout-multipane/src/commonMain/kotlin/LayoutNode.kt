package net.akehurst.kotlin.compose.layout.multipane

import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Rect
import net.akehurst.kotlin.compose.components.SplitOrientation
import net.akehurst.kotlinx.utils.UniqueIdentityGenerator

/**
 * Represents a single content pane in the layout.
 * @param id Unique identifier for the pane.
 * @param title The title displayed in the pane's header.
 * @param update Called by [LayoutNode.updateAll], for the caller to refresh the pane. The layout never calls it itself.
 * @param content The Composable content to display inside the pane.
 */
class Pane(
    val id: String = LayoutNode.idGenerator.generate("pane"),
    val title: String,
    val update: () -> Unit = {},
    val content: @Composable () -> Unit
) {
    /**
     * Where the pane's tab was last drawn, in window coordinates; null until drawn. Set by [MultiPaneLayout], used to
     * find drop targets.
     */
    var tabBounds: RectInWindow? = null

    /**
     * Where the pane's content was last drawn, in window coordinates; null until drawn. Set by [MultiPaneLayout], used
     * to find drop targets.
     */
    var contentBounds: RectInWindow? = null

    /** A readable description of the pane, starting with [indent], for debugging. */
    fun asString(indent: String): String = """
        |${indent}pane ($id, $title) [$tabBounds, $contentBounds]
    """.trimMargin()

    // content must not be part of the identity: TODO: should title be part of it?
    override fun hashCode(): Int = id.hashCode()
    override fun equals(other: Any?): Boolean = when (other) {
        !is Pane -> false
        else -> id == other.id
    }

    override fun toString(): String = "Pane($id, $title) [$tabBounds, $contentBounds] "
}

/**
 * A node in the layout tree: [Empty] (only as the whole tree), a [Split] of other nodes, or a [Tabbed] set of panes.
 */
sealed class LayoutNode {

    companion object {
        /**
         * Generates the ids of new nodes and panes that are not given an id.
         * Tests can set a fresh generator so the ids don't depend on which tests ran before.
         */
        var idGenerator: UniqueIdentityGenerator = UniqueIdentityGenerator.GLOBAL
    }
    /**
     * only the root should ever be empty, otherwise layout nodes are collapsed away
     */
    object Empty : LayoutNode() {
        override val id: String = "<EMPTY>"

        override fun insertPaneIntoLayoutIterate(
            newPane: Pane,
            dropTarget: DropTarget
        ): LayoutNode {
            return LayoutNode.Tabbed(
                children = listOf(newPane)
            )
        }

        override fun insertPane(
            newPane: Pane,
            dropTarget: DropTarget
        ): LayoutNode {
            return LayoutNode.Tabbed(
                children = listOf(newPane)
            )
        }

        override fun updateAll() {}

        override fun hashCode(): Int = 1
        override fun equals(other: Any?): Boolean = other is Empty
        override fun toString(): String = "Empty"
        override fun asString(indent: String): String = "${indent}empty"
    }

    /**
     * Represents a division in the layout, containing multiple child nodes.
     * @param id Unique identifier for the split.
     * @param orientation The orientation of the split (Horizontal for Row, Vertical for Column).
     * @param children The list of child LayoutNodes within this split.
     * @param weights The proportional sizes of the children. Must match the size of `children`.
     */
    data class Split(
        override val id: String = LayoutNode.idGenerator.generate("split"),
        val orientation: SplitOrientation,
        val children: List<LayoutNode>,
        val weights: List<Float>
    ) : LayoutNode() {
        init {
            require(children.size == weights.size) {
                "Number of children (${children.size}) must match number of weights (${weights.size})"
            }
            require(weights.all { it >= 0f }) { "Weights must be non-negative" }
            require(weights.sum() > 0f) { "Total weight must be greater than 0" }
        }

        override fun insertPaneIntoLayoutIterate(newPane: Pane, dropTarget: DropTarget): LayoutNode {
            // copy to new layout
            val newChildren = mutableListOf<LayoutNode>()
            val newWeights = mutableListOf<Float>()
            children.forEachIndexed { index, child ->
                newChildren.add(child.insertPaneIntoLayout(newPane, dropTarget))
                newWeights.add(weights[index])
            }
            val finalTotalWeight = newWeights.sum()
            val finalNormalizedWeights = if (finalTotalWeight > 0) newWeights.map { it / finalTotalWeight } else newWeights
            return copy(children = newChildren, weights = finalNormalizedWeights)
        }

        override fun insertPane(newPane: Pane, dropTarget: DropTarget) = when (dropTarget) {
            is DropTarget.Tabbed -> error("Should not happen $dropTarget")
            is DropTarget.Split -> insertPaneViaNewSplit(newPane, dropTarget)
            is DropTarget.Reorder -> insertPaneViaReorder(newPane, dropTarget)
        }

        internal fun insertPaneViaNewSplit(newPane: Pane, dropTarget: DropTarget.Split): Split {
            require(children.any { it.id == dropTarget.otherId }) { "Drop target ${dropTarget.otherId} is not a child of split $id" }
            val newChildren = mutableListOf<LayoutNode>()
            val newWeights = mutableListOf<Float>()
            val newTabbed = LayoutNode.Tabbed(children = listOf(newPane))
            children.forEachIndexed { index, child ->
                if (child.id == dropTarget.otherId) {
                    when (dropTarget.type) {
                        DropTarget.Split.Kind.LEFT -> {
                            newChildren.add(
                                LayoutNode.Split(
                                    orientation = SplitOrientation.Horizontal,
                                    children = listOf(newTabbed, child),
                                    weights = listOf(0.5f, 0.5f)
                                )
                            )
                            newWeights.add(weights[index])
                        }

                        DropTarget.Split.Kind.RIGHT -> {
                            newChildren.add(
                                LayoutNode.Split(
                                    orientation = SplitOrientation.Horizontal,
                                    children = listOf(child, newTabbed),
                                    weights = listOf(0.5f, 0.5f)
                                )
                            )
                            newWeights.add(weights[index])
                        }

                        DropTarget.Split.Kind.TOP -> {
                            newChildren.add(
                                LayoutNode.Split(
                                    orientation = SplitOrientation.Vertical,
                                    children = listOf(newTabbed, child),
                                    weights = listOf(0.5f, 0.5f)
                                )
                            )
                            newWeights.add(weights[index])
                        }

                        DropTarget.Split.Kind.BOTTOM -> {
                            newChildren.add(
                                LayoutNode.Split(
                                    orientation = SplitOrientation.Vertical,
                                    children = listOf(child, newTabbed),
                                    weights = listOf(0.5f, 0.5f)
                                )
                            )
                            newWeights.add(weights[index])
                        }
                    }
                } else {
                    newChildren.add(child)
                    newWeights.add(weights[index])
                }
            }
            // Re-normalize weights after insertion if a new pane was added
            val finalTotalWeight = newWeights.sum()
            val finalNormalizedWeights = if (finalTotalWeight > 0) newWeights.map { it / finalTotalWeight } else newWeights
            return copy(children = newChildren, weights = finalNormalizedWeights)
        }

        internal fun insertPaneViaReorder(newPane: Pane, dropTarget: DropTarget.Reorder): Split {
            require(children.any { it.id == dropTarget.otherId }) { "Drop target ${dropTarget.otherId} is not a child of split $id" }
            val newChildren = mutableListOf<LayoutNode>()
            val newWeights = mutableListOf<Float>()
            val newTabbed = LayoutNode.Tabbed(children = listOf(newPane))
            children.forEachIndexed { index, child ->
                if (child.id == dropTarget.otherId) {
                    when (dropTarget.type) {
                        DropTarget.Reorder.Kind.BEFORE -> {
                            newChildren.add(newTabbed)
                            newWeights.add(0.5f) // Assign a default weight for the new pane
                            newChildren.add(child)
                            newWeights.add(weights[index])
                        }

                        DropTarget.Reorder.Kind.AFTER -> {
                            newChildren.add(child)
                            newWeights.add(weights[index])
                            newChildren.add(newTabbed)
                            newWeights.add(0.5f) // Assign a default weight for the new pane
                        }
                    }
                } else {
                    newChildren.add(child)
                    newWeights.add(weights[index])
                }
            }
            // Re-normalize weights after insertion if a new pane was added
            val finalTotalWeight = newWeights.sum()
            val finalNormalizedWeights = if (finalTotalWeight > 0) newWeights.map { it / finalTotalWeight } else newWeights
            return copy(children = newChildren, weights = finalNormalizedWeights)
        }

        override fun updateAll() {
            children.forEach { it.updateAll() }
        }

        override fun asString(indent: String): String = """
            |${indent}split ${orientation} ($id) {
            |${children.joinToString("\n") { it.asString("$indent  ") }}
            |${indent}}
        """.trimMargin()
    }

    /** A set of panes shown as tabs, one at a time. */
    data class Tabbed(
        override val id: String = LayoutNode.idGenerator.generate("tabbed"),
        /** The panes, in tab order. */
        val children: List<Pane>,
        /** The index of the tab shown. */
        val selectedTabIndex: Int = 0
    ) : LayoutNode() {

        override fun insertPaneIntoLayoutIterate(newPane: Pane, dropTarget: DropTarget): LayoutNode = this

        override fun insertPane(newPane: Pane, dropTarget: DropTarget) = when (dropTarget) {
            is DropTarget.Tabbed -> insertPaneViaAddTab(newPane, dropTarget)
            is DropTarget.Split -> insertPaneViaNewSplit(newPane, dropTarget)
            is DropTarget.Reorder -> error("Cannot Reorder a pane into a tabbed container: $dropTarget")
        }

        internal fun insertPaneViaAddTab(newPane: Pane, dropTarget: DropTarget.Tabbed): Tabbed {
            if (null == dropTarget.otherId) {
                // no reference tab: BEFORE puts it first, AFTER puts it last
                val newChildren = when (dropTarget.type) {
                    DropTarget.Tabbed.Kind.BEFORE -> listOf(newPane) + children
                    DropTarget.Tabbed.Kind.AFTER -> children + newPane
                }
                return copy(children = newChildren, selectedTabIndex = newChildren.indexOf(newPane))
            }
            require(children.any { it.id == dropTarget.otherId }) { "Drop target ${dropTarget.otherId} is not a tab of $id" }
            val newChildren = mutableListOf<Pane>()
            children.forEachIndexed { index, child ->
                if (child.id == dropTarget.otherId) {
                    when (dropTarget.type) {
                        DropTarget.Tabbed.Kind.BEFORE -> {
                            newChildren.add(newPane)
                            newChildren.add(child)
                        }

                        DropTarget.Tabbed.Kind.AFTER -> {
                            newChildren.add(child)
                            newChildren.add(newPane)
                        }
                    }
                } else {
                    newChildren.add(child)
                }
            }
            // select the inserted tab
            return copy(children = newChildren, selectedTabIndex = newChildren.indexOf(newPane))
        }

        internal fun insertPaneViaNewSplit(newPane: Pane, dropTarget: DropTarget.Split): Split {
            val newTabbed = LayoutNode.Tabbed(children = listOf(newPane))
            return when (dropTarget.type) {
                DropTarget.Split.Kind.LEFT -> LayoutNode.Split(orientation = SplitOrientation.Horizontal, children = listOf(newTabbed, this), weights = listOf(0.5f, 0.5f))
                DropTarget.Split.Kind.RIGHT -> LayoutNode.Split(orientation = SplitOrientation.Horizontal, children = listOf(this, newTabbed), weights = listOf(0.5f, 0.5f))
                DropTarget.Split.Kind.TOP -> LayoutNode.Split(orientation = SplitOrientation.Vertical, children = listOf(newTabbed, this), weights = listOf(0.5f, 0.5f))
                DropTarget.Split.Kind.BOTTOM -> LayoutNode.Split(orientation = SplitOrientation.Vertical, children = listOf(this, newTabbed), weights = listOf(0.5f, 0.5f))
            }
        }

        override fun updateAll() {
            children.forEach { it.update.invoke() }
        }

        override fun asString(indent: String): String = """
            |${indent}tabbed ($id) {
            |${children.joinToString("\n") { it.asString("$indent  ") }}
            |${indent}}
        """.trimMargin()
    }

    /**
     * Unique ID for each node
     */
    abstract val id: String

    /**
     * One step of [insertPaneIntoLayout]: a copy of this node with the pane inserted into its children, where the drop
     * target is below this node.
     */
    abstract fun insertPaneIntoLayoutIterate(newPane: Pane, dropTarget: DropTarget): LayoutNode

    /** A copy of this node with [newPane] inserted as [dropTarget] says, when this node is the drop target's node. */
    abstract fun insertPane(newPane: Pane, dropTarget: DropTarget): LayoutNode

    /** Calls [Pane.update] of every pane in this tree. */
    abstract fun updateAll()

    abstract override fun hashCode(): Int
    abstract override fun equals(other: Any?): Boolean
    abstract override fun toString(): String

    /** A readable description of this tree, starting with [indent], for debugging. */
    abstract fun asString(indent: String = ""): String

    /** Calls [action] for every pane in this tree, in order. */
    fun forEachPane(action: (Pane) -> Unit) {
        when (this) {
            is Empty -> {}
            is Tabbed -> children.forEach(action)
            is Split -> children.forEach { it.forEachPane(action) }
        }
    }

    /**
     * Checks whether a node (Split or Tabbed) or pane with the given [nodeId] exists in this tree.
     */
    fun containsNodeId(nodeId: String): Boolean {
        if (this.id == nodeId) return true
        return when (this) {
            is Empty -> false
            is Tabbed -> children.any { it.id == nodeId }
            is Split -> children.any { it.containsNodeId(nodeId) }
        }
    }

    /**
     * Calls [transform] for each pane in this tree, in order, with the split and tabbed node that hold it
     * ([parentSplit] at the top), and returns the first non-null result, or null.
     */
    fun <R> firstPaneOfOrNull(parentSplit: Split? = null, transform: (Split?, Tabbed, pane: Pane) -> R?): R? {
        return when (this) {
            is LayoutNode.Empty -> null
            is Tabbed -> this.children.firstNotNullOfOrNull { transform(parentSplit, this, it) }
            is Split -> this.children.firstNotNullOfOrNull { it.firstPaneOfOrNull(this, transform) }
        }
    }

    /**
     * Recursively inserts a new pane into the layout tree based on the drop target.
     *
     * @param newPane The pane to insert.
     * @param dropTarget The calculated DropTarget.
     * @return A new LayoutNode tree with the pane inserted.
     */
    fun insertPaneIntoLayout(newPane: Pane, dropTarget: DropTarget): LayoutNode {
        return when {
            this.id == dropTarget.targetNodeId -> this.insertPane(newPane, dropTarget)
            else -> insertPaneIntoLayoutIterate(newPane, dropTarget)
        }
    }

    /** The first pane that matches [predicate], or null. */
    fun findPaneOrNull(predicate: (Pane) -> Boolean): Pane? = this.firstPaneOfOrNull { split, tabbed, pane ->
        if (predicate.invoke(pane)) pane else null
    }

    /** The first tabbed node with panes that matches [predicate], or null; tabbed nodes are tested in pane order. */
    fun findTabbedOrNull(predicate: (LayoutNode.Tabbed) -> Boolean): LayoutNode.Tabbed? = this.firstPaneOfOrNull { split, tabbed, pane ->
        if (predicate.invoke(tabbed)) tabbed else null
    }

    /**
     * A copy of this tree with [newPane] added as the last tab of its first tabbed node (or as the only pane of an
     * empty tree).
     */
    fun including(newPane: Pane): LayoutNode {
        return if (this is LayoutNode.Empty) {
            LayoutNode.Tabbed(children = listOf(newPane))
        } else {
            // adds the pane as the last tab of the first tabbed container
            val firstTabbed = this.findTabbedOrNull { true } ?: error("There should be something found!")
            val dropTarget = DropTarget.Tabbed(
                rect = RectInWindow(Rect.Zero),
                type = DropTarget.Tabbed.Kind.AFTER,
                targetNodeId = firstTabbed.id,
                otherId = firstTabbed.children.last().id,
            )
            insertPaneIntoLayout(newPane, dropTarget)
        }
    }
}

