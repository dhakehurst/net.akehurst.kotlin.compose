package net.akehurst.kotlin.compose.layout.graph

/** A point in a graph layout, in dp (or in pixels inside the view, where the layout is scaled for drawing). */
data class GraphPoint(val x: Double, val y: Double) {
    /** This point moved by [other]. */
    operator fun plus(other: GraphPoint): GraphPoint = GraphPoint(x + other.x, y + other.y)

    /** This point moved back by [other]. */
    operator fun minus(other: GraphPoint): GraphPoint = GraphPoint(x - other.x, y - other.y)

    companion object {
        /** The origin, (0, 0). */
        val ZERO = GraphPoint(0.0, 0.0)
    }
}

/** The width and height of something in a graph layout, in dp (or in pixels inside the view). */
data class GraphSize(val width: Double, val height: Double)

/** The point with x and y swapped (for layouts computed top-down and turned to left-right). */
internal fun GraphPoint.transposed(): GraphPoint = GraphPoint(y, x)

/** The size with width and height swapped. */
internal fun GraphSize.transposed(): GraphSize = GraphSize(height, width)
