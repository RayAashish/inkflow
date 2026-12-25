package com.antigravity.note.inkengine

import com.antigravity.note.inkengine.lasso.LassoMode
import com.antigravity.note.inkengine.lasso.LassoTool
import com.antigravity.note.inkengine.shape.RecognizedShape
import com.antigravity.note.inkengine.shape.ShapeRecognizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class ShapeAndLassoTest {

    private val recognizer = ShapeRecognizer()

    @Test
    fun testStraightLineRecognition() {
        val points = mutableListOf<ShapeRecognizer.Point>()
        for (i in 0..20) {
            points.add(ShapeRecognizer.Point(100f + i * 10f, 200f + i * 5f))
        }

        val result = recognizer.recognize(points)
        assertNotNull("Expected line to be recognized", result)
        assertTrue(result is RecognizedShape.Line)
        val line = result as RecognizedShape.Line
        assertEquals(100f, line.startX, 1f)
        assertEquals(300f, line.endX, 1f)
    }

    @Test
    fun testCircleRecognition() {
        val points = mutableListOf<ShapeRecognizer.Point>()
        val cx = 300f
        val cy = 300f
        val r = 100f
        val steps = 36
        for (i in 0..steps) {
            val angle = 2.0 * PI * i / steps
            // Add slight jitter (mimicking human hand)
            val jitter = if (i % 2 == 0) 2f else -2f
            val x = (cx + (r + jitter) * cos(angle)).toFloat()
            val y = (cy + (r + jitter) * sin(angle)).toFloat()
            points.add(ShapeRecognizer.Point(x, y))
        }

        val result = recognizer.recognize(points)
        assertNotNull("Expected circle to be recognized", result)
        assertTrue("Expected Circle, got $result", result is RecognizedShape.Circle)
        val circle = result as RecognizedShape.Circle
        assertEquals(cx, circle.centerX, 10f)
        assertEquals(cy, circle.centerY, 10f)
        assertEquals(r, circle.radius, 10f)
    }

    @Test
    fun testRectangleRecognition() {
        val points = mutableListOf<ShapeRecognizer.Point>()
        // Top edge
        for (i in 0..10) points.add(ShapeRecognizer.Point(100f + i * 20f, 100f))
        // Right edge
        for (i in 0..10) points.add(ShapeRecognizer.Point(300f, 100f + i * 15f))
        // Bottom edge
        for (i in 0..10) points.add(ShapeRecognizer.Point(300f - i * 20f, 250f))
        // Left edge back to start
        for (i in 0..10) points.add(ShapeRecognizer.Point(100f, 250f - i * 15f))

        val result = recognizer.recognize(points)
        assertNotNull("Expected rectangle to be recognized", result)
        assertTrue("Expected Rectangle, got $result", result is RecognizedShape.Rectangle)
        val rect = result as RecognizedShape.Rectangle
        assertEquals(100f, rect.left, 5f)
        assertEquals(300f, rect.right, 5f)
        assertEquals(100f, rect.top, 5f)
        assertEquals(250f, rect.bottom, 5f)
    }

    @Test
    fun testLassoSelectionLifecycle() {
        val lasso = LassoTool()
        assertEquals(LassoMode.IDLE, lasso.mode)

        lasso.startLasso(50f, 50f)
        assertEquals(LassoMode.SELECTING, lasso.mode)

        lasso.continueLasso(200f, 50f)
        lasso.continueLasso(200f, 200f)
        lasso.continueLasso(50f, 200f)

        // Finish lasso with empty stroke list
        val selected = lasso.finishLasso(emptyList())
        assertEquals(false, selected)
        assertEquals(LassoMode.IDLE, lasso.mode)
    }

    @Test
    fun testLassoTransformDecouplingAndOverlayMatrix() {
        val lasso = LassoTool()
        assertFalse(lasso.isTransformGestureActive)

        // Start transform gesture on BODY via helper
        val bounds = android.graphics.RectF(100f, 100f, 300f, 300f)
        lasso.setTransformStateForTesting(bounds, com.antigravity.note.inkengine.lasso.TransformHandle.BODY)
        assertTrue(lasso.isTransformGestureActive)

        // Drag by +50, +30 (center is 200, 200 -> move to 250, 230)
        var matrixChangeCount = 0
        lasso.onOverlayMatrixChanged = { matrixChangeCount++ }
        lasso.continueLasso(250f, 230f)

        // Verify accumulated deltas and callback notification without mutating stroke coordinates
        assertEquals(50f, lasso.accumulatedDeltaX, 0.001f) // 250 - 200 = 50
        assertEquals(30f, lasso.accumulatedDeltaY, 0.001f) // 230 - 200 = 30
        assertTrue("onOverlayMatrixChanged must be invoked", matrixChangeCount > 0)

        // Finish transform
        lasso.finishTransform()
        assertFalse(lasso.isTransformGestureActive)
    }

    @Test
    fun testSquareRecognitionNotTriangle() {
        val points = mutableListOf<ShapeRecognizer.Point>()
        // Draw a 200x200 square starting from corner
        for (i in 0..10) points.add(ShapeRecognizer.Point(100f + i * 20f, 100f))
        for (i in 0..10) points.add(ShapeRecognizer.Point(300f, 100f + i * 20f))
        for (i in 0..10) points.add(ShapeRecognizer.Point(300f - i * 20f, 300f))
        for (i in 0..10) points.add(ShapeRecognizer.Point(100f, 300f - i * 20f))

        val result = recognizer.recognize(points)
        assertNotNull("Expected shape to be recognized", result)
        assertTrue("Square must NEVER be classified as Triangle! Got: $result", result is RecognizedShape.Square || result is RecognizedShape.Rectangle)
        assertFalse("Square must not be triangle", result is RecognizedShape.Triangle)
    }

    @Test
    fun testTriangleRecognition() {
        val points = mutableListOf<ShapeRecognizer.Point>()
        // Draw equilateral triangle: (200, 100) -> (300, 300) -> (100, 300) -> (200, 100)
        for (i in 0..10) points.add(ShapeRecognizer.Point(200f + i * 10f, 100f + i * 20f))
        for (i in 0..10) points.add(ShapeRecognizer.Point(300f - i * 20f, 300f))
        for (i in 0..10) points.add(ShapeRecognizer.Point(100f + i * 10f, 300f - i * 20f))

        val result = recognizer.recognize(points)
        assertNotNull("Expected triangle to be recognized", result)
        assertTrue("Expected Triangle, got $result", result is RecognizedShape.Triangle)
    }

    @Test
    fun testStarRecognition() {
        val points = mutableListOf<ShapeRecognizer.Point>()
        val cx = 200f
        val cy = 200f
        val outerR = 100f
        val innerR = 40f
        for (i in 0 until 10) {
            val r = if (i % 2 == 0) outerR else innerR
            val a = (i * PI / 5.0 - PI / 2.0).toFloat()
            // Add interpolation between vertices
            val nextR = if ((i + 1) % 2 == 0) outerR else innerR
            val nextA = ((i + 1) * PI / 5.0 - PI / 2.0).toFloat()
            for (s in 0..3) {
                val t = s / 4f
                val curR = r + (nextR - r) * t
                val curA = a + (nextA - a) * t
                points.add(ShapeRecognizer.Point(cx + curR * cos(curA), cy + curR * sin(curA)))
            }
        }

        val result = recognizer.recognize(points)
        assertNotNull("Expected star to be recognized", result)
        assertTrue("Expected Star, got $result", result is RecognizedShape.Star)
        val star = result as RecognizedShape.Star
        assertEquals(5, star.points)
    }

    @Test
    fun testPolylineSpeechBubbleRecognition() {
        val points = mutableListOf<ShapeRecognizer.Point>()
        // Callout bubble with pointer: box with 6 corners
        val corners = listOf(
            Pair(100f, 100f),
            Pair(300f, 100f),
            Pair(300f, 250f),
            Pair(200f, 250f),
            Pair(180f, 300f), // pointer tail
            Pair(160f, 250f),
            Pair(100f, 250f),
            Pair(100f, 100f)
        )
        for (c in 0 until corners.size - 1) {
            val c1 = corners[c]
            val c2 = corners[c + 1]
            for (s in 0..6) {
                val t = s / 7f
                points.add(ShapeRecognizer.Point(c1.first + (c2.first - c1.first) * t, c1.second + (c2.second - c1.second) * t))
            }
        }

        val result = recognizer.recognize(points)
        assertNotNull("Expected callout polyline to be recognized", result)
        assertTrue("Expected Polyline, got $result", result is RecognizedShape.Polyline)
    }

    @Test
    fun testRoundedRectangleRecognition() {
        val points = mutableListOf<ShapeRecognizer.Point>()
        val cx = 400f
        val cy = 300f
        val hw = 140f
        val hh = 75f
        val r = 30f
        val corners = listOf(
            Triple(cx + hw - r, cy + hh - r, 0f),
            Triple(cx - (hw - r), cy + hh - r, (PI / 2.0).toFloat()),
            Triple(cx - (hw - r), cy - (hh - r), PI.toFloat()),
            Triple(cx + hw - r, cy - (hh - r), (1.5 * PI).toFloat())
        )
        for (cIdx in corners.indices) {
            val (ccx, ccy, startAng) = corners[cIdx]
            for (s in 0..8) {
                val a = startAng + (PI.toFloat() * 0.5f) * (s / 8f)
                points.add(ShapeRecognizer.Point(ccx + r * cos(a), ccy + r * sin(a)))
            }
        }
        points.add(points.first())

        val result = recognizer.recognize(points)
        assertNotNull("Expected drawn box to be recognized", result)
        assertTrue(
            "Expected crisp sharp Rectangle/Square (no curvy auto-snap), got $result",
            result is RecognizedShape.Rectangle || result is RecognizedShape.Square
        )
    }

    @Test
    fun testTiltedEllipseRecognition() {
        val points = mutableListOf<ShapeRecognizer.Point>()
        val cx = 500f
        val cy = 400f
        val rx = 140f
        val ry = 70f
        val tilt = Math.toRadians(35.0).toFloat()
        val cosT = cos(tilt)
        val sinT = sin(tilt)
        for (i in 0..40) {
            val a = (2.0 * PI * i / 40.0).toFloat()
            val lx = rx * cos(a)
            val ly = ry * sin(a)
            points.add(ShapeRecognizer.Point(cx + lx * cosT - ly * sinT, cy + lx * sinT + ly * cosT))
        }

        val result = recognizer.recognize(points)
        assertNotNull("Expected tilted ellipse to be recognized", result)
        assertTrue("Expected Ellipse, got $result", result is RecognizedShape.Ellipse)
    }

    @Test
    fun testSnappedPolygonEdgesAreSeparateStraightRightAngledStrokes() {
        // Tilted rectangle (matching Moto Notes / InkFlow side-by-side comparison)
        val rect = RecognizedShape.Rectangle(100f, 200f, 500f, 340f, rotationAngle = Math.toRadians(-22.0).toFloat())
        val rectEdges = recognizer.buildEdgeSegmentsForShape(rect)
        assertEquals("Rectangle must emit 4 separate edge strokes so AndroidX Ink cannot round corners", 4, rectEdges.size)

        val edgeVectors: List<Pair<Float, Float>> = rectEdges.map { (start, end) ->
            val sampled = recognizer.sampleStraightEdgePoints(start, end)
            assertTrue("Edge stroke must have >= 2 collinear inputs", sampled.size >= 2)
            val dx = end.x - start.x
            val dy = end.y - start.y
            val len = kotlin.math.hypot(dx, dy)
            // Every intermediate point must lie strictly on the straight line (0.00px deviation)
            for (pt in sampled) {
                val px = pt.x - start.x
                val py = pt.y - start.y
                val perpDist = kotlin.math.abs(px * dy - py * dx) / len
                assertEquals("Edge point must have zero curve/bowing", 0f, perpDist, 0.01f)
            }
            (dx / len) to (dy / len)
        }
        // Adjacent edges must meet at exact 90° (dot product == 0)
        for (i in 0 until 4) {
            val a = edgeVectors[i]
            val b = edgeVectors[(i + 1) % 4]
            val dot = a.first * b.first + a.second * b.second
            assertEquals("Adjacent rectangle edges must be perpendicular (90 deg)", 0f, dot, 0.001f)
        }

        // Square -> 4 separate straight strokes; Triangle -> 3; Star -> 10; Arrow -> 3 (shaft + 2 barbs)
        assertEquals(4, recognizer.buildEdgeSegmentsForShape(RecognizedShape.Square(200f, 200f, 120f, 0.45f)).size)
        assertEquals(3, recognizer.buildEdgeSegmentsForShape(RecognizedShape.Triangle(100f, 300f, 250f, 80f, 380f, 310f)).size)
        assertEquals(10, recognizer.buildEdgeSegmentsForShape(RecognizedShape.Star(300f, 300f, 100f, 40f, 5)).size)
        assertEquals(
            "Arrow shaft + 2 straight barbs for razor-sharp V tip",
            3,
            recognizer.buildEdgeSegmentsForShape(RecognizedShape.Arrow(0f, 0f, 200f, 100f)).size
        )
    }

    @Test
    fun testTiltedSquareAndRectangleRecognition() {
        val cx = 400f
        val cy = 350f
        val halfW = 140f
        val halfH = 45f
        val tilt = Math.toRadians(-20.0).toFloat()
        val cosT = cos(tilt)
        val sinT = sin(tilt)
        val corners = listOf(
            -halfW to -halfH,
            halfW to -halfH,
            halfW to halfH,
            -halfW to halfH,
            -halfW to -halfH
        ).map { (lx, ly) ->
            ShapeRecognizer.Point(cx + lx * cosT - ly * sinT, cy + lx * sinT + ly * cosT)
        }
        val pts = mutableListOf<ShapeRecognizer.Point>()
        for (i in 0 until corners.size - 1) {
            val a = corners[i]
            val b = corners[i + 1]
            for (s in 0 until 8) {
                val t = s / 8f
                pts.add(ShapeRecognizer.Point(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t))
            }
        }
        pts.add(corners.last())
        val recognized = recognizer.recognize(pts)
        assertNotNull("Expected tilted rectangle to be recognized", recognized)
        assertTrue("Expected Rectangle, got $recognized", recognized is RecognizedShape.Rectangle)

        // Small tilted square with slight finish overshoot (~12px)
        val sqHalf = 42f
        val sqTilt = Math.toRadians(28.0).toFloat()
        val sqCos = cos(sqTilt)
        val sqSin = sin(sqTilt)
        val sqCorners = listOf(-sqHalf to -sqHalf, sqHalf to -sqHalf, sqHalf to sqHalf, -sqHalf to sqHalf, -sqHalf to -sqHalf)
            .map { (lx, ly) -> ShapeRecognizer.Point(500f + lx * sqCos - ly * sqSin, 400f + lx * sqSin + ly * sqCos) }
        val sqPts = mutableListOf<ShapeRecognizer.Point>()
        for (i in 0 until sqCorners.size - 1) {
            val a = sqCorners[i]
            val b = sqCorners[i + 1]
            for (s in 0 until 7) {
                val t = s / 7f
                sqPts.add(ShapeRecognizer.Point(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t))
            }
        }
        // Small finish overshoot past start corner
        sqPts.add(ShapeRecognizer.Point(sqCorners[0].x + 8f * sqCos, sqCorners[0].y + 8f * sqSin))
        val sqRec = recognizer.recognize(sqPts)
        assertNotNull("Expected small tilted square with slight overshoot to be recognized", sqRec)
        assertTrue("Expected Square/Rectangle, got $sqRec", sqRec is RecognizedShape.Square || sqRec is RecognizedShape.Rectangle)
    }
}
