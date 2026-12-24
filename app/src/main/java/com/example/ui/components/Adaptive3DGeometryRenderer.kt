package com.example.ui.components

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.example.data.ai.Connection3D
import com.example.data.ai.ConnectionStyle3D
import com.example.data.ai.Layer3D
import com.example.data.ai.MotionType
import com.example.data.ai.Node3D
import com.example.data.ai.Shape3D
import com.example.data.ai.SvgPathStroke
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure 3D projection math & domain-specific volumetric Canvas renderer for the Adaptive 3D Learning Engine.
 * Supports 21 domain-authentic shapes across Biology, Anatomy, Chemistry, Physics, and Geometry,
 * plus cross-section cutaway slicing, chemical bond orders (1/2/3), 3D force vectors, and 2D SVG fallback.
 */
internal data class Projected3DNode(
    val node: Node3D,
    val screenX: Float,
    val screenY: Float,
    val depth: Float,
    val screenRadius: Float,
    val perspectiveScale: Float
)

internal fun projectPoint3D(
    x: Float,
    y: Float,
    z: Float,
    yawRad: Double,
    pitchRad: Double,
    centerX: Float,
    centerY: Float,
    baseScale: Float,
    panOffset: Offset = Offset.Zero
): Triple<Float, Float, Float> {
    val rx = x * cos(yawRad) - z * sin(yawRad)
    val rz1 = x * sin(yawRad) + z * cos(yawRad)
    val ry = y * cos(pitchRad) - rz1 * sin(pitchRad)
    val rz = y * sin(pitchRad) + rz1 * cos(pitchRad)
    val cameraDist = 3.55f
    val perspective = cameraDist / (cameraDist - rz.toFloat()).coerceAtLeast(0.85f)
    val sx = centerX + panOffset.x + rx.toFloat() * baseScale * perspective
    val sy = centerY + panOffset.y - ry.toFloat() * baseScale * perspective
    return Triple(sx, sy, rz.toFloat())
}

/**
 * Front-to-back 3D Canvas hit-testing: checks projected nodes from nearest depth to farthest
 * and returns the ID of the tapped 3D component (with an accessible 14px touch halo).
 */
internal fun findTappedNodeId(
    tapOffset: Offset,
    projectedNodes: List<Projected3DNode>
): String? {
    for (proj in projectedNodes.asReversed()) {
        val hitRadius = (proj.screenRadius * maxOf(proj.node.scaleX, proj.node.scaleY) + 14f).coerceAtLeast(24f)
        val dx = tapOffset.x - proj.screenX
        val dy = tapOffset.y - proj.screenY
        if (dx * dx + dy * dy <= hitRadius * hitRadius) {
            return proj.node.id
        }
    }
    return null
}

/**
 * Projects a soft ground-plane drop shadow on the reference floor (y = -0.92f) directly beneath each 3D node
 * to give clear spatial height and depth cues.
 */
internal fun DrawScope.drawNodeGroundShadow(
    proj: Projected3DNode,
    yawRad: Double,
    pitchRad: Double,
    cx: Float,
    cy: Float,
    baseScale: Float,
    panOffset: Offset,
    isFocused: Boolean
) {
    val node = proj.node
    val (gx, gy, _) = projectPoint3D(
        x = node.x,
        y = -0.92f,
        z = node.z,
        yawRad = yawRad,
        pitchRad = pitchRad,
        centerX = cx,
        centerY = cy,
        baseScale = baseScale,
        panOffset = panOffset
    )
    val shadowRx = (proj.screenRadius * node.scaleX * 0.85f).coerceIn(10f, 80f)
    val shadowRy = (shadowRx * 0.36f).coerceIn(4f, 32f)
    val shadowAlpha = if (isFocused) 0.34f else 0.18f
    drawOval(
        brush = Brush.radialGradient(
            colors = listOf(
                if (isFocused) Color(0xFFFBBF24).copy(alpha = shadowAlpha) else Color.Black.copy(alpha = shadowAlpha),
                Color.Transparent
            ),
            center = Offset(gx, gy),
            radius = shadowRx * 1.2f
        ),
        topLeft = Offset(gx - shadowRx, gy - shadowRy),
        size = Size(shadowRx * 2f, shadowRy * 2f)
    )
}

internal fun resolveNodeMotionOffset(
    node: Node3D,
    animPhase: Float,
    animateMotion: Boolean
): Triple<Float, Float, Float> {
    if (!animateMotion) return Triple(0f, 0f, 0f)
    val angle = animPhase * 2.0 * PI
    return when (node.motionType) {
        MotionType.OSCILLATE -> Triple(0f, (sin(angle) * 0.045).toFloat(), 0f)
        MotionType.ORBIT -> Triple(
            (cos(angle) * 0.06).toFloat(),
            (sin(angle) * 0.03).toFloat(),
            (sin(angle) * 0.06).toFloat()
        )
        MotionType.FLOW -> Triple((sin(angle) * 0.035).toFloat(), 0f, 0f)
        else -> Triple(0f, 0f, 0f)
    }
}

internal fun resolveNodeColor(colorRole: String): Color = when (colorRole.uppercase()) {
    "PRIMARY" -> Color(0xFF65D5F5)
    "SECONDARY" -> Color(0xFF34D399)
    "ACCENT" -> Color(0xFFFBBF24)
    "ALERT" -> Color(0xFFFB7185)
    "NEUTRAL" -> Color(0xFF9FB8DA)
    else -> Color(0xFF65D5F5)
}

internal fun DrawScope.draw3DReferenceGrid(
    yawRad: Double,
    pitchRad: Double,
    cx: Float,
    cy: Float,
    baseScale: Float,
    panOffset: Offset
) {
    val gridColor = Color.White.copy(alpha = 0.075f)
    val yFloor = -0.92f
    for (step in -3..3) {
        val v = step * 0.36f
        val (x1, y1, _) = projectPoint3D(-1.08f, yFloor, v, yawRad, pitchRad, cx, cy, baseScale, panOffset)
        val (x2, y2, _) = projectPoint3D(1.08f, yFloor, v, yawRad, pitchRad, cx, cy, baseScale, panOffset)
        drawLine(gridColor, Offset(x1, y1), Offset(x2, y2), strokeWidth = 1.1f)

        val (x3, y3, _) = projectPoint3D(v, yFloor, -1.08f, yawRad, pitchRad, cx, cy, baseScale, panOffset)
        val (x4, y4, _) = projectPoint3D(v, yFloor, 1.08f, yawRad, pitchRad, cx, cy, baseScale, panOffset)
        drawLine(gridColor, Offset(x3, y3), Offset(x4, y4), strokeWidth = 1.1f)
    }

    // Subtle 3D axis indicator in bottom-left corner
    val axOrigin = Offset(34f, size.height - 34f)
    val axisLen = 20f
    val (xx, xy, _) = projectPoint3D(1f, 0f, 0f, yawRad, pitchRad, axOrigin.x, axOrigin.y, axisLen)
    val (yx, yy, _) = projectPoint3D(0f, 1f, 0f, yawRad, pitchRad, axOrigin.x, axOrigin.y, axisLen)
    val (zx, zy, _) = projectPoint3D(0f, 0f, 1f, yawRad, pitchRad, axOrigin.x, axOrigin.y, axisLen)
    drawLine(Color(0xFFFB7185).copy(alpha = 0.8f), axOrigin, Offset(xx, xy), strokeWidth = 2.2f, cap = StrokeCap.Round)
    drawLine(Color(0xFF34D399).copy(alpha = 0.8f), axOrigin, Offset(yx, yy), strokeWidth = 2.2f, cap = StrokeCap.Round)
    drawLine(Color(0xFF2788E8).copy(alpha = 0.85f), axOrigin, Offset(zx, zy), strokeWidth = 2.2f, cap = StrokeCap.Round)
}

internal fun DrawScope.draw3DConnection(
    conn: Connection3D,
    from: Projected3DNode,
    to: Projected3DNode,
    animPhase: Float,
    animateMotion: Boolean,
    isHighlighted: Boolean
) {
    val start = Offset(from.screenX, from.screenY)
    val end = Offset(to.screenX, to.screenY)
    val dx = end.x - start.x
    val dy = end.y - start.y
    val dist = sqrt(dx * dx + dy * dy).coerceAtLeast(1f)
    val nx = -dy / dist
    val ny = dx / dist

    when (conn.style) {
        ConnectionStyle3D.CHEMICAL_BOND -> {
            val bondColor = if (isHighlighted) Color(0xFFFDE68A) else Color(0xFFE2E8F0).copy(alpha = 0.88f)
            val offsets = when (conn.bondOrder) {
                2 -> listOf(-4.5f, 4.5f)
                3 -> listOf(-7.5f, 0f, 7.5f)
                else -> listOf(0f)
            }
            offsets.forEach { off ->
                val s = Offset(start.x + nx * off, start.y + ny * off)
                val e = Offset(end.x + nx * off, end.y + ny * off)
                drawLine(bondColor, s, e, strokeWidth = if (conn.bondOrder == 1) 4.6f else 3.0f, cap = StrokeCap.Round)
            }
        }

        ConnectionStyle3D.FORCE_VECTOR -> {
            val vecColor = if (isHighlighted) Color(0xFFFBBF24) else Color(0xFFFB7185)
            drawLine(vecColor, start, end, strokeWidth = 5f, cap = StrokeCap.Round)
            drawArrowHead(end, atan2(dy, dx), 15f, vecColor)
        }

        ConnectionStyle3D.STRUCTURAL -> {
            drawLine(
                color = Color.White.copy(alpha = if (isHighlighted) 0.72f else 0.34f),
                start = start,
                end = end,
                strokeWidth = if (isHighlighted) 3.2f else 2.2f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 7f)),
                cap = StrokeCap.Round
            )
        }

        ConnectionStyle3D.FLOW -> {
            val lineColor = if (isHighlighted) Color(0xFFFBBF24).copy(alpha = 0.9f)
            else Color(0xFF65D5F5).copy(alpha = 0.55f)
            drawLine(lineColor, start, end, strokeWidth = if (isHighlighted) 4.2f else 2.8f, cap = StrokeCap.Round)
            // Direction arrow near target
            val tipT = 0.78f
            val tip = Offset(start.x + dx * tipT, start.y + dy * tipT)
            drawArrowHead(tip, atan2(dy, dx), 11f, lineColor)

            if (conn.animatedFlow && animateMotion) {
                for (p in 0 until 2) {
                    val t = (animPhase + p * 0.5f) % 1f
                    val px = start.x + dx * t
                    val py = start.y + dy * t
                    drawCircle(Color(0xFF38BDF8).copy(alpha = 0.38f), radius = 8.5f, center = Offset(px, py))
                    drawCircle(Color.White, radius = 3.8f, center = Offset(px, py))
                }
            }
        }
    }
}

internal fun DrawScope.drawDomain3DNode(
    proj: Projected3DNode,
    isFocused: Boolean,
    crossSectionRatio: Float,
    animPhase: Float,
    animateMotion: Boolean,
    yawRad: Double
) {
    val node = proj.node
    val baseColor = resolveNodeColor(node.colorRole)
    val pulseFactor = if (animateMotion && node.motionType == MotionType.PULSE) {
        1f + (sin(animPhase * 2.0 * PI) * 0.08).toFloat()
    } else 1f

    val rx = proj.screenRadius * node.scaleX * pulseFactor
    val ry = proj.screenRadius * node.scaleY * pulseFactor
    val center = Offset(proj.screenX, proj.screenY)

    // Cutaway slicing dynamically reduces opacity & opens an arc on OUTER_SHELL nodes
    val effectiveAlpha = if (node.layer == Layer3D.OUTER_SHELL) {
        (node.opacity * (1f - crossSectionRatio * 0.72f)).coerceIn(0.14f, 0.92f)
    } else {
        node.opacity.coerceIn(0.35f, 1f)
    }

    if (isFocused) {
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFFFBBF24).copy(alpha = 0.42f), Color.Transparent),
                center = center,
                radius = maxOf(rx, ry) * 1.65f
            ),
            radius = maxOf(rx, ry) * 1.65f,
            center = center
        )
    }

    // Depth cueing: foreground nodes (higher depth) get slightly brighter lighting contrast
    val depthShadeFactor = ((proj.depth + 1.2f) / 2.4f).coerceIn(0f, 1f)
    val lightOrigin = Offset(center.x - rx * 0.34f, center.y - ry * 0.34f)
    val sphereBrush = Brush.radialGradient(
        colors = listOf(
            Color.White.copy(alpha = (0.82f + 0.14f * depthShadeFactor) * effectiveAlpha),
            baseColor.copy(alpha = effectiveAlpha),
            baseColor.copy(alpha = (0.52f + 0.18f * depthShadeFactor) * effectiveAlpha).darken(0.50f - 0.12f * depthShadeFactor)
        ),
        center = lightOrigin,
        radius = maxOf(rx, ry) * 1.45f
    )

    when (node.shape) {
        Shape3D.CELL_MEMBRANE -> {
            // Double phospholipid bilayer cutaway shell
            val sweep = 360f - (crossSectionRatio * 155f)
            val startAngle = -35f + (crossSectionRatio * 45f)
            drawArc(
                color = baseColor.copy(alpha = effectiveAlpha * 0.45f),
                startAngle = startAngle,
                sweepAngle = sweep,
                useCenter = crossSectionRatio > 0.1f,
                topLeft = Offset(center.x - rx * 1.15f, center.y - ry * 1.05f),
                size = Size(rx * 2.3f, ry * 2.1f)
            )
            // Outer & inner bilayer membranes
            drawArc(
                color = baseColor.copy(alpha = (effectiveAlpha + 0.35f).coerceAtMost(0.95f)),
                startAngle = startAngle,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = Offset(center.x - rx * 1.15f, center.y - ry * 1.05f),
                size = Size(rx * 2.3f, ry * 2.1f),
                style = Stroke(width = 4.2f, cap = StrokeCap.Round)
            )
            drawArc(
                color = Color(0xFFFDE68A).copy(alpha = 0.72f),
                startAngle = startAngle,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = Offset(center.x - rx * 1.04f, center.y - ry * 0.94f),
                size = Size(rx * 2.08f, ry * 1.88f),
                style = Stroke(width = 2.0f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f)))
            )
        }

        Shape3D.NUCLEUS -> {
            // Double nuclear envelope with pores + inner nucleolus
            drawCircle(brush = sphereBrush, radius = rx, center = center)
            drawCircle(
                color = Color.White.copy(alpha = 0.65f),
                radius = rx,
                center = center,
                style = Stroke(width = 2.6f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(9f, 5f)))
            )
            // Nucleolus core
            drawCircle(
                color = baseColor.darken(0.55f).copy(alpha = 0.92f),
                radius = rx * 0.42f,
                center = Offset(center.x + rx * 0.14f, center.y - ry * 0.08f)
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.45f),
                radius = rx * 0.14f,
                center = Offset(center.x + rx * 0.04f, center.y - ry * 0.18f)
            )
        }

        Shape3D.MITOCHONDRION -> {
            // Bean-shaped capsule with inner cristae zig-zag folds
            val w = rx * 2.35f
            val h = ry * 1.35f
            val topLeft = Offset(center.x - w / 2f, center.y - h / 2f)
            drawRoundRect(
                brush = Brush.linearGradient(
                    colors = listOf(baseColor.copy(alpha = 0.95f), baseColor.darken(0.42f)),
                    start = topLeft,
                    end = Offset(topLeft.x + w, topLeft.y + h)
                ),
                topLeft = topLeft,
                size = Size(w, h),
                cornerRadius = CornerRadius(h / 2f, h / 2f)
            )
            // Inner cristae ribbon
            val cristae = Path().apply {
                val left = center.x - w * 0.36f
                val right = center.x + w * 0.36f
                val steps = 6
                val dx = (right - left) / steps
                moveTo(left, center.y)
                for (i in 0 until steps) {
                    val xMid = left + dx * (i + 0.5f)
                    val xNext = left + dx * (i + 1f)
                    val peakY = if (i % 2 == 0) center.y - h * 0.28f else center.y + h * 0.28f
                    quadraticTo(xMid, peakY, xNext, center.y)
                }
            }
            drawPath(
                path = cristae,
                color = Color(0xFFFEF3C7).copy(alpha = 0.92f),
                style = Stroke(width = 2.6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }

        Shape3D.HELIX -> {
            // 3D Double Helix (DNA / RNA) with paired strands & base-pair rungs
            val halfH = ry * 1.75f
            val ampX = rx * 0.78f
            val phaseShift = yawRad.toFloat() + if (animateMotion) animPhase * (2f * PI.toFloat()) else 0f
            val strand1 = Path()
            val strand2 = Path()
            val segments = 24
            for (i in 0..segments) {
                val t = i / segments.toFloat()
                val py = (center.y - halfH) + (2f * halfH * t)
                val theta = t * 3.2f * PI.toFloat() + phaseShift
                val x1 = center.x + sin(theta) * ampX
                val x2 = center.x - sin(theta) * ampX
                if (i == 0) {
                    strand1.moveTo(x1, py)
                    strand2.moveTo(x2, py)
                } else {
                    strand1.lineTo(x1, py)
                    strand2.lineTo(x2, py)
                }
                // Draw base-pair rungs every 3 steps
                if (i % 3 == 1 && i < segments) {
                    drawLine(
                        color = Color(0xFFFDE68A).copy(alpha = 0.85f),
                        start = Offset(x1, py),
                        end = Offset(x2, py),
                        strokeWidth = 2.4f,
                        cap = StrokeCap.Round
                    )
                }
            }
            drawPath(strand1, color = baseColor, style = Stroke(width = 4.2f, cap = StrokeCap.Round))
            drawPath(strand2, color = Color(0xFF34D399), style = Stroke(width = 4.2f, cap = StrokeCap.Round))
        }

        Shape3D.ORGAN_CHAMBER -> {
            // Multi-chamber cutaway anatomical organ silhouette
            val w = rx * 2.15f
            val h = ry * 2.25f
            val outerPath = Path().apply {
                moveTo(center.x, center.y - h * 0.48f)
                cubicTo(center.x + w * 0.58f, center.y - h * 0.45f, center.x + w * 0.55f, center.y + h * 0.25f, center.x, center.y + h * 0.5f)
                cubicTo(center.x - w * 0.55f, center.y + h * 0.25f, center.x - w * 0.58f, center.y - h * 0.45f, center.x, center.y - h * 0.48f)
                close()
            }
            drawPath(
                path = outerPath,
                brush = Brush.radialGradient(
                    colors = listOf(baseColor.copy(alpha = effectiveAlpha), baseColor.darken(0.45f).copy(alpha = effectiveAlpha)),
                    center = lightOrigin,
                    radius = w
                )
            )
            drawPath(outerPath, color = Color.White.copy(alpha = 0.65f), style = Stroke(width = 2.4f))
            // Septum / internal chamber walls revealed cleanly on cutaway
            val wallAlpha = (0.45f + crossSectionRatio * 0.5f).coerceAtMost(0.95f)
            drawLine(
                color = Color(0xFFFEF3C7).copy(alpha = wallAlpha),
                start = Offset(center.x, center.y - h * 0.34f),
                end = Offset(center.x, center.y + h * 0.38f),
                strokeWidth = 2.6f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = Color(0xFFFEF3C7).copy(alpha = wallAlpha * 0.85f),
                start = Offset(center.x - w * 0.34f, center.y),
                end = Offset(center.x + w * 0.34f, center.y),
                strokeWidth = 2.2f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 4f))
            )
        }

        Shape3D.VESSEL_TUBE -> {
            // Curved anatomical vessel / airway / axon conduit with specular highlight
            val w = rx * 2.3f
            val h = ry * 1.15f
            val tube = Path().apply {
                moveTo(center.x - w * 0.5f, center.y + h * 0.25f)
                cubicTo(
                    center.x - w * 0.15f, center.y - h * 0.55f,
                    center.x + w * 0.15f, center.y + h * 0.55f,
                    center.x + w * 0.5f, center.y - h * 0.25f
                )
            }
            drawPath(tube, color = baseColor.darken(0.35f).copy(alpha = effectiveAlpha), style = Stroke(width = (ry * 0.62f).coerceIn(10f, 26f), cap = StrokeCap.Round))
            drawPath(tube, color = baseColor.copy(alpha = effectiveAlpha), style = Stroke(width = (ry * 0.42f).coerceIn(7f, 18f), cap = StrokeCap.Round))
            drawPath(tube, color = Color.White.copy(alpha = 0.45f), style = Stroke(width = 2.4f, cap = StrokeCap.Round))
        }

        Shape3D.TISSUE_LAYER -> {
            // Perspective slab / stratified anatomical tissue sheet
            val w = rx * 2.4f
            val d = ry * 0.62f
            val thick = ry * 0.36f
            val topFace = Path().apply {
                moveTo(center.x, center.y - d)
                lineTo(center.x + w * 0.5f, center.y)
                lineTo(center.x, center.y + d)
                lineTo(center.x - w * 0.5f, center.y)
                close()
            }
            val sideFace = Path().apply {
                moveTo(center.x - w * 0.5f, center.y)
                lineTo(center.x, center.y + d)
                lineTo(center.x + w * 0.5f, center.y)
                lineTo(center.x + w * 0.5f, center.y + thick)
                lineTo(center.x, center.y + d + thick)
                lineTo(center.x - w * 0.5f, center.y + thick)
                close()
            }
            drawPath(sideFace, color = baseColor.darken(0.4f).copy(alpha = effectiveAlpha))
            drawPath(topFace, color = baseColor.copy(alpha = effectiveAlpha))
            drawPath(topFace, color = Color.White.copy(alpha = 0.55f), style = Stroke(width = 1.8f))
        }

        Shape3D.ATOM_SPHERE -> {
            // CPK glossy 3D atomic sphere + tilted electron orbital rings
            val orbitAngle = if (animateMotion) animPhase * 2f * PI.toFloat() else 0.7f
            drawOval(
                color = baseColor.copy(alpha = 0.42f),
                topLeft = Offset(center.x - rx * 1.42f, center.y - ry * 0.52f),
                size = Size(rx * 2.84f, ry * 1.04f),
                style = Stroke(width = 1.9f)
            )
            drawCircle(brush = sphereBrush, radius = rx * 0.88f, center = center)
            // Orbiting electron dot
            val ex = center.x + cos(orbitAngle) * rx * 1.42f
            val ey = center.y + sin(orbitAngle) * ry * 0.52f
            drawCircle(Color(0xFFFDE68A), radius = 4.2f, center = Offset(ex, ey))
        }

        Shape3D.ORBITAL_LOBE -> {
            // Quantum p/d dumbbell electron cloud lobes
            val lobeR = rx * 0.78f
            val topCenter = Offset(center.x, center.y - lobeR * 0.85f)
            val botCenter = Offset(center.x, center.y + lobeR * 0.85f)
            drawOval(
                brush = Brush.radialGradient(listOf(baseColor.copy(alpha = 0.92f), baseColor.copy(alpha = 0.25f)), center = topCenter, radius = lobeR * 1.2f),
                topLeft = Offset(topCenter.x - lobeR * 0.75f, topCenter.y - lobeR),
                size = Size(lobeR * 1.5f, lobeR * 2f)
            )
            drawOval(
                brush = Brush.radialGradient(listOf(Color(0xFFFB7185).copy(alpha = 0.92f), Color(0xFFFB7185).copy(alpha = 0.25f)), center = botCenter, radius = lobeR * 1.2f),
                topLeft = Offset(botCenter.x - lobeR * 0.75f, botCenter.y - lobeR),
                size = Size(lobeR * 1.5f, lobeR * 2f)
            )
            drawCircle(Color.White, radius = 4.5f, center = center)
        }

        Shape3D.VECTOR_ARROW -> {
            // 3D Force / Field / Velocity Vector Shaft + Cone Tip
            val shaftStart = Offset(center.x - rx * 0.85f, center.y + ry * 0.65f)
            val shaftEnd = Offset(center.x + rx * 0.85f, center.y - ry * 0.65f)
            drawLine(baseColor, shaftStart, shaftEnd, strokeWidth = 7.5f, cap = StrokeCap.Round)
            drawArrowHead(shaftEnd, atan2(shaftEnd.y - shaftStart.y, shaftEnd.x - shaftStart.x), 18f, baseColor)
        }

        Shape3D.FIELD_LINES -> {
            // Curved magnetic/electric dipole flux loops
            for (ring in 1..3) {
                val rw = rx * (0.65f + ring * 0.42f)
                val rh = ry * (0.45f + ring * 0.36f)
                drawOval(
                    color = baseColor.copy(alpha = (0.95f - ring * 0.2f).coerceAtLeast(0.3f)),
                    topLeft = Offset(center.x - rw, center.y - rh),
                    size = Size(rw * 2f, rh * 2f),
                    style = Stroke(width = 2.4f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f), phase = if (animateMotion) animPhase * 32f else 0f))
                )
            }
            drawCircle(baseColor, radius = rx * 0.25f, center = center)
        }

        Shape3D.WAVE_SURFACE -> {
            // Animated 3D transverse wave
            val w = rx * 2.6f
            val amp = ry * 0.82f
            val wavePhase = if (animateMotion) animPhase * 2f * PI.toFloat() else 0f
            val path = Path()
            val steps = 28
            for (i in 0..steps) {
                val t = i / steps.toFloat()
                val px = center.x - w / 2f + w * t
                val py = center.y - sin(t * 3.5f * PI.toFloat() - wavePhase) * amp
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            drawLine(Color.White.copy(alpha = 0.28f), Offset(center.x - w / 2f, center.y), Offset(center.x + w / 2f, center.y), strokeWidth = 1.5f)
            drawPath(path, color = baseColor, style = Stroke(width = 4.4f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }

        Shape3D.SPRING_COIL -> {
            // Helical spring / solenoid coil
            val w = rx * 2.2f
            val amp = ry * 0.65f
            val stretch = if (animateMotion) 1f + sin(animPhase * 2f * PI.toFloat()) * 0.14f else 1f
            val coil = Path()
            val loops = 5
            val totalPts = loops * 8
            for (i in 0..totalPts) {
                val t = i / totalPts.toFloat()
                val px = center.x - (w * stretch) / 2f + (w * stretch) * t
                val py = center.y + sin(t * loops * 2f * PI.toFloat()) * amp
                if (i == 0) coil.moveTo(px, py) else coil.lineTo(px, py)
            }
            drawPath(coil, color = baseColor, style = Stroke(width = 3.8f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }

        Shape3D.CONE -> {
            val conePath = Path().apply {
                moveTo(center.x, center.y - ry * 1.25f)
                lineTo(center.x + rx, center.y + ry * 0.85f)
                lineTo(center.x - rx, center.y + ry * 0.85f)
                close()
            }
            drawPath(conePath, brush = Brush.linearGradient(listOf(baseColor, baseColor.darken(0.45f))))
            drawOval(
                color = baseColor.darken(0.25f),
                topLeft = Offset(center.x - rx, center.y + ry * 0.55f),
                size = Size(rx * 2f, ry * 0.6f)
            )
            drawPath(conePath, color = Color.White.copy(alpha = 0.55f), style = Stroke(width = 1.8f))
        }

        Shape3D.PYRAMID -> {
            val apex = Offset(center.x, center.y - ry * 1.25f)
            val left = Offset(center.x - rx * 1.05f, center.y + ry * 0.65f)
            val front = Offset(center.x + rx * 0.15f, center.y + ry * 1.05f)
            val right = Offset(center.x + rx * 1.05f, center.y + ry * 0.55f)
            val leftFace = Path().apply { moveTo(apex.x, apex.y); lineTo(left.x, left.y); lineTo(front.x, front.y); close() }
            val rightFace = Path().apply { moveTo(apex.x, apex.y); lineTo(front.x, front.y); lineTo(right.x, right.y); close() }
            drawPath(leftFace, color = baseColor.copy(alpha = effectiveAlpha))
            drawPath(rightFace, color = baseColor.darken(0.35f).copy(alpha = effectiveAlpha))
            drawPath(leftFace, color = Color.White.copy(alpha = 0.6f), style = Stroke(width = 1.8f))
            drawPath(rightFace, color = Color.White.copy(alpha = 0.45f), style = Stroke(width = 1.8f))
        }

        Shape3D.PRISM -> {
            val w = rx * 1.1f
            val h = ry * 1.35f
            val dx = rx * 0.45f
            val dy = -ry * 0.35f
            val frontTri = Path().apply {
                moveTo(center.x - dx * 0.5f, center.y - h * 0.55f)
                lineTo(center.x + w * 0.65f - dx * 0.5f, center.y + h * 0.65f)
                lineTo(center.x - w * 0.95f, center.y + h * 0.65f)
                close()
            }
            val sideQuad = Path().apply {
                moveTo(center.x - dx * 0.5f, center.y - h * 0.55f)
                lineTo(center.x - dx * 0.5f + dx, center.y - h * 0.55f + dy)
                lineTo(center.x + w * 0.65f + dx * 0.5f, center.y + h * 0.65f + dy)
                lineTo(center.x + w * 0.65f - dx * 0.5f, center.y + h * 0.65f)
                close()
            }
            drawPath(sideQuad, color = baseColor.darken(0.32f).copy(alpha = effectiveAlpha))
            drawPath(frontTri, color = baseColor.copy(alpha = effectiveAlpha))
            drawPath(frontTri, color = Color.White.copy(alpha = 0.6f), style = Stroke(width = 1.8f))
            drawPath(sideQuad, color = Color.White.copy(alpha = 0.45f), style = Stroke(width = 1.8f))
        }

        Shape3D.CUBOID -> {
            val w = rx * 1.55f
            val h = ry * 1.45f
            val ox = rx * 0.42f
            val oy = -ry * 0.36f
            val topFace = Path().apply {
                moveTo(center.x - w / 2f, center.y - h / 2f)
                lineTo(center.x - w / 2f + ox, center.y - h / 2f + oy)
                lineTo(center.x + w / 2f + ox, center.y - h / 2f + oy)
                lineTo(center.x + w / 2f, center.y - h / 2f)
                close()
            }
            val rightFace = Path().apply {
                moveTo(center.x + w / 2f, center.y - h / 2f)
                lineTo(center.x + w / 2f + ox, center.y - h / 2f + oy)
                lineTo(center.x + w / 2f + ox, center.y + h / 2f + oy)
                lineTo(center.x + w / 2f, center.y + h / 2f)
                close()
            }
            drawPath(topFace, color = baseColor.copy(alpha = effectiveAlpha))
            drawPath(rightFace, color = baseColor.darken(0.38f).copy(alpha = effectiveAlpha))
            drawRect(
                color = baseColor.darken(0.14f).copy(alpha = effectiveAlpha),
                topLeft = Offset(center.x - w / 2f, center.y - h / 2f),
                size = Size(w, h)
            )
            drawRect(
                color = Color.White.copy(alpha = 0.55f),
                topLeft = Offset(center.x - w / 2f, center.y - h / 2f),
                size = Size(w, h),
                style = Stroke(width = 1.8f)
            )
        }

        Shape3D.CYLINDER -> {
            val w = rx * 1.45f
            val h = ry * 1.85f
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(baseColor.darken(0.35f), baseColor, baseColor.darken(0.4f)),
                    startX = center.x - w / 2f,
                    endX = center.x + w / 2f
                ),
                topLeft = Offset(center.x - w / 2f, center.y - h / 2f),
                size = Size(w, h)
            )
            drawOval(
                color = baseColor.darken(0.25f),
                topLeft = Offset(center.x - w / 2f, center.y + h / 2f - ry * 0.35f),
                size = Size(w, ry * 0.7f)
            )
            drawOval(
                color = baseColor.copy(alpha = 0.95f),
                topLeft = Offset(center.x - w / 2f, center.y - h / 2f - ry * 0.35f),
                size = Size(w, ry * 0.7f)
            )
            drawOval(
                color = Color.White.copy(alpha = 0.65f),
                topLeft = Offset(center.x - w / 2f, center.y - h / 2f - ry * 0.35f),
                size = Size(w, ry * 0.7f),
                style = Stroke(width = 1.8f)
            )
        }

        Shape3D.TORUS -> {
            drawOval(
                color = baseColor.darken(0.35f).copy(alpha = effectiveAlpha),
                topLeft = Offset(center.x - rx * 1.2f, center.y - ry * 0.72f),
                size = Size(rx * 2.4f, ry * 1.44f),
                style = Stroke(width = (rx * 0.42f).coerceIn(7f, 18f))
            )
            drawOval(
                color = baseColor.copy(alpha = effectiveAlpha),
                topLeft = Offset(center.x - rx * 1.2f, center.y - ry * 0.72f),
                size = Size(rx * 2.4f, ry * 1.44f),
                style = Stroke(width = (rx * 0.24f).coerceIn(4f, 11f))
            )
        }

        Shape3D.ELLIPSOID -> {
            drawOval(
                brush = sphereBrush,
                topLeft = Offset(center.x - rx * 1.35f, center.y - ry * 0.85f),
                size = Size(rx * 2.7f, ry * 1.7f)
            )
            drawOval(
                color = Color.White.copy(alpha = 0.5f),
                topLeft = Offset(center.x - rx * 1.35f, center.y - ry * 0.85f),
                size = Size(rx * 2.7f, ry * 1.7f),
                style = Stroke(width = 1.8f)
            )
        }

        Shape3D.SPHERE -> {
            drawCircle(brush = sphereBrush, radius = rx, center = center)
            drawCircle(
                color = if (isFocused) Color(0xFFFBBF24) else Color.White.copy(alpha = 0.55f),
                radius = rx,
                center = center,
                style = Stroke(width = if (isFocused) 3.4f else 1.8f)
            )
        }
    }

    if (isFocused) {
        drawCircle(
            color = Color(0xFFFBBF24),
            radius = maxOf(rx, ry) + 5.5f,
            center = center,
            style = Stroke(width = 2.4f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)))
        )
    }
}

private fun DrawScope.drawArrowHead(tip: Offset, angleRad: Float, sizePx: Float, color: Color) {
    val spread = 0.46f
    val p1 = Offset(tip.x - sizePx * cos(angleRad - spread), tip.y - sizePx * sin(angleRad - spread))
    val p2 = Offset(tip.x - sizePx * cos(angleRad + spread), tip.y - sizePx * sin(angleRad + spread))
    val path = Path().apply {
        moveTo(tip.x, tip.y)
        lineTo(p1.x, p1.y)
        lineTo(p2.x, p2.y)
        close()
    }
    drawPath(path, color = color)
}

private fun Color.darken(factor: Float): Color {
    val keep = (1f - factor).coerceIn(0f, 1f)
    return Color(red * keep, green * keep, blue * keep, alpha)
}

/**
 * Clean 2D SVG path renderer used when the AI Pedagogical Modality Selector determines
 * that a crisp 2D diagram is superior to a forced 3D model.
 */
internal fun DrawScope.drawFallback2DSvgStrokes(strokes: List<SvgPathStroke>) {
    val sx = size.width / 1000f
    val sy = size.height / 600f
    strokes.forEach { stroke ->
        val color = when (stroke.colorRole) {
            com.example.data.ai.ChalkColorRole.CHALK_YELLOW -> Color(0xFFFDE047)
            com.example.data.ai.ChalkColorRole.CHALK_CYAN -> Color(0xFF38BDF8)
            com.example.data.ai.ChalkColorRole.CHALK_GREEN -> Color(0xFF4ADE80)
            com.example.data.ai.ChalkColorRole.CHALK_CORAL -> Color(0xFFFB7185)
            com.example.data.ai.ChalkColorRole.CHALK_WHITE -> Color(0xFFF8FAFC)
        }
        val path = parseSimpleSvgPath(stroke.d, sx, sy)
        if (stroke.filled) {
            drawPath(path, color = color.copy(alpha = 0.22f))
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(
                width = stroke.strokeWidth.coerceIn(2f, 7f),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
                pathEffect = if (stroke.dashed) PathEffect.dashPathEffect(floatArrayOf(12f, 8f)) else null
            )
        )
    }
}

private fun parseSimpleSvgPath(d: String, sx: Float, sy: Float): Path {
    val path = Path()
    val tokens = Regex("""[MLQCZmlqcz]|-?\d+(?:\.\d+)?""").findAll(d).map { it.value }.toList()
    var i = 0
    var cmd = 'M'
    fun nextFloat(): Float = tokens.getOrNull(i++)?.toFloatOrNull() ?: 0f
    while (i < tokens.size) {
        val tok = tokens[i]
        if (tok.length == 1 && tok[0].isLetter()) {
            cmd = tok[0]
            i++
            if (cmd == 'Z' || cmd == 'z') {
                path.close()
                continue
            }
        }
        when (cmd) {
            'M', 'm' -> {
                val x = nextFloat() * sx
                val y = nextFloat() * sy
                path.moveTo(x, y)
                cmd = 'L'
            }
            'L', 'l' -> {
                val x = nextFloat() * sx
                val y = nextFloat() * sy
                path.lineTo(x, y)
            }
            'Q', 'q' -> {
                val x1 = nextFloat() * sx
                val y1 = nextFloat() * sy
                val x2 = nextFloat() * sx
                val y2 = nextFloat() * sy
                path.quadraticTo(x1, y1, x2, y2)
            }
            'C', 'c' -> {
                val x1 = nextFloat() * sx
                val y1 = nextFloat() * sy
                val x2 = nextFloat() * sx
                val y2 = nextFloat() * sy
                val x3 = nextFloat() * sx
                val y3 = nextFloat() * sy
                path.cubicTo(x1, y1, x2, y2, x3, y3)
            }
            else -> i++
        }
    }
    return path
}
