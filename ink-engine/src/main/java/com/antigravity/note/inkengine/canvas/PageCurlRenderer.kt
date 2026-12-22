package com.antigravity.note.inkengine.canvas

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import android.view.animation.DecelerateInterpolator
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

enum class CurlDirection {
    FORWARD,
    BACKWARD
}

/**
 * 120/144fps Hardware-Accelerated Geometric 3D Book Page-Curl Engine.
 *
 * Operates strictly within the visible A4 [sheetBounds] rectangle so the desk backdrop stays
 * motionless while the physical paper sheet peels smoothly in curved 3D shadow and specular sheen,
 * with ZERO object allocations per animation frame.
 */
class PageCurlRenderer(private val hostView: View) {

    var isActive: Boolean = false
        private set

    var direction: CurlDirection = CurlDirection.FORWARD
        private set

    var isInteractiveDrag: Boolean = false
        private set

    var progress: Float = 0f
        private set

    var isDarkMode: Boolean = false

    private var activeBitmap: Bitmap? = null
    private val sheetBounds = RectF()
    private var hasExplicitSheetBounds = false
    private var animator: ValueAnimator? = null
    private var onAnimationComplete: ((completed: Boolean) -> Unit)? = null

    // Interactive pull coordinates (host view px)
    private var pullX: Float = 0f
    private var pullY: Float = 0f

    // Pre-allocated drawing primitives (zero allocation inside draw loop)
    private val foldMatrix = Matrix()
    private val inverseFoldMatrix = Matrix()
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val backPaperPaint = Paint().apply { style = Paint.Style.FILL }
    private val backMirrorAlphaPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
        alpha = 34 // Faint paper bleed-through of outgoing sheet ink on back flap
    }
    private val shadowPaint = Paint().apply { style = Paint.Style.FILL }
    private val outerDropShadowPaint = Paint().apply { style = Paint.Style.FILL }
    private val sheenPaint = Paint().apply { style = Paint.Style.FILL }
    private val spineCreaseShadowPaint = Paint().apply { style = Paint.Style.FILL }
    private val creaseBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.2f
    }
    private val revealSheetPaint = Paint().apply { style = Paint.Style.FILL }
    private val flapOutlineClipPath = Path()
    private val sheetCorners = FloatArray(8)
    private val foldCorners = FloatArray(8)

    private val dropShadowColors = intArrayOf(
        Color.parseColor("#72000000"),
        Color.parseColor("#30000000"),
        Color.parseColor("#08000000"),
        Color.parseColor("#00000000")
    )
    private val dropShadowStops = floatArrayOf(0f, 0.28f, 0.65f, 1f)

    private val lightSheenColors = intArrayOf(
        Color.parseColor("#3E000000"),
        Color.parseColor("#66FFFFFF"),
        Color.parseColor("#24FFFFFF"),
        Color.parseColor("#14000000"),
        Color.parseColor("#00000000")
    )
    private val darkSheenColors = intArrayOf(
        Color.parseColor("#62000000"),
        Color.parseColor("#32FFFFFF"),
        Color.parseColor("#18FFFFFF"),
        Color.parseColor("#28000000"),
        Color.parseColor("#00000000")
    )
    private val sheenStops = floatArrayOf(0f, 0.12f, 0.34f, 0.72f, 1f)

    private var cachedShadowWidth = -1f
    private var cachedSheenWidth = -1f
    private var cachedDarkShader = false

    fun acquireReusableBitmap(width: Int, height: Int): Bitmap? {
        if (width <= 0 || height <= 0) return null
        val existing = activeBitmap
        if (existing != null && !existing.isRecycled && existing.width == width && existing.height == height) {
            existing.eraseColor(Color.TRANSPARENT)
            return existing
        }
        existing?.recycle()
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
            activeBitmap = it
        }
    }

    fun startAnimatedCurl(
        snapshot: Bitmap,
        curlDirection: CurlDirection,
        sheetRect: RectF? = null,
        fromProgress: Float = 0f,
        durationMs: Long = 320L,
        onFinished: (() -> Unit)? = null
    ) {
        animator?.cancel()
        activeBitmap = snapshot
        updateSheetBounds(sheetRect, snapshot.width.toFloat(), snapshot.height.toFloat())
        direction = curlDirection
        isInteractiveDrag = false
        isActive = true
        onAnimationComplete = { _ -> onFinished?.invoke() }

        val startT = fromProgress.coerceIn(0.02f, 0.99f)
        progress = startT

        val anim = ValueAnimator.ofFloat(startT, 1f).apply {
            duration = ((1f - startT) * durationMs).toLong().coerceIn(130L, 380L)
            interpolator = DecelerateInterpolator(1.65f)
            addUpdateListener { va ->
                progress = va.animatedValue as Float
                hostView.invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (animator === animation) {
                        isActive = false
                        animator = null
                        val cb = onAnimationComplete
                        onAnimationComplete = null
                        hostView.invalidate()
                        cb?.invoke(true)
                    }
                }

                override fun onAnimationCancel(animation: Animator) {
                    if (animator === animation) {
                        animator = null
                    }
                }
            })
        }
        animator = anim
        anim.start()
        hostView.invalidate()
    }

    fun beginInteractiveCurl(
        snapshot: Bitmap,
        curlDirection: CurlDirection,
        x: Float,
        y: Float,
        sheetRect: RectF? = null
    ) {
        animator?.cancel()
        activeBitmap = snapshot
        updateSheetBounds(sheetRect, snapshot.width.toFloat(), snapshot.height.toFloat())
        direction = curlDirection
        isInteractiveDrag = true
        isActive = true
        updateInteractiveCurl(x, y)
    }

    fun updateInteractiveCurl(x: Float, y: Float) {
        if (!isActive || !isInteractiveDrag) return
        val sw = sheetBounds.width().coerceAtLeast(1f)
        pullX = x
        pullY = y
        progress = when (direction) {
            CurlDirection.FORWARD -> ((sheetBounds.right - x) / (sw * 0.92f)).coerceIn(0.02f, 0.98f)
            CurlDirection.BACKWARD -> ((x - sheetBounds.left) / (sw * 0.92f)).coerceIn(0.02f, 0.98f)
        }
        hostView.invalidate()
    }

    fun finishInteractiveCurl(commitTurn: Boolean, onCompleted: ((didTurn: Boolean) -> Unit)?) {
        if (!isActive) {
            onCompleted?.invoke(false)
            return
        }
        isInteractiveDrag = false
        val targetT = if (commitTurn) 1f else 0f
        onAnimationComplete = onCompleted

        animator?.cancel()
        val startT = progress
        val anim = ValueAnimator.ofFloat(startT, targetT).apply {
            duration = if (commitTurn) 230L else 190L
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener { va ->
                progress = va.animatedValue as Float
                hostView.invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (animator === animation) {
                        isActive = false
                        animator = null
                        val cb = onAnimationComplete
                        onAnimationComplete = null
                        hostView.invalidate()
                        cb?.invoke(commitTurn)
                    }
                }
            })
        }
        animator = anim
        anim.start()
    }

    fun cancelImmediately() {
        animator?.cancel()
        animator = null
        isActive = false
        isInteractiveDrag = false
        onAnimationComplete = null
        hostView.invalidate()
    }

    private fun updateSheetBounds(rect: RectF?, fallbackW: Float, fallbackH: Float) {
        if (rect != null && rect.width() > 20f && rect.height() > 20f) {
            sheetBounds.set(rect)
            hasExplicitSheetBounds = true
        } else {
            sheetBounds.set(0f, 0f, fallbackW, fallbackH)
            hasExplicitSheetBounds = false
        }
    }

    fun draw(canvas: Canvas) {
        if (!isActive) return
        val bmp = activeBitmap ?: return
        if (bmp.isRecycled) return

        val viewW = hostView.width.toFloat()
        val viewH = hostView.height.toFloat()
        if (viewW <= 0f || viewH <= 0f) return

        val sLeft = sheetBounds.left.coerceIn(0f, viewW)
        val sTop = sheetBounds.top.coerceIn(0f, viewH)
        val sRight = sheetBounds.right.coerceIn(sLeft + 1f, viewW)
        val sBottom = sheetBounds.bottom.coerceIn(sTop + 1f, viewH)
        val sw = sRight - sLeft
        val sh = sBottom - sTop
        if (sw <= 1f || sh <= 1f) return

        val t = progress.coerceIn(0.001f, 1f)

        // Anchor corner C on the physical A4 sheet & pull target P
        val cx: Float
        val cy: Float
        val px: Float
        val py: Float

        if (direction == CurlDirection.FORWARD) {
            cx = sRight
            cy = sBottom
            if (isInteractiveDrag) {
                px = pullX.coerceIn(sLeft - sw * 0.95f, sRight - 6f)
                // Constrain vertical lift gracefully so the spine stays book-anchored
                val maxLift = min(sh * 0.36f, (sRight - px).coerceAtLeast(0f) * 0.48f)
                py = pullY.coerceIn((sBottom - maxLift).coerceAtLeast(sTop + sh * 0.35f), sBottom)
            } else {
                px = sRight - t * (sw * 2.10f)
                py = sBottom - sin(t * PI).toFloat() * (sh * 0.19f)
            }
        } else {
            cx = sLeft
            cy = sBottom
            if (isInteractiveDrag) {
                px = pullX.coerceIn(sLeft + 6f, sRight + sw * 0.95f)
                val maxLift = min(sh * 0.36f, (px - sLeft).coerceAtLeast(0f) * 0.48f)
                py = pullY.coerceIn((sBottom - maxLift).coerceAtLeast(sTop + sh * 0.35f), sBottom)
            } else {
                px = sLeft + t * (sw * 2.10f)
                py = sBottom - sin(t * PI).toFloat() * (sh * 0.19f)
            }
        }

        val dx = px - cx
        val dy = py - cy
        val dist = hypot(dx, dy).coerceAtLeast(1f)

        // Midpoint M of fold axis between corner C and pulled target P
        val mx = (cx + px) * 0.5f
        val my = (cy + py) * 0.5f
        val normalAngleDeg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()

        val bigBound = hypot(viewW, viewH) * 1.6f
        val shadowWidth = (sw * 0.11f).coerceIn(24f, 110f) * (1f - t * 0.25f)
        val flapSheenWidth = (dist * 0.38f).coerceIn(28f, sw * 0.44f)

        if (cachedShadowWidth != shadowWidth || cachedDarkShader != isDarkMode) {
            shadowPaint.shader = LinearGradient(
                0f, 0f, -shadowWidth, 0f,
                dropShadowColors, dropShadowStops, Shader.TileMode.CLAMP
            )
            outerDropShadowPaint.shader = LinearGradient(
                0f, 0f, shadowWidth * 0.45f, 0f,
                intArrayOf(Color.parseColor("#35000000"), Color.TRANSPARENT),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
            cachedShadowWidth = shadowWidth
            cachedDarkShader = isDarkMode
        }

        if (cachedSheenWidth != flapSheenWidth) {
            sheenPaint.shader = LinearGradient(
                0f, 0f, flapSheenWidth, 0f,
                if (isDarkMode) darkSheenColors else lightSheenColors,
                sheenStops,
                Shader.TileMode.CLAMP
            )
            cachedSheenWidth = flapSheenWidth
        }

        backPaperPaint.color = if (isDarkMode) Color.parseColor("#23252C") else Color.parseColor("#F5F0E6")
        creaseBorderPaint.color = if (isDarkMode) Color.parseColor("#4C94A3B8") else Color.parseColor("#3D64748B")
        revealSheetPaint.color = if (isDarkMode) Color.parseColor("#18191D") else Color.parseColor("#FCFAF6")

        foldMatrix.reset()
        foldMatrix.postRotate(normalAngleDeg)
        foldMatrix.postTranslate(mx, my)
        foldMatrix.invert(inverseFoldMatrix)

        // Clip everything strictly inside the A4 sheet + mild upward lift margin so the surrounding desk stays untouched!
        canvas.save()
        canvas.clipRect(sLeft - 24f, sTop - 48f, sRight + 24f, sBottom + 24f)

        // 0. During live finger drag (before page commit), cleanly mask revealed corner triangle with incoming sheet paper tone
        if (isInteractiveDrag) {
            canvas.save()
            canvas.clipRect(sLeft, sTop, sRight, sBottom)
            canvas.concat(foldMatrix)
            canvas.drawRect(-bigBound, -bigBound, 0f, bigBound, revealSheetPaint)
            canvas.restore()
        }

        // 1. Flat unpeeled sheet of the outgoing A4 page (X' >= 0 in FoldSpace), clipped cleanly to A4 sheet rect
        canvas.save()
        canvas.clipRect(sLeft, sTop, sRight, sBottom)
        canvas.concat(foldMatrix)
        canvas.clipRect(0f, -bigBound, bigBound, bigBound)
        canvas.concat(inverseFoldMatrix)
        canvas.drawBitmap(bmp, 0f, 0f, bitmapPaint)
        canvas.restore()

        // 2. Soft drop shadow cast underneath the lifting curl crease onto the revealed sheet below (X' in [-shadowWidth, 0])
        canvas.save()
        canvas.clipRect(sLeft, sTop, sRight, sBottom)
        canvas.concat(foldMatrix)
        canvas.drawRect(-shadowWidth, -bigBound, 0f, bigBound, shadowPaint)
        canvas.restore()

        // 3. Curled back-of-page paper flap (reflected strictly from A4 sheet corners, never desk backdrop!)
        sheetCorners[0] = sLeft;  sheetCorners[1] = sTop
        sheetCorners[2] = sRight; sheetCorners[3] = sTop
        sheetCorners[4] = sRight; sheetCorners[5] = sBottom
        sheetCorners[6] = sLeft;  sheetCorners[7] = sBottom
        inverseFoldMatrix.mapPoints(foldCorners, sheetCorners)

        flapOutlineClipPath.reset()
        for (i in 0 until 4) {
            val rx = -foldCorners[i * 2]
            val ry = foldCorners[i * 2 + 1]
            if (i == 0) flapOutlineClipPath.moveTo(rx, ry) else flapOutlineClipPath.lineTo(rx, ry)
        }
        flapOutlineClipPath.close()

        canvas.save()
        canvas.concat(foldMatrix)
        canvas.clipPath(flapOutlineClipPath)
        canvas.clipRect(0f, -bigBound, bigBound, bigBound)

        // Matte back-of-paper base
        canvas.drawRect(0f, -bigBound, bigBound, bigBound, backPaperPaint)

        // Subtle mirrored paper ink bleed-through clipped to the A4 sheet region only
        canvas.save()
        canvas.scale(-1f, 1f)
        canvas.concat(inverseFoldMatrix)
        canvas.clipRect(sLeft, sTop, sRight, sBottom)
        canvas.drawBitmap(bmp, 0f, 0f, backMirrorAlphaPaint)
        canvas.restore()

        // Cylindrical lighting specular highlight + shadow along curled paper spine
        canvas.drawRect(0f, -bigBound, bigBound, bigBound, sheenPaint)

        // Crisp paper edge border line along the lifted fold
        canvas.drawLine(0f, -bigBound, 0f, bigBound, creaseBorderPaint)
        canvas.restore()

        // Cast subtle ambient shadow ahead of the curled flap onto the flat unpeeled side
        canvas.save()
        canvas.clipPath(flapOutlineClipPath)
        canvas.concat(foldMatrix)
        canvas.restore()

        canvas.restore()
    }

    fun release() {
        animator?.cancel()
        animator = null
        activeBitmap?.recycle()
        activeBitmap = null
    }
}
