package com.hashem.sphericallayout

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.lang.Math.toRadians
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

// ═══════════════════════════════════════════════════════════════
// DATA STRUCTURES
// ═══════════════════════════════════════════════════════════════

/**
 * 3D Vector representing a point in space
 */
data class Vector3D(var x: Float, var y: Float, var z: Float) {

    /**
     * Normalizes the vector to unit length (magnitude = 1)
     * Used to project points onto sphere surface
     *
     * Formula: v̂ = v / |v|
     * where |v| = √(x² + y² + z²)
     */
    fun normalize(): Vector3D {
        val length = sqrt(x * x + y * y + z * z)
        return Vector3D(x / length, y / length, z / length)
    }

    /**
     * Scales vector by scalar value
     * Used to set sphere radius
     */
    fun scale(factor: Float): Vector3D {
        return Vector3D(x * factor, y * factor, z * factor)
    }

    /**
     * Adds two vectors component-wise
     * Used for midpoint calculation
     */
    operator fun plus(other: Vector3D): Vector3D {
        return Vector3D(x + other.x, y + other.y, z + other.z)
    }

    /**
     * Divides vector by scalar
     * Used for averaging vertices
     */
    operator fun div(divisor: Float): Vector3D {
        return Vector3D(x / divisor, y / divisor, z / divisor)
    }

    /**
     * Creates a copy to avoid mutation
     */
    fun copy(): Vector3D = Vector3D(x, y, z)
}

/**
 * Triangle face defined by three vertex indices
 * Forms the basic building block of the geodesic sphere
 */
data class Face(val v1: Int, val v2: Int, val v3: Int)

/**
 * Edge connecting two vertices
 * Used to prevent duplicate edges in subdivision
 */
data class Edge(val v1: Int, val v2: Int) {
    // Ensures (a,b) equals (b,a) for hashmap lookups
    override fun equals(other: Any?): Boolean {
        if (other !is Edge) return false
        return (v1 == other.v1 && v2 == other.v2) || (v1 == other.v2 && v2 == other.v1)
    }

    override fun hashCode(): Int {
        return if (v1 < v2) v1.hashCode() * 31 + v2.hashCode()
        else v2.hashCode() * 31 + v1.hashCode()
    }
}

/**
 * Represents a hexagonal cell with its properties
 */
data class HexCell(
    val centerVertex: Vector3D,
    val corners: List<Vector3D>,
    val index: Int,
    val isPentagon: Boolean
)

// ═══════════════════════════════════════════════════════════════
// GEODESIC SPHERE GENERATOR
// ═══════════════════════════════════════════════════════════════

class GeodesicSphere(private val radius: Float, subdivisions: Int) {
    val vertices = mutableListOf<Vector3D>()
    val faces = mutableListOf<Face>()

    init {
        createIcosahedron()
        repeat(subdivisions) { subdivide() }
        projectToSphere()
    }

    /**
     * Creates a regular icosahedron (20-sided polyhedron)
     * This is the base shape because:
     * - All faces are equilateral triangles
     * - Most uniform distribution among platonic solids
     * - Subdivides well into hexagons/pentagons
     *
     * Mathematical construction using golden ratio:
     * φ = (1 + √5) / 2 ≈ 1.618
     *
     * 12 vertices arranged in 3 orthogonal golden rectangles:
     * Rectangle 1 (XY plane): (±1, ±φ, 0)
     * Rectangle 2 (YZ plane): (0, ±1, ±φ)
     * Rectangle 3 (XZ plane): (±φ, 0, ±1)
     */
    private fun createIcosahedron() {
        val phi = (1.0f + sqrt(5.0f)) / 2.0f  // Golden ratio

        // 12 vertices of icosahedron
        vertices.addAll(listOf(
            // Rectangle in XY plane
            Vector3D(-1f, phi, 0f), Vector3D(1f, phi, 0f),
            Vector3D(-1f, -phi, 0f), Vector3D(1f, -phi, 0f),
            // Rectangle in YZ plane
            Vector3D(0f, -1f, phi), Vector3D(0f, 1f, phi),
            Vector3D(0f, -1f, -phi), Vector3D(0f, 1f, -phi),
            // Rectangle in XZ plane
            Vector3D(phi, 0f, -1f), Vector3D(phi, 0f, 1f),
            Vector3D(-phi, 0f, -1f), Vector3D(-phi, 0f, 1f)
        ))

        // 20 triangular faces (indices into vertices array)
        // Carefully ordered to ensure correct winding (counter-clockwise)
        faces.addAll(listOf(
            // 5 faces around point 0
            Face(0, 11, 5), Face(0, 5, 1), Face(0, 1, 7),
            Face(0, 7, 10), Face(0, 10, 11),
            // 5 adjacent faces
            Face(1, 5, 9), Face(5, 11, 4), Face(11, 10, 2),
            Face(10, 7, 6), Face(7, 1, 8),
            // 5 faces around point 3
            Face(3, 9, 4), Face(3, 4, 2), Face(3, 2, 6),
            Face(3, 6, 8), Face(3, 8, 9),
            // 5 adjacent faces
            Face(4, 9, 5), Face(2, 4, 11), Face(6, 2, 10),
            Face(8, 6, 7), Face(9, 8, 1)
        ))
    }

    /**
     * Subdivides each triangle into 4 smaller triangles
     *
     * Original triangle:
     *        v1
     *       /  \
     *      /    \
     *    m12----m13
     *    / \    / \
     *   /   \  /   \
     *  v2----m23----v3
     *
     * Where m12, m13, m23 are midpoints of edges
     *
     * Creates 4 new triangles:
     * 1. (v1, m12, m13)  - top
     * 2. (v2, m23, m12)  - bottom left
     * 3. (v3, m13, m23)  - bottom right
     * 4. (m12, m23, m13) - center (inverted)
     *
     * Each subdivision increases face count by 4×
     * subdivisions=0: 20 faces
     * subdivisions=1: 80 faces
     * subdivisions=2: 320 faces
     * subdivisions=3: 1,280 faces
     */
    private fun subdivide() {
        val newFaces = mutableListOf<Face>()
        val midpointCache = mutableMapOf<Edge, Int>()

        /**
         * Gets or creates midpoint vertex for an edge
         * Uses cache to avoid duplicate vertices
         */
        fun getMidpoint(v1: Int, v2: Int): Int {
            val edge = Edge(v1, v2)
            return midpointCache.getOrPut(edge) {
                // Calculate midpoint: m = (p1 + p2) / 2
                val midpoint = (vertices[v1] + vertices[v2]) / 2f
                vertices.add(midpoint)
                vertices.size - 1
            }
        }

        // Subdivide each existing face
        for (face in faces) {
            val m12 = getMidpoint(face.v1, face.v2)
            val m23 = getMidpoint(face.v2, face.v3)
            val m13 = getMidpoint(face.v1, face.v3)

            // Create 4 new triangles
            newFaces.add(Face(face.v1, m12, m13))
            newFaces.add(Face(face.v2, m23, m12))
            newFaces.add(Face(face.v3, m13, m23))
            newFaces.add(Face(m12, m23, m13))
        }

        faces.clear()
        faces.addAll(newFaces)
    }

    /**
     * Projects all vertices onto sphere surface
     *
     * For each vertex v:
     * 1. Normalize: v̂ = v / |v|  (creates unit sphere)
     * 2. Scale: v' = v̂ × radius  (creates sphere of desired radius)
     *
     * This ensures all vertices are equidistant from origin
     */
    private fun projectToSphere() {
        for (i in vertices.indices) {
            vertices[i] = vertices[i].normalize().scale(radius)
        }
    }

    /**
     * Finds all faces that share a vertex
     * Used to create hexagonal cells around each vertex
     *
     * Most vertices will have 6 neighbors (hexagon)
     * 12 vertices will have 5 neighbors (pentagon) - these are the original icosahedron vertices
     */
    fun getFacesAroundVertex(vertexIndex: Int): List<Face> {
        return faces.filter {
            it.v1 == vertexIndex || it.v2 == vertexIndex || it.v3 == vertexIndex
        }
    }

    /**
     * Calculates the centroid (center point) of a triangle
     *
     * Formula: c = (v1 + v2 + v3) / 3
     *
     * This is the average position of the three vertices
     */
    fun getFaceCenter(face: Face): Vector3D {
        return (vertices[face.v1] + vertices[face.v2] + vertices[face.v3]) / 3f
    }

    /**
     * Generates all hexagonal/pentagonal cells
     * Each cell is centered at a vertex and bounded by face centroids
     */
    fun generateCells(): List<HexCell> {
        return vertices.indices.map { vertexIndex ->
            val adjacentFaces = getFacesAroundVertex(vertexIndex)
            val centroids = adjacentFaces.map { face -> getFaceCenter(face) }
            val vertex = vertices[vertexIndex]
            val sortedCentroids = sortCentroidsAroundVertex(vertex, centroids)

            HexCell(
                centerVertex = vertex,
                corners = sortedCentroids,
                index = vertexIndex,
                isPentagon = sortedCentroids.size == 5
            )
        }
    }
}

// ═══════════════════════════════════════════════════════════════
// HEXAGONAL SPHERE LAYOUT COMPOSABLE
// ═══════════════════════════════════════════════════════════════

@Composable
fun HexagonalSphereLayout(
    modifier: Modifier = Modifier,
    radius: Float = 400f,
    subdivisions: Int = 2,
    rotationSensitivity: Float = 0.5f,
    labels: List<String> = emptyList()
) {
    var rotationX by remember { mutableFloatStateOf(0f) }
    var rotationY by remember { mutableFloatStateOf(0f) }

    val sphere = remember(radius, subdivisions) {
        GeodesicSphere(radius, subdivisions)
    }

    val cells = remember(sphere) {
        sphere.generateCells()
    }

    val textMeasurer = rememberTextMeasurer()

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    rotationY += dragAmount.x * rotationSensitivity
                    rotationX = (rotationX + dragAmount.y * rotationSensitivity)
                        .coerceIn(-89f, 89f)
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val width = size.width
            val height = size.height

            val cellsWithDepth = cells.map { cell ->
                val rotatedCenter = applyRotations(cell.centerVertex.copy(), rotationX, rotationY)
                cell to rotatedCenter.z
            }.sortedBy { it.second }

            for ((cell, depth) in cellsWithDepth) {
                val rotatedCorners = cell.corners.map { corner ->
                    applyRotations(corner.copy(), rotationX, rotationY)
                }

                val projectedPoints = rotatedCorners.mapNotNull { corner ->
                    projectTo2D(corner, width, height, 1000f)
                }

                if (projectedPoints.size < 3) continue

                val rotatedCenter = applyRotations(cell.centerVertex.copy(), rotationX, rotationY)
                val centerPoint = projectTo2D(rotatedCenter, width, height, 1000f)

                if (centerPoint != null) {
                    val normalizedDepth = (depth + radius) / (2 * radius)
                    val alpha = normalizedDepth.coerceIn(0.2f, 1f)
                    val scale = (0.8f + normalizedDepth * 0.2f).coerceIn(0.8f, 1f)

                    drawHexagon(
                        points = projectedPoints,
                        alpha = alpha,
                        isPentagon = cell.isPentagon
                    )

                    // Get label text
                    val labelText = if (labels.isNotEmpty() && cell.index < labels.size) {
                        labels[cell.index]
                    } else {
                        if (cell.isPentagon) "P${cell.index}" else "${cell.index}"
                    }

                    val fontSize = (10 + scale * 6).sp

                    val textLayoutResult = textMeasurer.measure(
                        text = labelText,
                        style = TextStyle(
                            fontSize = fontSize,
                            color = Color.White.copy(alpha = alpha),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    )

                    val textX = centerPoint.x - textLayoutResult.size.width / 2
                    val textY = centerPoint.y - textLayoutResult.size.height / 2

                    scale(scale, pivot = centerPoint) {
                        drawText(
                            textLayoutResult = textLayoutResult,
                            topLeft = Offset(textX, textY)
                        )
                    }
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════
// HELPER FUNCTIONS
// ═══════════════════════════════════════════════════════════════

/**
 * Sorts centroids in circular order around a vertex
 *
 * This is necessary because faces are not stored in any particular order,
 * but we need to connect centroids sequentially to form a proper polygon
 *
 * Algorithm:
 * 1. Create a local coordinate system at the vertex
 * 2. Calculate angle of each centroid in this system
 * 3. Sort by angle
 */
private fun sortCentroidsAroundVertex(
    vertex: Vector3D,
    centroids: List<Vector3D>
): List<Vector3D> {
    if (centroids.size < 2) return centroids

    // Create reference vector (first centroid direction)
    val reference = (centroids[0] - vertex).normalize()

    // Create perpendicular vector for 2D angle calculation
    val normal = vertex.normalize()  // Normal to sphere at this point

    // Sort by angle around vertex
    return centroids.sortedBy { centroid ->
        val vec = (centroid - vertex).normalize()
        // Calculate angle using atan2 for proper quadrant handling
        kotlin.math.atan2(
            crossProduct(reference, vec).dot(normal),
            reference.dot(vec)
        )
    }
}

/**
 * Vector cross product: a × b
 * Returns vector perpendicular to both a and b
 *
 * Formula:
 * a × b = (a.y·b.z - a.z·b.y, a.z·b.x - a.x·b.z, a.x·b.y - a.y·b.x)
 */
private fun crossProduct(a: Vector3D, b: Vector3D): Vector3D {
    return Vector3D(
        a.y * b.z - a.z * b.y,
        a.z * b.x - a.x * b.z,
        a.x * b.y - a.y * b.x
    )
}

/**
 * Vector dot product: a · b
 * Returns scalar projection of a onto b
 *
 * Formula: a · b = a.x·b.x + a.y·b.y + a.z·b.z
 */
private fun Vector3D.dot(other: Vector3D): Float {
    return x * other.x + y * other.y + z * other.z
}

/**
 * Vector subtraction
 */
private operator fun Vector3D.minus(other: Vector3D): Vector3D {
    return Vector3D(x - other.x, y - other.y, z - other.z)
}

/**
 * Applies 3D rotations around X and Y axes
 * Same rotation matrices as original code
 */
private fun applyRotations(v: Vector3D, rotationX: Float, rotationY: Float): Vector3D {
    var x = v.x
    var y = v.y
    var z = v.z

    // Rotation around X axis
    val rotXRad = toRadians(-rotationX.toDouble())
    val y1 = y * cos(rotXRad) - z * sin(rotXRad)
    val z1 = y * sin(rotXRad) + z * cos(rotXRad)
    y = y1.toFloat()
    z = z1.toFloat()

    // Rotation around Y axis
    val rotYRad = toRadians(rotationY.toDouble())
    val x2 = x * cos(rotYRad) + z * sin(rotYRad)
    val z2 = -x * sin(rotYRad) + z * cos(rotYRad)
    x = x2.toFloat()
    z = z2.toFloat()

    return Vector3D(x, y, z)
}

/**
 * Projects 3D point to 2D screen coordinates with perspective
 * Returns null if point is behind camera (z < 0)
 */
private fun projectTo2D(
    v: Vector3D,
    width: Float,
    height: Float,
    perspective: Float
): Offset? {
    if (v.z < -perspective) return null  // Behind camera

    val scale = perspective / (perspective - v.z)
    val screenX = width / 2 + v.x * scale
    val screenY = height / 2 + v.y * scale

    return Offset(screenX, screenY)
}

/**
 * Draws a hexagon (or polygon) on the canvas with depth-based styling
 */
private fun DrawScope.drawHexagon(
    points: List<Offset>,
    alpha: Float,
    isPentagon: Boolean
) {
    if (points.size < 3) return

    val path = Path().apply {
        moveTo(points[0].x, points[0].y)
        for (i in 1 until points.size) {
            lineTo(points[i].x, points[i].y)
        }
        close()
    }

    // Different colors for pentagons vs hexagons
    val fillColor = if (isPentagon) {
        Color(0xFFFF9800)  // Orange for pentagons
    } else {
        Color(0xFF2196F3)  // Blue for hexagons
    }

    // Draw filled hexagon
    drawPath(
        path = path,
        color = fillColor,
        alpha = alpha * 0.4f
    )

    // Draw hexagon outline
    drawPath(
        path = path,
        color = Color.White,
        alpha = alpha,
        style = Stroke(width = 2f)
    )
}

// ═══════════════════════════════════════════════════════════════
// DEMO
// ═══════════════════════════════════════════════════════════════

@Composable
fun HexagonalSphereDemo() {
    // Subdivision state (1-4 range)
    var subdivisions by remember { mutableIntStateOf(2) }

    // Animated transition between subdivision changes
    var animationTrigger by remember { mutableFloatStateOf(0f) }
    val animatedProgress by animateFloatAsState(
        targetValue = animationTrigger,
        animationSpec = tween(durationMillis = 800),
        label = "subdivision_animation"
    )

    // Example: Generate custom labels
    val customLabels = remember {
        (0..1000).map { "H$it" }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Main sphere layout with animation
        HexagonalSphereLayout(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    // Smooth fade and scale animation during subdivision change
                    alpha = 1f - (animatedProgress * 0.3f)
                    scaleX = 1f - (animatedProgress * 0.1f)
                    scaleY = 1f - (animatedProgress * 0.1f)
                },
            radius = 400f,
            subdivisions = subdivisions,
            labels = customLabels
        )

        // Slider control
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(16.dp)
        ) {
            Text(
                text = "Subdivisions: $subdivisions",
                color = Color.White,
                modifier = Modifier.padding(bottom = 8.dp)
            )

            Slider(
                value = subdivisions.toFloat(),
                onValueChange = { newValue ->
                    val newSubdivision = newValue.toInt()
                    if (newSubdivision != subdivisions) {
                        subdivisions = newSubdivision
                        // Trigger animation
                        animationTrigger = if (animationTrigger == 0f) 1f else 0f
                    }
                },
                valueRange = 1f..3f,
                steps = 1, // Creates stops at 1, 2, 3
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }
    }
}
