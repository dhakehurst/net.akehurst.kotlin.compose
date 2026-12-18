package net.akehurst.kotlin.compose.layout.graph.demo

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import net.akehurst.kotlin.compose.layout.graph.BorderPlacement
import net.akehurst.kotlin.compose.layout.graph.BorderSide
import net.akehurst.kotlin.compose.layout.graph.ChildLayoutAlgorithm
import net.akehurst.kotlin.compose.layout.graph.EdgeContentPosition
import net.akehurst.kotlin.compose.layout.graph.EdgeRouting
import net.akehurst.kotlin.compose.layout.graph.FlowSide
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutEdgeContent
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutEdgeSymbol
import net.akehurst.kotlin.compose.layout.graph.GraphLayoutEdgeText
import net.akehurst.kotlin.compose.layout.graph.LayerDirection
import net.akehurst.kotlin.compose.layout.graph.LocalLayerDirection
import net.akehurst.kotlin.compose.layout.graph.LocalNodePortReach
import net.akehurst.kotlin.compose.layout.graph.NodeOutline
import net.akehurst.kotlin.compose.layout.graph.PaddingHint
import net.akehurst.kotlin.compose.layout.graph.PortLabelPlacement
import net.akehurst.kotlin.compose.layout.graph.SugiyamaChildLayout
import net.akehurst.kotlin.compose.layout.graph.TessellateChildLayout
import net.akehurst.kotlin.compose.layout.graph.TreeChildLayout
import net.akehurst.kotlin.compose.layout.graph.TreeTrunkSide

object DemoScenarios {

    private val umlFill = Color.White
    private val umlStroke = Color.Black
    private val umlAccent = Color(0xFF1E88E5)
    private val umlPadding = 5.dp
    private const val compoundStateCornerRadiusDp = 12

    private fun edgeLabel(text: String, position: EdgeContentPosition = EdgeContentPosition.MIDDLE) =
        GraphLayoutEdgeText(position = position) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF222222),
                modifier = Modifier
                    .background(Color.White.copy(alpha = 0.6f))
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            )
        }

    private fun labelledEdge(text: String) = GraphLayoutEdgeContent(
        texts = listOf(edgeLabel(text))
    )

    private fun transitionEdge(text: String) = GraphLayoutEdgeContent(
        endSymbol = arrowHead(umlStroke),
        texts = listOf(edgeLabel(text))
    )

    private fun arrowHead(color: Color) = GraphLayoutEdgeSymbol(
        pathPoints = listOf(
            Offset(0f, 0f),
            Offset(-12f, 6f),
            Offset(-12f, -6f)
        ),
        isClosed = true,
        fillColor = color,
        strokeColor = color,
        strokeWidth = 1.5f
    )

    private fun openTriangleHead(color: Color) = GraphLayoutEdgeSymbol(
        pathPoints = listOf(
            Offset(0f, 0f),
            Offset(-14f, 7f),
            Offset(-14f, -7f)
        ),
        isClosed = true,
        fillColor = Color.White,
        strokeColor = color,
        strokeWidth = 1.5f
    )

    val flatChain = DemoScenario(
        id = "flat_chain",
        title = "Flat chain",
        nodes = listOf(
            DemoNode("A", content = { SimpleBox("A") }),
            DemoNode("B", content = { SimpleBox("B") }),
            DemoNode("C", content = { SimpleBox("C") }),
            DemoNode("D", content = { SimpleBox("D") }),
        ),
        edges = listOf(
            DemoEdge("e_flat_1", "A", "B"),
            DemoEdge("e_flat_2", "B", "C"),
            DemoEdge("e_flat_3", "C", "D")
        )
    )

    val singleContainerTwoNodes = DemoScenario(
        id = "single_container_two_nodes",
        title = "Single container two nodes",
        nodes = listOf(
            DemoNode("Container1", content = { children -> SimpleBoxContainer("Container1", 0.dp, children) }),
            DemoNode("InsideA", containerId = "Container1", content = { SimpleBox("InsideA") }),
            DemoNode("InsideB", containerId = "Container1", content = { SimpleBox("InsideB") }),
            DemoNode("Outside", content = { SimpleBox("Outside") }),
        ),
        edges = listOf(
            DemoEdge("e_single_1", "InsideA", "InsideB"),
            DemoEdge("e_single_2", "InsideB", "Outside")
        )
    )

    val singleContainerTwoNodesWithPadding = DemoScenario(
        id = "single_container_two_nodes_withPadding",
        title = "Single container two nodes with padding",
        nodes = listOf(
            DemoNode("Container1", paddingHint= PaddingHint(20.0,20.0,20.0,20.0), content = { children -> SimpleBoxContainer("Container1", 20.dp,children) }),
            DemoNode("InsideA", containerId = "Container1", content = { SimpleBox("InsideA") }),
            DemoNode("InsideB", containerId = "Container1", content = { SimpleBox("InsideB") }),
            DemoNode("Outside", content = { SimpleBox("Outside") }),
        ),
        edges = listOf(
            DemoEdge("e_single_1", "InsideA", "InsideB"),
            DemoEdge("e_single_2", "InsideB", "Outside")
        )
    )

    val siblingContainersCrossEdges = DemoScenario(
        id = "sibling_containers_cross_edges",
        title = "Sibling containers cross edges",
        nodes = listOf(
            DemoNode("ContainerL", content = { children -> SimpleBoxContainer("ContainerL", 5.dp,children) }),
            DemoNode("ContainerR", content = { children -> SimpleBoxContainer("ContainerR", 5.dp,children) }),
            DemoNode("L1", containerId = "ContainerL", content = { SimpleBox("L1") }),
            DemoNode("L2", containerId = "ContainerL", content = { SimpleBox("L2") }),
            DemoNode("R1", containerId = "ContainerR", content = { SimpleBox("R1") }),
            DemoNode("R2", containerId = "ContainerR", content = { SimpleBox("R2") }),
        ),
        edges = listOf(
            DemoEdge("e_sibling_1", "L1", "R1"),
            DemoEdge("e_sibling_2", "L2", "R2"),
            DemoEdge("e_sibling_3", "R1", "L2")
        )
    )

    val deepNesting = DemoScenario(
        id = "deep_nesting",
        title = "Deep nesting",
        nodes = listOf(
            DemoNode("RootContainer", content = { children -> SimpleBoxContainer("RootContainer", 5.dp,children) }),
            DemoNode("Level1", containerId = "RootContainer", content = { children -> SimpleBoxContainer("Level1", 5.dp,children) }),
            DemoNode("Level2", containerId = "Level1", content = { children -> SimpleBoxContainer("Level2", 5.dp,children) }),
            DemoNode("LeafA", containerId = "Level2", content = { SimpleBox("LeafA") }),
            DemoNode("LeafB", containerId = "Level2", content = { SimpleBox("LeafB") }),
            DemoNode("In Level1", containerId = "Level1", content = { SimpleBox("In Level1") }),
        ),
        edges = listOf(
            DemoEdge("e_deep_1", "LeafA", "LeafB"),
            DemoEdge("e_deep_2", "LeafB", "In Level1")
        )
    )

    val collapsedContainerExternalLinks = DemoScenario(
        id = "collapsed_container_external_links",
        title = "Collapsed container external links",
        nodes = listOf(
            DemoNode("Upstream", content = { SimpleBox("Upstream") }),
            DemoNode("CollapsedMid", defaultCollapsed = true, content = { children -> SimpleBoxContainer("CollapsedMid", 0.dp,children) }),
            DemoNode("InnerX", containerId = "CollapsedMid", content = { SimpleBox("InnerX") }),
            DemoNode("InnerY", containerId = "CollapsedMid", content = { SimpleBox("InnerY") }),
            DemoNode("Downstream", content = { SimpleBox("Downstream") }),
        ),
        edges = listOf(
            DemoEdge("e_collapsed_1", "Upstream", "InnerX"),
            DemoEdge("e_collapsed_2", "InnerX", "InnerY"),
            DemoEdge("e_collapsed_3", "InnerY", "Downstream")
        )
    )

    val mixedCollapsedExpandedSiblings = DemoScenario(
        id = "mixed_collapsed_expanded_siblings",
        title = "Mixed collapsed/expanded siblings",
        nodes = listOf(
            DemoNode("CollapsedSib", defaultCollapsed = true, content = { children -> SimpleBoxContainer("CollapsedSib", 5.dp,children) }),
            DemoNode("C1", containerId = "CollapsedSib", content = { SimpleBox("C1") }),
            DemoNode("C2", containerId = "CollapsedSib", content = { SimpleBox("C2") }),
            DemoNode("ExpandedSib", content = { children -> SimpleBoxContainer("ExpandedSib", 0.dp,children) }),
            DemoNode("Ex1", containerId = "ExpandedSib", content = { SimpleBox("Ex1") }),
            DemoNode("Ex2", containerId = "ExpandedSib", content = { SimpleBox("Ex2") }),
        ),
        edges = listOf(
            DemoEdge("e_mixed_1", "C2", "Ex1"),
            DemoEdge("e_mixed_2", "Ex1", "Ex2")
        )
    )

    val umlLikeInheritanceAssociation = DemoScenario(
        id = "uml_like_inheritance_association",
        title = "UML-like inheritance and association",
        nodes = listOf(
            DemoNode("Base", content = { Class("Base") }),
            DemoNode("DerivedA", content = { Class("DerivedA") }),
            DemoNode("DerivedB", content = { Class("DerivedB") }),
            DemoNode("Service", content = { Class("Service") })
        ),
        edges = listOf(
            DemoEdge("e_uml_1", "DerivedA", "Base", content = GraphLayoutEdgeContent(endSymbol = openTriangleHead(umlStroke))),
            DemoEdge("e_uml_2", "DerivedB", "Base", content = GraphLayoutEdgeContent(endSymbol = openTriangleHead(umlStroke))),
            DemoEdge("e_uml_3", "Service", "DerivedA", content = labelledEdge("uses")),
            DemoEdge("e_uml_4", "Service", "DerivedB", content = labelledEdge("uses"))
        )
    )

    val stateLikeRegions = DemoScenario(
        id = "state_like_regions",
        title = "State-like regions",
        nodes = listOf(
            DemoNode("StateMachine", childLayout = TessellateChildLayout, content = { children -> CompoundState("StateMachine", children) }),
            DemoNode("RegionA", containerId = "StateMachine", childLayout = SugiyamaChildLayout.DEFAULT, content = { children -> Region("RegionA", children) }),
            DemoNode("RegionB", containerId = "StateMachine", childLayout = SugiyamaChildLayout.DEFAULT, content = { children -> Region("RegionB", children) }),
            DemoNode("A1", containerId = "RegionA", content = { SimpleState("A1") }),
            DemoNode("A2", containerId = "RegionA", content = { SimpleState("A2") }),
            DemoNode("B1", containerId = "RegionB", content = { SimpleState("B1") }),
            DemoNode("B2", containerId = "RegionB", content = { SimpleState("B2") }),
        ),
        edges = listOf(
            DemoEdge("e_state_1", "A1", "A2", content = transitionEdge("next")),
            DemoEdge("e_state_2", "A2", "B1", content = transitionEdge("cross")),
            DemoEdge("e_state_3", "B1", "B2", content = transitionEdge("done"))
        )
    )

    val umlClassAssociationsGeneralisation = DemoScenario(
        id = "uml_class_associations_generalisation",
        title = "UML class: associations + generalisation",
        nodes = listOf(
            DemoNode("NamedElement", content = { Class("NamedElement") }),
            DemoNode("Person", content = { Class("Person") }),
            DemoNode("Company", content = { Class("Company") }),
            DemoNode("Project", content = { Class("Project") }),
            DemoNode("Address", content = { Class("Address") })
        ),
        edges = listOf(
            DemoEdge("e_cls_gen_person", "Person", "NamedElement", content = GraphLayoutEdgeContent(endSymbol = openTriangleHead(umlStroke))),
            DemoEdge("e_cls_gen_company", "Company", "NamedElement", content = GraphLayoutEdgeContent(endSymbol = openTriangleHead(umlStroke))),
            DemoEdge(
                "e_cls_assoc_works_on",
                "Person",
                "Project",
                content = GraphLayoutEdgeContent(
                    texts = listOf(
                        edgeLabel("1", position = EdgeContentPosition.START),
                        edgeLabel("worksOn", position = EdgeContentPosition.MIDDLE),
                        edgeLabel("*", position = EdgeContentPosition.END)
                    )
                )
            ),
            DemoEdge("e_cls_assoc_owns", "Company", "Project", content = labelledEdge("owns")),
            DemoEdge("e_cls_assoc_located_at", "Company", "Address", content = labelledEdge("locatedAt"))
        )
    )

    val umlStatechartNestedRegions = DemoScenario(
        id = "uml_statechart_nested_regions",
        title = "UML statechart with nested regions",
        nodes = listOf(
            DemoNode("Machine", childLayout = TessellateChildLayout, content = { children -> CompoundState("Machine", children) }),
            DemoNode(
                "ParallelA",
                containerId = "Machine",
                childLayout = TessellateChildLayout,
                content = { children -> Region("ParallelA", children) }),
            DemoNode("ParallelB", containerId = "Machine", childLayout = SugiyamaChildLayout.DEFAULT, content = { children -> Region("ParallelB", children) }),
            DemoNode(
                "SubRegionA1",
                containerId = "ParallelA",
                childLayout = SugiyamaChildLayout.DEFAULT,
                content = { children -> Region("SubRegionA1", children) }),
            DemoNode(
                "SubRegionA2",
                containerId = "ParallelA",
                childLayout = SugiyamaChildLayout.DEFAULT,
                content = { children -> Region("SubRegionA2", children) }),
            DemoNode("Idle", containerId = "SubRegionA1", content = { SimpleState("Idle") }),
            DemoNode("Active", containerId = "SubRegionA2", content = { SimpleState("Active") }),
            DemoNode("Wait", containerId = "ParallelB", content = { SimpleState("Wait") }),
            DemoNode("Done", containerId = "ParallelB", content = { SimpleState("Done") })
        ),
        edges = listOf(
            DemoEdge("e_state_nested_1", "Idle", "Active", content = transitionEdge("activate")),
            DemoEdge("e_state_nested_2", "Active", "Wait", content = transitionEdge("handoff")),
            DemoEdge("e_state_nested_3", "Wait", "Done", content = transitionEdge("complete")),
            DemoEdge("e_state_nested_4", "Done", "Idle", content = transitionEdge("reset"))
        )
    )

    val umlUseCaseDiagram = DemoScenario(
        id = "uml_use_case_diagram",
        title = "UML use case diagram",
        nodes = listOf(
            DemoNode("System", content = { children -> Component("System", children) }),
            DemoNode("User", content = { Actor("User") }),
            DemoNode("Admin", content = { Actor("Admin") }),
            DemoNode("Login", containerId = "System", content = { UseCase("Login") }),
            DemoNode("Browse", containerId = "System", content = { UseCase("Browse") }),
            DemoNode("ManageUsers", containerId = "System", content = { UseCase("ManageUsers") })
        ),
        edges = listOf(
            DemoEdge("e_uc_1", "User", "Login"),
            DemoEdge("e_uc_2", "User", "Browse"),
            DemoEdge("e_uc_3", "Admin", "Login"),
            DemoEdge("e_uc_4", "Admin", "ManageUsers"),
            DemoEdge("e_uc_5", "ManageUsers", "Login")
        )
    )

    val umlCompositeStructureDiagram = DemoScenario(
        id = "uml_composite_structure_diagram",
        title = "UML composite structure diagram",
        nodes = listOf(
            DemoNode(
                "Controller",
                ports = listOf(
                    DemoPort("InputPort") { Port("input") },
                    DemoPort("OutputPort") { Port("output") }
                ),
                content = { children -> Component("Controller", children) }
            ),
            DemoNode("Core", containerId = "Controller", content = { children -> Component("Core", children) }),
            DemoNode("Sensor", content = { children -> Component("Sensor", children) }),
            DemoNode("Actuator", content = { children -> Component("Actuator", children) })
        ),
        edges = listOf(
            DemoEdge("e_comp_1", "Sensor", "InputPort"),
            DemoEdge("e_comp_2", "InputPort", "Core"),
            DemoEdge("e_comp_3", "Core", "OutputPort"),
            DemoEdge("e_comp_4", "OutputPort", "Actuator")
        )
    )

    val umlDeploymentDiagram = DemoScenario(
        id = "uml_deployment_diagram",
        title = "UML deployment diagram",
        nodes = listOf(
            DemoNode("Cloud", content = { children -> DeploymentNode("Cloud", children) }),
            DemoNode("WebNode", containerId = "Cloud", content = { children -> DeploymentNode("WebNode", children) }),
            DemoNode("DbNode", containerId = "Cloud", content = { children -> DeploymentNode("DbNode", children) }),
            DemoNode("WebApp", containerId = "WebNode", content = { children -> Component("WebApp", children) }),
            DemoNode("Database", containerId = "DbNode", content = { children -> Component("Database", children) }),
            DemoNode("Client", content = { Actor("Client") })
        ),
        edges = listOf(
            DemoEdge("e_dep_1", "Client", "WebApp"),
            DemoEdge("e_dep_2", "WebApp", "Database"),
            DemoEdge("e_dep_3", "Database", "WebApp")
        )
    )

    val umlClassPackageCrossingRelations = DemoScenario(
        id = "uml_class_package_crossing_relations",
        title = "UML class/package crossing relations",
        nodes = listOf(
            DemoNode("PackageDomain", content = { children -> Package("Domain", children) }),
            DemoNode("PackageInfra", content = { children -> Package("Infra", children) }),
            DemoNode("Order", containerId = "PackageDomain", content = { Class("Order") }),
            DemoNode("Customer", containerId = "PackageDomain", content = { Class("Customer") }),
            DemoNode("OrderRepo", containerId = "PackageInfra", content = { Class("OrderRepo") }),
            DemoNode("EventBus", containerId = "PackageInfra", content = { Class("EventBus") }),
        ),
        edges = listOf(
            DemoEdge("e_pkg_1", "Order", "Customer"),
            DemoEdge("e_pkg_2", "Order", "OrderRepo"),
            DemoEdge("e_pkg_3", "OrderRepo", "EventBus"),
            DemoEdge("e_pkg_4", "EventBus", "Order")
        )
    )

    /**
     * Ports owned by a container and by a leaf node. In and cfg have fixed sides; the others are free.
     * cfg pulls Logger to the right inside Controller. status sits inside the border, fout outside.
     */
    val borderPlacedNodes = DemoScenario(
        id = "border_placed_nodes",
        title = "Ports (nodes on the border of their owner)",
        nodes = listOf(
            DemoNode(
                "Controller",
                ports = listOf(
                    DemoPort("In", side = BorderSide.LEFT) { Port("in") },
                    DemoPort("Out") { Port("out") },
                    DemoPort("Cfg", side = BorderSide.RIGHT) { Port("cfg") },
                    DemoPort("Status", placement = BorderPlacement.INSIDE) { Port("status") }
                ),
                content = { children -> Component("Controller", children) }
            ),
            DemoNode("Core", containerId = "Controller", content = { Block("Core") }),
            DemoNode("Parser", containerId = "Controller", content = { Block("Parser") }),
            DemoNode("Logger", containerId = "Controller", content = { Block("Logger") }),
            DemoNode("Sensor", content = { Block("Sensor") }),
            DemoNode("Config", content = { Block("Config") }),
            DemoNode(
                "Filter",
                ports = listOf(
                    DemoPort("fin") { Port("fin") },
                    DemoPort("fout", placement = BorderPlacement.OUTSIDE) { Port("fout") }
                ),
                content = { Block("Filter") }
            ),
            DemoNode("Actuator", content = { Block("Actuator") }),
            DemoNode("Monitor", content = { Block("Monitor") })
        ),
        edges = listOf(
            DemoEdge("e_bp_1", "Sensor", "In"),
            DemoEdge("e_bp_2", "In", "Parser"),
            DemoEdge("e_bp_3", "Parser", "Core"),
            DemoEdge("e_bp_4", "Core", "Out"),
            DemoEdge("e_bp_5", "Out", "fin"),
            DemoEdge("e_bp_6", "fout", "Actuator"),
            DemoEdge("e_bp_7", "Parser", "Logger"),
            DemoEdge("e_bp_8", "Config", "Cfg"),
            DemoEdge("e_bp_9", "Cfg", "Logger"),
            DemoEdge("e_bp_10", "Logger", "Status"),
            DemoEdge("e_bp_11", "Status", "Monitor")
        )
    )

    /**
     * Ports with ports of their own (SysML v2 nested ports): the complex port on Equation has Real and
     * Imaginary ports on its border, each connected separately.
     */
    val portsWithPorts = DemoScenario(
        id = "ports_with_ports",
        title = "Ports with ports",
        nodes = listOf(
            DemoNode(
                "Equation",
                ports = listOf(
                    DemoPort(
                        "Complex",
                        ports = listOf(
                            DemoPort("Real") { Port("re") },
                            DemoPort("Imaginary") { Port("im") }
                        )
                    ) { Port("c: ComplexNumber") },
                    DemoPort("Result") { Port("result") }
                ),
                content = { children -> Component("Equation", children) }
            ),
            DemoNode("Solver", containerId = "Equation", content = { Block("Solver") }),
            DemoNode("RealSource", content = { Block("RealSource") }),
            DemoNode("ImaginarySource", content = { Block("ImaginarySource") }),
            DemoNode("Display", content = { Block("Display") })
        ),
        edges = listOf(
            DemoEdge("e_pp_1", "RealSource", "Real"),
            DemoEdge("e_pp_2", "ImaginarySource", "Imaginary"),
            DemoEdge("e_pp_3", "Complex", "Solver"),
            DemoEdge("e_pp_4", "Solver", "Result"),
            DemoEdge("e_pp_5", "Result", "Display")
        )
    )

    /**
     * Dashed and dotted edge lines. As in a typical class diagram, the association created by a
     * composition connection is dashed in an accent colour; a dependency is dotted.
     */
    val dashedAndDottedEdges = DemoScenario(
        id = "dashed_and_dotted_edges",
        title = "Dashed and dotted edges",
        nodes = listOf(
            DemoNode("Vehicle", content = { Class("Vehicle") }),
            DemoNode("Engine", content = { Class("Engine") }),
            DemoNode("Wheel", content = { Class("Wheel") }),
            DemoNode("Fuel", content = { Class("Fuel") })
        ),
        edges = listOf(
            DemoEdge(
                "e_dash_engine", "Vehicle", "Engine",
                content = GraphLayoutEdgeContent(
                    endSymbol = arrowHead(umlAccent),
                    texts = listOf(edgeLabel("engine")),
                    lineColor = umlAccent,
                    lineDash = listOf(6f, 4f)
                )
            ),
            DemoEdge(
                "e_dash_wheels", "Vehicle", "Wheel",
                content = GraphLayoutEdgeContent(
                    endSymbol = arrowHead(umlAccent),
                    texts = listOf(edgeLabel("wheels")),
                    lineColor = umlAccent,
                    lineDash = listOf(6f, 4f)
                )
            ),
            DemoEdge(
                "e_dot_fuel", "Engine", "Fuel",
                content = GraphLayoutEdgeContent(
                    endSymbol = arrowHead(umlStroke),
                    texts = listOf(edgeLabel("uses")),
                    lineDash = listOf(1.5f, 3f)
                )
            ),
            DemoEdge("e_solid_wheel_fuel", "Wheel", "Fuel", content = labelledEdge("solid"))
        )
    )

    /**
     * A class hierarchy with [EdgeRouting.BUS]: generalisations (child to parent) share a trunk per parent.
     * With [withAssociations], two associations to Engine are in another bus group, so they get a bus of their own.
     * The tree layouts leave them out: a tree layout takes every edge as a parent link.
     */
    private fun busHierarchy(id: String, title: String, layout: ChildLayoutAlgorithm, withAssociations: Boolean) = DemoScenario(
        id = id,
        title = title,
        routing = EdgeRouting.BUS,
        rootLayout = layout,
        nodes = (listOf("Vehicle", "Car", "Truck", "Bike", "Saloon", "Estate") + if (withAssociations) listOf("Engine") else emptyList()).map { name ->
            DemoNode(name, content = { Class(name) })
        },
        edges = listOf(
            "Car" to "Vehicle", "Truck" to "Vehicle", "Bike" to "Vehicle", "Saloon" to "Car", "Estate" to "Car"
        ).map { (child, parent) ->
            DemoEdge("e_gen_${child}_$parent", child, parent, content = GraphLayoutEdgeContent(endSymbol = openTriangleHead(umlStroke)), busGroup = "generalisation")
        } + if (!withAssociations) emptyList() else listOf(
            DemoEdge("e_assoc_car_engine", "Car", "Engine", content = labelledEdge("engine"), busGroup = "association"),
            DemoEdge("e_assoc_truck_engine", "Truck", "Engine", content = labelledEdge("engine"), busGroup = "association")
        )
    )

    val busLayeredTopDown = busHierarchy("bus_layered_top_down", "Bus edges: layered, top-down", SugiyamaChildLayout.DEFAULT, withAssociations = true)
    val busLayeredLeftRight = busHierarchy("bus_layered_left_right", "Bus edges: layered, left-right", SugiyamaChildLayout(direction = LayerDirection.LEFT_RIGHT), withAssociations = true)
    val busTreeTrunkFromSide = busHierarchy("bus_tree_trunk_from_side", "Bus edges: indented tree, trunk from side", TreeChildLayout(trunkSide = TreeTrunkSide.SIDE), withAssociations = false)
    private fun flow(id: String, from: String, to: String, text: String? = null) = DemoEdge(
        id, from, to,
        GraphLayoutEdgeContent(endSymbol = arrowHead(umlStroke), texts = listOfNotNull(text?.let { edgeLabel(it) }))
    )

    /**
     * Nodes and ports with outlines other than rectangles: an activity with initial and final nodes (ellipses),
     * actions (rounded rectangles) and decision and merge nodes (diamonds); and a pump (ellipse) with ports on
     * its outline, one of them round. Edge ends stop at the outlines.
     */
    val nodeOutlines = DemoScenario(
        id = "node_outlines",
        title = "Node and port outlines",
        nodes = listOf(
            DemoNode("Start", outline = NodeOutline.Ellipse, content = { InitialNode() }),
            DemoNode("Receive", outline = NodeOutline.RoundedRectangle(10.0), content = { Action("Receive order") }),
            DemoNode("Check", outline = NodeOutline.Polygon.DIAMOND, content = { Decision() }),
            DemoNode("Fill", outline = NodeOutline.RoundedRectangle(10.0), content = { Action("Fill order") }),
            DemoNode("Reject", outline = NodeOutline.RoundedRectangle(10.0), content = { Action("Reject order") }),
            DemoNode("Merge", outline = NodeOutline.Polygon.DIAMOND, content = { Decision() }),
            DemoNode("End", outline = NodeOutline.Ellipse, content = { FinalNode() }),
            DemoNode(
                "Pump",
                outline = NodeOutline.Ellipse,
                ports = listOf(
                    DemoPort("PumpIn", side = BorderSide.LEFT) { Port("in") },
                    DemoPort("PumpOut", side = BorderSide.RIGHT) { Port("out") },
                    DemoPort("PumpCtl", side = BorderSide.TOP, outline = NodeOutline.Ellipse) { RoundPort() },
                ),
                content = { EllipseBlock("Pump") }
            ),
            DemoNode("Tank", content = { Block("Tank") }),
            DemoNode("Valve", content = { Block("Valve") }),
            DemoNode("Controller", content = { Block("Controller") }),
        ),
        edges = listOf(
            flow("e_no_1", "Start", "Receive"),
            flow("e_no_2", "Receive", "Check"),
            flow("e_no_3", "Check", "Fill", "[ok]"),
            flow("e_no_4", "Check", "Reject", "[else]"),
            flow("e_no_5", "Fill", "Merge"),
            flow("e_no_6", "Reject", "Merge"),
            flow("e_no_7", "Merge", "End"),
            flow("e_no_8", "Tank", "PumpIn"),
            flow("e_no_9", "PumpOut", "Valve"),
            flow("e_no_10", "Controller", "PumpCtl"),
            flow("e_no_11", "Controller", "Pump"),
        )
    )

    /**
     * Ports with labels placed by the layout, as in a SysML internal block diagram: outside their owner by
     * default, inside the Drivetrain container for its port, and on an ellipse.
     */
    val portLabels = DemoScenario(
        id = "port_labels",
        title = "Port labels",
        nodes = listOf(
            DemoNode("Tank", ports = listOf(labelledPort("fuelOut", "fuelOut: Fuel")), content = { Part("Tank") }),
            DemoNode(
                "Drivetrain",
                ports = listOf(labelledPort("power", "power: Torque", BorderSide.RIGHT, PortLabelPlacement.INSIDE)),
                childLayout = SugiyamaChildLayout(direction = LayerDirection.LEFT_RIGHT),
                content = { children -> Component("Drivetrain", children) }
            ),
            DemoNode(
                "Engine",
                containerId = "Drivetrain",
                ports = listOf(
                    labelledPort("fuelIn", "fuelIn: Fuel", BorderSide.LEFT),
                    labelledPort("torqueOut", "torqueOut", BorderSide.RIGHT),
                    labelledPort("ctl", "ctl: Signal", BorderSide.TOP),
                ),
                content = { Part("Engine") }
            ),
            DemoNode(
                "Gearbox",
                containerId = "Drivetrain",
                ports = listOf(labelledPort("torqueIn", "torqueIn", BorderSide.LEFT), labelledPort("drive", "drive", BorderSide.RIGHT)),
                content = { Part("Gearbox") }
            ),
            DemoNode("Wheels", ports = listOf(labelledPort("axle", "axle: Torque")), content = { Part("Wheels") }),
            DemoNode("ECU", ports = listOf(labelledPort("cmd", "cmd: Signal"), labelledPort("status", "status")), content = { Part("ECU") }),
            DemoNode(
                "Sensor",
                outline = NodeOutline.Ellipse,
                ports = listOf(labelledPort("reading", "reading")),
                content = { EllipseBlock("Sensor") }
            ),
        ),
        edges = listOf(
            flow("e_pl_1", "fuelOut", "fuelIn"),
            flow("e_pl_2", "torqueOut", "torqueIn"),
            flow("e_pl_3", "drive", "power"),
            flow("e_pl_4", "power", "axle"),
            flow("e_pl_5", "cmd", "ctl"),
            flow("e_pl_6", "reading", "status"),
        )
    )

    private fun labelledPort(id: String, label: String, side: BorderSide? = null, labelPlacement: PortLabelPlacement = PortLabelPlacement.OUTSIDE) =
        DemoPort(id, side = side, label = { PortLabel(label) }, labelPlacement = labelPlacement) { SmallPort() }

    /** A block that fills its node, which the layout makes larger than its text to fit its ports and their labels. */
    @Composable
    fun Part(name: String) = Box(
        modifier = Modifier
            .fillMaxSize()
            .background(umlFill)
            .border(1.5.dp, umlStroke)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text = name, style = MaterialTheme.typography.labelSmall, color = umlStroke, maxLines = 1)
    }

    @Composable
    fun SmallPort() = Box(Modifier.size(14.dp).background(umlFill).border(1.5.dp, umlStroke))

    @Composable
    fun PortLabel(text: String) = Text(text = text, style = MaterialTheme.typography.labelSmall, color = umlStroke, maxLines = 1)

    /** An ellipse filling the node's box (CircleShape would give a stadium on a box that is not square). */
    private val EllipseShape = GenericShape { size, _ -> addOval(Rect(0f, 0f, size.width, size.height)) }

    /** A diamond touching the middle of each side of the node's box, as [NodeOutline.Polygon.DIAMOND]. */
    private val DiamondShape = GenericShape { size, _ ->
        moveTo(size.width / 2f, 0f)
        lineTo(size.width, size.height / 2f)
        lineTo(size.width / 2f, size.height)
        lineTo(0f, size.height / 2f)
        close()
    }

    @Composable
    fun InitialNode() = Box(Modifier.size(22.dp).background(umlStroke, EllipseShape))

    @Composable
    fun FinalNode() = Box(Modifier.size(26.dp).border(1.5.dp, umlStroke, EllipseShape), contentAlignment = Alignment.Center) {
        Box(Modifier.size(16.dp).background(umlStroke, EllipseShape))
    }

    @Composable
    fun Action(name: String) = Box(
        modifier = Modifier
            .background(umlFill, RoundedCornerShape(10.dp))
            .border(1.5.dp, umlStroke, RoundedCornerShape(10.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text = name, style = MaterialTheme.typography.labelSmall, color = umlStroke, maxLines = 1)
    }

    @Composable
    fun Decision() = Box(Modifier.size(36.dp).background(umlFill, DiamondShape).border(1.5.dp, umlStroke, DiamondShape))

    @Composable
    fun EllipseBlock(name: String) = Box(
        modifier = Modifier
            .size(140.dp, 80.dp)
            .background(umlFill, EllipseShape)
            .border(1.5.dp, umlStroke, EllipseShape),
        contentAlignment = Alignment.Center
    ) {
        Text(text = name, style = MaterialTheme.typography.labelSmall, color = umlStroke, maxLines = 1)
    }

    /** A small round port. */
    @Composable
    fun RoundPort() = Box(Modifier.size(14.dp).background(umlFill, EllipseShape).border(1.5.dp, umlStroke, EllipseShape))

    private const val ACTION_CORNER_RADIUS = 10.0
    private val actionOutline = NodeOutline.RoundedRectangle(ACTION_CORNER_RADIUS)

    /**
     * An activity with fork and join bars, whose edges attach only to their long sides, spread along them, and a
     * decision whose edges come in upstream and leave on the other sides. The bars read the layer direction to
     * draw themselves across the flow.
     */
    private fun forkAndJoin(id: String, title: String, direction: LayerDirection) = DemoScenario(
        id = id,
        title = title,
        rootLayout = SugiyamaChildLayout(edgeRouting = EdgeRouting.RECTILINEAR, direction = direction),
        nodes = listOf(
            DemoNode("Start", outline = NodeOutline.Ellipse, content = { InitialNode() }),
            DemoNode("Receive", outline = actionOutline, content = { Action("Receive order") }),
            DemoNode("Fork", incomingSides = setOf(FlowSide.UPSTREAM), outgoingSides = setOf(FlowSide.DOWNSTREAM), content = { Bar() }),
            DemoNode("Pack", outline = actionOutline, content = { Action("Pack") }),
            DemoNode("Invoice", outline = actionOutline, content = { Action("Invoice") }),
            DemoNode("Notify", outline = actionOutline, content = { Action("Notify") }),
            DemoNode("Join", incomingSides = setOf(FlowSide.UPSTREAM), outgoingSides = setOf(FlowSide.DOWNSTREAM), content = { Bar() }),
            DemoNode(
                "Check", outline = NodeOutline.Polygon.DIAMOND,
                incomingSides = setOf(FlowSide.UPSTREAM),
                outgoingSides = setOf(FlowSide.DOWNSTREAM, FlowSide.LEFT_OF_FLOW, FlowSide.RIGHT_OF_FLOW),
                content = { Decision() }
            ),
            DemoNode("Ship", outline = actionOutline, content = { Action("Ship") }),
            DemoNode("Hold", outline = actionOutline, content = { Action("Hold") }),
            DemoNode("Cancel", outline = actionOutline, content = { Action("Cancel") }),
            DemoNode("End", outline = NodeOutline.Ellipse, content = { FinalNode() }),
        ),
        edges = listOf(
            flow("e_fj_1", "Start", "Receive"),
            flow("e_fj_2", "Receive", "Fork"),
            flow("e_fj_3", "Fork", "Pack"),
            flow("e_fj_4", "Fork", "Invoice"),
            flow("e_fj_5", "Fork", "Notify"),
            flow("e_fj_6", "Pack", "Join"),
            flow("e_fj_7", "Invoice", "Join"),
            flow("e_fj_8", "Notify", "Join"),
            flow("e_fj_9", "Join", "Check"),
            flow("e_fj_10", "Check", "Ship", "[complete]"),
            flow("e_fj_11", "Check", "Hold", "[partial]"),
            flow("e_fj_12", "Check", "Cancel", "[failed]"),
            flow("e_fj_13", "Ship", "End"),
            flow("e_fj_14", "Hold", "End"),
            flow("e_fj_15", "Cancel", "End"),
        )
    )

    val forkAndJoinTopDown = forkAndJoin("fork_join_top_down", "Fork and join bars, top down", LayerDirection.TOP_DOWN)
    val forkAndJoinLeftRight = forkAndJoin("fork_join_left_right", "Fork and join bars, left to right", LayerDirection.LEFT_RIGHT)

    private val dashed = listOf(6f, 4f)

    /**
     * Edges that end on other edges (UML): the association class Job on the association between Company and
     * Person, a comment anchored to an association, and an {xor} constraint between two associations.
     */
    private fun edgesOnEdges(id: String, title: String, routing: EdgeRouting) = DemoScenario(
        id = id,
        title = title,
        routing = routing,
        rootLayout = SugiyamaChildLayout(edgeRouting = routing),
        nodes = listOf(
            DemoNode("Company", content = { Class("Company") }),
            DemoNode("Person", content = { Class("Person") }),
            DemoNode("Job", content = { Class("Job") }),
            DemoNode("Account", content = { Class("Account") }),
            DemoNode("Comment", content = { Comment("Opened at a branch") }),
        ),
        edges = listOf(
            DemoEdge("e_eoe_employs", "Company", "Person", content = labelledEdge("employs")),
            DemoEdge("e_eoe_job", "Job", "e_eoe_employs", content = GraphLayoutEdgeContent(lineDash = dashed)),
            DemoEdge("e_eoe_person_owner", "Account", "Person", content = labelledEdge("owner")),
            DemoEdge("e_eoe_company_owner", "Account", "Company", content = labelledEdge("owner")),
            DemoEdge(
                "e_eoe_xor", "e_eoe_person_owner", "e_eoe_company_owner",
                content = GraphLayoutEdgeContent(lineDash = dashed, texts = listOf(edgeLabel("{xor}")))
            ),
            DemoEdge("e_eoe_comment", "Comment", "e_eoe_company_owner", content = GraphLayoutEdgeContent(lineDash = dashed)),
        )
    )

    val edgesOnEdgesRectilinear = edgesOnEdges("edges_on_edges", "Edges on edges: association class, comment, {xor}", EdgeRouting.RECTILINEAR)
    val edgesOnEdgesDirect = edgesOnEdges("edges_on_edges_direct", "Edges on edges, direct routing", EdgeRouting.DIRECT)

    /** An association with UML end texts: a role name (and multiplicity) at each end. */
    private fun association(sourceEnd: String, targetEnd: String, name: String? = null) = GraphLayoutEdgeContent(
        texts = listOfNotNull(
            edgeLabel(sourceEnd, position = EdgeContentPosition.START),
            name?.let { edgeLabel(it) },
            edgeLabel(targetEnd, position = EdgeContentPosition.END)
        )
    )

    /**
     * A small UML class diagram: generalisations and an interface realisation (hollow triangles) and associations with
     * role names and multiplicities at their ends, which go beside the lines near their ends.
     */
    val umlClassVehicles = DemoScenario(
        id = "uml_class_vehicles",
        title = "UML class: generalisation, realisation, association end texts",
        nodes = listOf(
            DemoNode("Colour", content = { Class("Colour") }),
            DemoNode("Car", content = { Class("Car") }),
            DemoNode("Bicycle", content = { Class("Bicycle") }),
            DemoNode("Person", content = { Class("Person") }),
            DemoNode("Drivable", content = { Class("Drivable") }),
            DemoNode("Engine", content = { Class("Engine") }),
            DemoNode("Vehicle", content = { Class("Vehicle") }),
        ),
        edges = listOf(
            DemoEdge("Car.g", "Car", "Vehicle", content = GraphLayoutEdgeContent(endSymbol = openTriangleHead(umlStroke))),
            DemoEdge("Bicycle.g", "Bicycle", "Vehicle", content = GraphLayoutEdgeContent(endSymbol = openTriangleHead(umlStroke))),
            DemoEdge("Car.ir", "Car", "Drivable", content = GraphLayoutEdgeContent(endSymbol = openTriangleHead(umlStroke), lineDash = dashed)),
            DemoEdge("CarEngine", "Car", "Engine", content = association("car 1", "engine 1")),
            DemoEdge("Owns", "Person", "Vehicle", content = association("owner 0..1", "vehicles *", "owns")),
        )
    )

    /**
     * A class diagram with [EdgeRouting.BUS]: the generalisations share a trunk into Vehicle, and the association
     * from Person (in another bus group), straight above Vehicle, keeps clear of it.
     */
    val umlClassVehiclesBus = DemoScenario(
        id = "uml_class_vehicles_bus",
        title = "UML class with bus routing: an association beside a generalisation trunk",
        routing = EdgeRouting.BUS,
        nodes = listOf(
            DemoNode("Person", content = { Class("Person") }),
            DemoNode("Bicycle", content = { Class("Bicycle") }),
            DemoNode("Truck", content = { Class("Truck") }),
            DemoNode("Vehicle", content = { Class("Vehicle") }),
        ),
        edges = listOf(
            DemoEdge("Truck.g", "Truck", "Vehicle", content = GraphLayoutEdgeContent(endSymbol = openTriangleHead(umlStroke)), busGroup = "generalization"),
            DemoEdge("Bicycle.g", "Bicycle", "Vehicle", content = GraphLayoutEdgeContent(endSymbol = openTriangleHead(umlStroke)), busGroup = "generalization"),
            DemoEdge("Owns", "Person", "Vehicle", content = association("owner 0..1", "vehicles *", "owns"), busGroup = "association"),
        )
    )

    /**
     * Lines that cross other lines without joining them, and a bus whose lines really join: generalisations of
     * Vehicle on a bus, and associations and a dependency that cross the bus. Shows the view's line crossing
     * marks and bus junction dots (the demo's "Line crossings" and "Junction dots" settings).
     */
    val lineCrossings = DemoScenario(
        id = "line_crossings",
        title = "Line crossings and bus junctions",
        routing = EdgeRouting.BUS,
        nodes = listOf("Garage", "Insurer", "Driver", "Car", "Truck", "Bike", "Vehicle").map { name ->
            DemoNode(name, content = { Class(name) })
        },
        edges = listOf("Car", "Truck", "Bike").map { child ->
            DemoEdge(
                "e_lc_gen_$child", child, "Vehicle",
                content = GraphLayoutEdgeContent(endSymbol = openTriangleHead(umlStroke)), busGroup = "generalisation"
            )
        } + listOf(
            // A ring of associations between two layers: however the nodes are ordered, some lines cross.
            "Garage" to "Car", "Garage" to "Bike", "Insurer" to "Car", "Insurer" to "Truck", "Driver" to "Truck", "Driver" to "Bike",
        ).map { (from, to) ->
            DemoEdge(
                "e_lc_${from}_$to".lowercase(), from, to,
                content = GraphLayoutEdgeContent(endSymbol = arrowHead(umlStroke), lineDash = if ("Insurer" == from) listOf(6f, 4f) else null),
                busGroup = "association"
            )
        }
    )

    /**
     * Edges between the cells of a GRID (tessellated) level. Between touching cells (A-B, A-D, B-C from B's port) an
     * edge runs inside the two cells, across their shared border; between cells that do not touch (A-C, A-F, D-C) it
     * runs along the grid lines: the cell borders and the container's padding.
     */
    val gridCellEdges = DemoScenario(
        id = "grid_cell_edges",
        title = "Edges between grid cells",
        nodes = listOf(DemoNode("Panel", childLayout = TessellateChildLayout, content = { children -> CompoundState("Panel", children) })) +
            listOf("A", "B", "C", "D", "E", "F").map { name ->
                DemoNode(
                    name,
                    containerId = "Panel",
                    widthHint = 120f,
                    heightHint = 70f,
                    ports = if ("B" == name) listOf(DemoPort("B_out", side = BorderSide.TOP) { Port("out") }) else emptyList(),
                    content = { SimpleBox(name) }
                )
            },
        edges = listOf("A" to "B", "A" to "D", "B_out" to "C", "A" to "C", "A" to "F", "D" to "C").map { (from, to) ->
            DemoEdge("e_grid_${from}_$to".lowercase(), from, to, content = GraphLayoutEdgeContent(endSymbol = arrowHead(umlStroke)))
        }
    )

    /**
     * A UML communication diagram: messages between objects, numbered, and a message an object sends to itself, drawn
     * as a small loop with its label beside it.
     */
    val umlCommunicationSelfMessages = DemoScenario(
        id = "uml_communication_self_messages",
        title = "UML communication: messages to self",
        nodes = listOf(
            DemoNode("ui", content = { Class(":Window") }),
            DemoNode("ctl", content = { Class(":Controller") }),
            DemoNode("db", content = { Class(":Store") }),
        ),
        edges = listOf(
            flow("m1", "ui", "ctl", "1: save()"),
            flow("m1_1", "ctl", "ctl", "1.1: validate()"),
            flow("m1_2", "ctl", "db", "1.2: write()"),
            flow("m2", "ui", "ui", "2: refresh()"),
        )
    )

    /**
     * UML classes whose attribute and operation compartments collapse and expand on a click. The compartments are
     * plain Compose inside a leaf node ([ClassWithCompartments]); when a class changes size the view lays the
     * diagram out again. Engine's attributes start collapsed.
     */
    val umlClassCompartments = DemoScenario(
        id = "uml_class_compartments",
        title = "UML class: collapsible compartments",
        nodes = listOf(
            DemoNode("Person", content = { ClassWithCompartments("Person", listOf("+ name: String"), listOf()) }),
            DemoNode("Car", content = {
                ClassWithCompartments(
                    "Car",
                    listOf("+ make: String", "+ model: String", "+ year: Int", "+ mileage: Int", "- vin: String", "- registration: String"),
                    listOf("+ drive()", "+ park()")
                )
            }),
            DemoNode("Engine", content = {
                ClassWithCompartments("Engine", listOf("+ power: Int", "+ fuel: Fuel"), listOf("+ start()", "+ stop()"), attributesCollapsed = true)
            }),
        ),
        edges = listOf(
            DemoEdge("Owns", "Person", "Car", content = association("owner 1", "cars *")),
            DemoEdge("CarEngine", "Car", "Engine", content = association("car 1", "engine 1")),
        )
    )

    /** A UML comment: a box with its top right corner folded over. */
    @Composable
    fun Comment(text: String) = Box(
        modifier = Modifier
            .background(umlFill, CommentShape)
            .border(1.5.dp, umlStroke, CommentShape)
            .padding(start = 8.dp, top = 8.dp, end = 18.dp, bottom = 8.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Text(text = text, style = MaterialTheme.typography.labelSmall, color = umlStroke, maxLines = 1)
    }

    private val CommentShape = GenericShape { size, _ ->
        val fold = minOf(size.height * 0.4f, size.width * 0.2f)
        moveTo(0f, 0f)
        lineTo(size.width - fold, 0f)
        lineTo(size.width, fold)
        lineTo(size.width, size.height)
        lineTo(0f, size.height)
        close()
    }

    /** A fork or join bar, drawn across the flow of its graph level ([LocalLayerDirection]). */
    @Composable
    fun Bar() = Box(
        Modifier
            .size(if (LayerDirection.TOP_DOWN == LocalLayerDirection.current) DpSize(160.dp, 6.dp) else DpSize(6.dp, 160.dp))
            .background(umlStroke)
    )

    val busTreeTrunkFromBottom = busHierarchy("bus_tree_trunk_from_bottom", "Bus edges: indented tree, trunk from bottom", TreeChildLayout(trunkSide = TreeTrunkSide.BOTTOM), withAssociations = false)

    val all: List<DemoScenario> = listOf(
        flatChain,
        singleContainerTwoNodes,
        singleContainerTwoNodesWithPadding,
        siblingContainersCrossEdges,
        deepNesting,
        collapsedContainerExternalLinks,
        mixedCollapsedExpandedSiblings,
        umlLikeInheritanceAssociation,
        stateLikeRegions,
        umlClassAssociationsGeneralisation,
        umlStatechartNestedRegions,
        umlUseCaseDiagram,
        umlCompositeStructureDiagram,
        umlDeploymentDiagram,
        umlClassPackageCrossingRelations,
        borderPlacedNodes,
        portsWithPorts,
        dashedAndDottedEdges,
        busLayeredTopDown,
        busLayeredLeftRight,
        busTreeTrunkFromSide,
        busTreeTrunkFromBottom,
        nodeOutlines,
        portLabels,
        forkAndJoinTopDown,
        forkAndJoinLeftRight,
        edgesOnEdgesRectilinear,
        edgesOnEdgesDirect,
        umlClassVehicles,
        umlClassCompartments,
        umlClassVehiclesBus,
        umlCommunicationSelfMessages,
        lineCrossings,
        gridCellEdges
    )

    /**
     * simple nnode
     */
    @Composable
    fun SimpleBox(name: String) = Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxSize()//.minWidthToContent(30.dp)
            .background(Color(0xFFEFF8EF))
            .border(1.5.dp, Color.Black)
            .padding(10.dp)
    ) {
        Text(text = name, style = MaterialTheme.typography.bodySmall, color = Color.Black, maxLines = 1, softWrap = false, overflow = TextOverflow.Visible)
    }

    /**
     * simple named container
     */
    @Composable
    fun SimpleBoxContainer(name: String, padding:Dp = Dp.Unspecified, children: @Composable () -> Unit) = Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxSize()//.containerNodeFrame(30.dp)
            .background(Color(0xFFE8F0FE))
            .border(1.5.dp, Color(0xFF3F7ACC))
            .padding(padding)
    ) {
        // Keeps the header below the ports on the top side of the container.
        Spacer(Modifier.height(LocalNodePortReach.current.top))
        Text(text = name, style = MaterialTheme.typography.labelSmall, color = Color.Black, maxLines = 1, softWrap = false, overflow = TextOverflow.Visible)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xccb4c0FE))
                .weight(1f)
        ) {
            children()
        }
    }

    /**
     * Composable that looks like a UML Package. A Box with a tab at top left containing the name.
     */
    @Composable
    fun Package(name: String, children: @Composable () -> Unit) = Column(
        modifier = Modifier
            .fillMaxSize()//.containerNodeFrame(30.dp)
    ) {
        Box(
            modifier = Modifier
                .background(umlFill)
                .border(1.5.dp, umlStroke)
        ) {
            Text(
                text = name,
                style = MaterialTheme.typography.labelSmall,
                color = umlStroke
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(umlFill)
                .border(1.5.dp, umlStroke)
                .padding(umlPadding)
        ) {
            children()
        }
    }

    /**
     * A UML class with its name, an attribute compartment and an operation compartment, in a [Column].
     * A click on a compartment's marker (▾ open, ▸ closed) collapses or expands it; a collapsed compartment
     * shows how many lines it hides. Test tags: `<name>.attributes` and `<name>.operations` on the markers.
     */
    @Composable
    fun ClassWithCompartments(
        name: String,
        attributes: List<String>,
        operations: List<String>,
        attributesCollapsed: Boolean = false,
        operationsCollapsed: Boolean = false
    ) = Column(
        modifier = Modifier
            .width(IntrinsicSize.Max)
            .background(umlFill)
            .border(1.5.dp, umlStroke)
    ) {
        Text(
            text = name,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .padding(umlPadding),
            style = MaterialTheme.typography.labelSmall,
            color = umlStroke
        )
        Compartment("$name.attributes", attributes, attributesCollapsed)
        Compartment("$name.operations", operations, operationsCollapsed)
    }

    @Composable
    private fun Compartment(tag: String, lines: List<String>, initiallyCollapsed: Boolean) {
        var collapsed by remember { mutableStateOf(initiallyCollapsed) }
        HorizontalDivider(thickness = 1.dp, color = umlStroke)
        Text(
            text = if (collapsed) "▸ ${lines.size}" else "▾",
            modifier = Modifier
                .fillMaxWidth()
                .testTag(tag)
                .clickable { collapsed = !collapsed }
                .padding(horizontal = umlPadding),
            style = MaterialTheme.typography.labelSmall,
            color = umlAccent
        )
        if (!collapsed) {
            lines.forEach { line ->
                Text(
                    text = line,
                    modifier = Modifier.padding(horizontal = umlPadding),
                    style = MaterialTheme.typography.labelSmall,
                    color = umlStroke,
                    maxLines = 1,
                    softWrap = false
                )
            }
            Spacer(Modifier.height(2.dp))
        }
    }

    /**
     * Composable that looks like a UML Class. A Box with the name centered at the top.
     */
    @Composable
    fun Class(name: String) = Column(
        modifier = Modifier
            .fillMaxSize()//.minWidthToContent(30.dp)
            .background(umlFill)
            .border(1.5.dp, umlStroke)
            .padding(umlPadding)
    ) {
        Text(
            text = name,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .padding(top = 4.dp),
            style = MaterialTheme.typography.labelSmall,
            color = umlStroke
        )
        Text(
            text = "attributes...",
            modifier = Modifier
                .align(Alignment.Start)
                .padding(top = 4.dp),
            style = MaterialTheme.typography.labelSmall,
            color = umlStroke
        )
    }

    /**
     * Composable that looks like a UML State. A rounded corner Box with the name centered.
     */
    @Composable
    fun SimpleState(name: String) = Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()//.minWidthToContent(30.dp)
            .background(umlFill, RoundedCornerShape(12.dp))
            .border(1.5.dp, umlStroke, RoundedCornerShape(5.dp))
            .padding(umlPadding)
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.labelSmall,
            color = umlStroke
        )
    }

    /**
     * Composable that looks like a UML State.
     * A rounded corner Box with the name centered at the top.
     * The partition line under the header is rendered on top via declaration order in Box.
     * Contained regions go in the lower compartment, rendered via [children].
     */
    @Composable
    fun CompoundState(name: String, children: @Composable () -> Unit) = Column(
        modifier = Modifier
            .fillMaxSize()//.containerNodeFrame(30.dp)
            .background(umlFill, RoundedCornerShape(compoundStateCornerRadiusDp.dp))
            .border(1.5.dp, umlStroke, RoundedCornerShape(compoundStateCornerRadiusDp.dp))

    ) {
        // Keeps the header below the ports on the top side of the container.
        Spacer(Modifier.height(LocalNodePortReach.current.top))
        Text(
            text = name,
            modifier = Modifier
                .fillMaxWidth(),
            style = MaterialTheme.typography.labelSmall,
            color = umlStroke,
            textAlign = TextAlign.Center
        )
        // Declared after Column in Box z-order → renders on top of children
        HorizontalDivider(
            modifier = Modifier,
            thickness = 1.5.dp,
            color = umlStroke
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(umlPadding)
                .padding(bottom = compoundStateCornerRadiusDp.dp)
        ) {
            children()
        }
    }

    @Composable
    fun UseCase(name: String) = Box(
        modifier = Modifier
            .minWidthToContent(30.dp)
            .background(umlFill, CircleShape)
            .border(1.5.dp, umlStroke, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.labelSmall,
            color = umlStroke,
            textAlign = TextAlign.Center
        )
    }

    @Composable
    fun Actor(name: String) = Column(
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // UML actor: a stick figure with the name below it, and no surrounding box.
        Canvas(modifier = Modifier.size(width = 24.dp, height = 40.dp)) {
            val stroke = 1.5.dp.toPx()
            val w = size.width
            val h = size.height
            val headRadius = h * 0.13f
            val headCentre = Offset(w / 2f, headRadius + stroke)
            val neck = headCentre.y + headRadius
            val hip = h * 0.66f
            val arms = neck + (hip - neck) * 0.3f
            drawCircle(umlStroke, radius = headRadius, center = headCentre, style = Stroke(stroke))
            drawLine(umlStroke, Offset(w / 2f, neck), Offset(w / 2f, hip), stroke)
            drawLine(umlStroke, Offset(stroke, arms), Offset(w - stroke, arms), stroke)
            drawLine(umlStroke, Offset(w / 2f, hip), Offset(stroke, h - stroke), stroke)
            drawLine(umlStroke, Offset(w / 2f, hip), Offset(w - stroke, h - stroke), stroke)
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = name,
            style = MaterialTheme.typography.labelSmall,
            color = umlStroke,
            textAlign = TextAlign.Center,
            maxLines = 1
        )
    }

    /** A plain leaf block with a name. */
    @Composable
    fun Block(name: String) = Box(
        modifier = Modifier
            .background(umlFill)
            .border(1.5.dp, umlStroke)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text = name, style = MaterialTheme.typography.labelSmall, color = umlStroke, maxLines = 1)
    }

    /** A small labelled square, for nodes placed on another node's border. */
    @Composable
    fun Port(name: String) = Box(
        modifier = Modifier
            .background(umlFill)
            .border(1.5.dp, umlStroke)
            .padding(horizontal = 3.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text = name, style = MaterialTheme.typography.labelSmall, color = umlStroke, maxLines = 1)
    }

    @Composable
    fun DeploymentNode(name: String, children: @Composable () -> Unit) = Box(
        modifier = Modifier.containerNodeFrame(30.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 6.dp, top = 6.dp)
                .border(1.5.dp, umlStroke)
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(end = 6.dp, bottom = 6.dp)
                .background(umlFill)
                .border(1.5.dp, umlStroke),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Keeps the name below the ports on the top side of the node.
            Spacer(Modifier.height(LocalNodePortReach.current.top))
            // Name first, so the children host starts below it.
            Text(
                text = name,
                modifier = Modifier.padding(top = 4.dp),
                style = MaterialTheme.typography.labelSmall,
                color = umlStroke,
                textAlign = TextAlign.Center
            )
            Box(modifier = Modifier.fillMaxSize().padding(umlPadding)) {
                children()
            }
        }
    }

    @Composable
    fun Component(name: String, children: @Composable () -> Unit) = Column(
        modifier = Modifier
            .containerNodeFrame(30.dp)
            .background(umlFill)
            .border(1.5.dp, umlStroke)
    ) {
        // Keeps the header below the ports on the top side of the container.
        Spacer(Modifier.height(LocalNodePortReach.current.top))
        Box {
            Text(
                text = name,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(top = 4.dp, start = 6.dp, end = 20.dp),
                style = MaterialTheme.typography.labelSmall,
                color = umlStroke,
                textAlign = TextAlign.Center
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 5.dp, end = 5.dp)
                    .size(10.dp)
                    .border(1.dp, umlStroke)
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 17.dp, end = 5.dp)
                    .size(10.dp)
                    .border(1.dp, umlStroke)
            )
        }
        Box(
            modifier = Modifier
                .padding(umlPadding)
        ) {
            children()
        }
    }

    @Composable
    fun Interface(name: String) = Column(
        modifier = Modifier
            .minWidthToContent(30.dp)
            .background(umlFill)
            .border(1.5.dp, umlStroke),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth(0.45f)
                .aspectRatio(1f)
                .border(1.5.dp, umlStroke, CircleShape)
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = name,
            style = MaterialTheme.typography.labelSmall,
            color = umlStroke,
            textAlign = TextAlign.Center
        )
    }

    /**
     * Region in a statechart. Renders its name label on top of contained child nodes.
     */
    @Composable
    fun Region(name: String, children: @Composable () -> Unit) = Column(
        modifier = Modifier
            .fillMaxSize()//.containerNodeFrame(30.dp)
            .background(umlFill)

    ) {
        // Keeps the header below the ports on the top side of the container.
        Spacer(Modifier.height(LocalNodePortReach.current.top))
        // Label on top
        Text(
            text = name,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .padding(top = 4.dp),
            style = MaterialTheme.typography.labelSmall,
            color = umlStroke
        )
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .align(Alignment.CenterHorizontally)
                .padding(umlPadding)
        ) {
            children()
        }

    }

    // Container renderers must fill allocated node bounds; min-width still applies when unconstrained.
    fun Modifier.containerNodeFrame(hardMinWidth: Dp = Dp.Unspecified) =
        this.fillMaxSize().minWidthToContent(hardMinWidth)

    fun Modifier.minWidthToContent(hardMinWidth: Dp = Dp.Unspecified) = this.layout { measurable, constraints ->
        // Convert the optional Dp to pixels, defaulting to 0 if not specified
        val hardMinPx = if (hardMinWidth != Dp.Unspecified) hardMinWidth.roundToPx() else 0

        // 1. Query the content for its natural width
        val contentWidth = measurable.maxIntrinsicWidth(constraints.maxHeight)

        // 2. The target width is the largest of:
        // - The parent's minimum constraint
        // - The content's natural width
        // - The custom hard minimum width (if provided)
        val targetWidth = maxOf(constraints.minWidth, contentWidth, hardMinPx)

        // 3. Create new constraints that force this target width, overriding parent max limits if necessary
        val placeable = measurable.measure(
            constraints.copy(
                minWidth = targetWidth,
                maxWidth = maxOf(constraints.maxWidth, targetWidth)
            )
        )

        // 4. Place the content
        layout(placeable.width, placeable.height) {
            placeable.placeRelative(0, 0)
        }
    }
}
