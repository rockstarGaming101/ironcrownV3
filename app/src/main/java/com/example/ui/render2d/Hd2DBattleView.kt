package com.example.ui.render2d

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import com.example.audio.SoundManager
import com.example.model.BattleBiome
import com.example.model.BattleProjectile
import com.example.model.BattleState
import com.example.model.BattleType
import com.example.model.FormationSelection
import com.example.ui.render3d.WorldMath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/**
 * Pure 2D HD Interactive Battlefield View.
 * Renders crisp seamless multi-biome HD terrain, river fords, tournament amphitheaters,
 * siege fortresses, battering rams, twin siege towers, Y-sorted HD warhorses & armored
 * soldiers, arrows/bolts/javelins, steel clash sparks, floating damage pops, and HP bars.
 * Zero OpenGL, zero 3D, zero blood/mud ground decals, zero dust clouds, zero horse jumping.
 */
@Composable
fun Hd2DBattleView(
    battle: BattleState,
    camTarget: Offset,
    userZoom: Float,
    trackingHero: Boolean,
    onUpdateCamera: (target: Offset, zoom: Float, stopTrackingHero: Boolean) -> Unit,
    onTapBattlefield: (Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var viewSize by remember { mutableStateOf(IntSize(2400, 1080)) }
    val painter = remember { Hd2DUnitSpritePainter() }

    val terrainKey = remember(battle.battleType, battle.biome, battle.terrainSeed, battle.arenaWidth, battle.arenaHeight) {
        "${battle.battleType.name}_${battle.biome.name}_${battle.terrainSeed}_${battle.arenaWidth.toInt()}_${battle.arenaHeight.toInt()}"
    }
    var terrainBitmap by remember(terrainKey) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(terrainKey) {
        val built = try {
            withContext(Dispatchers.Default) {
                Hd2DTextureBank.prewarm(context)
                buildBattleTerrainBitmap(context, battle)
            }
        } catch (_: Throwable) {
            null
        }
        terrainBitmap = built
    }

    var animTimeSec by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val startNanos = System.nanoTime()
        while (true) {
            withFrameNanos { now ->
                animTimeSec = ((now - startNanos) / 1_000_000_000.0).toFloat()
            }
        }
    }

    val bmpPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG) }
    val fillPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL } }
    val strokePaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
    }
    val retreatDash = remember { DashPathEffect(floatArrayOf(18f, 14f), 0f) }
    val engineFill = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL } }
    val engineStroke = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f } }
    val dmgPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            textSize = 26f
            setShadowLayer(4f, 1.5f, 1.5f, Color.argb(235, 0, 0, 0))
        }
    }
    val srcRect = remember { Rect() }
    val dstRect = remember { RectF() }

    val latestBattle by rememberUpdatedState(battle)
    val latestTarget by rememberUpdatedState(camTarget)
    val latestZoom by rememberUpdatedState(userZoom)
    val latestTracking by rememberUpdatedState(trackingHero)
    val latestOnUpdateCam by rememberUpdatedState(onUpdateCamera)
    val latestOnTap by rememberUpdatedState(onTapBattlefield)

    fun minCoverPpu(vw: Float, vh: Float, arenaW: Float, arenaH: Float): Float {
        val safeW = arenaW.coerceAtLeast(100f)
        val safeH = arenaH.coerceAtLeast(100f)
        // Small margin guarantees even max ±6px screen shake never reveals an empty border
        return maxOf((vw + 20f) / safeW, (vh + 20f) / safeH).coerceAtLeast(0.1f)
    }

    fun pixelsPerWorldUnit(vw: Float, vh: Float, z: Float, arenaW: Float, arenaH: Float): Float {
        val baseCover = minCoverPpu(vw, vh, arenaW, arenaH)
        return (baseCover * z.coerceIn(1.0f, 2.6f)).coerceAtLeast(baseCover)
    }

    fun clampCamTarget(target: Offset, vw: Float, vh: Float, ppu: Float, arenaW: Float, arenaH: Float): Offset {
        val safeW = arenaW.coerceAtLeast(100f)
        val safeH = arenaH.coerceAtLeast(100f)
        val halfViewW = (vw * 0.5f + 8f) / ppu
        val halfViewH = (vh * 0.5f + 8f) / ppu
        val minX = minOf(halfViewW, safeW * 0.5f)
        val maxX = maxOf(safeW - halfViewW, safeW * 0.5f)
        val minY = minOf(halfViewH, safeH * 0.5f)
        val maxY = maxOf(safeH - halfViewH, safeH * 0.5f)
        return Offset(
            target.x.coerceIn(minX, maxX),
            target.y.coerceIn(minY, maxY)
        )
    }

    // Unified Y-sorted drawables list reused across frames to avoid GC churn
    val drawEntries = remember { ArrayList<SortableDraw>(320) }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .background(androidx.compose.ui.graphics.Color(0xFF283424))
            .onSizeChanged { viewSize = it }
            .pointerInput(Unit) {
                val touchSlop = viewConfiguration.touchSlop.coerceAtLeast(14f)
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val downPos = down.position
                    var totalPan = Offset.Zero
                    var wasMultiTouch = false
                    var movedPastSlop = false

                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.count { it.pressed }
                        if (pressed == 0) break
                        val vw = viewSize.width.toFloat().coerceAtLeast(1f)
                        val vh = viewSize.height.toFloat().coerceAtLeast(1f)
                        val curB = latestBattle

                        if (pressed > 1) {
                            wasMultiTouch = true
                            val gZoom = event.calculateZoom()
                            val pan = event.calculatePan()
                            val nextZoom = (latestZoom * gZoom).coerceIn(1.0f, 2.6f)
                            val ppu = pixelsPerWorldUnit(vw, vh, nextZoom, curB.arenaWidth, curB.arenaHeight)
                            val curClamped = clampCamTarget(latestTarget, vw, vh, ppu, curB.arenaWidth, curB.arenaHeight)
                            val nextTarget = clampCamTarget(
                                Offset(curClamped.x - pan.x / ppu, curClamped.y - pan.y / ppu),
                                vw, vh, ppu, curB.arenaWidth, curB.arenaHeight
                            )
                            latestOnUpdateCam(nextTarget, nextZoom, pan != Offset.Zero)
                            event.changes.forEach { it.consume() }
                        } else {
                            val change = event.changes.first()
                            val delta = change.positionChange()
                            totalPan += delta
                            if (totalPan.getDistance() > touchSlop) {
                                movedPastSlop = true
                            }
                            if (movedPastSlop && !wasMultiTouch) {
                                val ppu = pixelsPerWorldUnit(vw, vh, latestZoom, curB.arenaWidth, curB.arenaHeight)
                                val curClamped = clampCamTarget(latestTarget, vw, vh, ppu, curB.arenaWidth, curB.arenaHeight)
                                val nextTarget = clampCamTarget(
                                    Offset(curClamped.x - delta.x / ppu, curClamped.y - delta.y / ppu),
                                    vw, vh, ppu, curB.arenaWidth, curB.arenaHeight
                                )
                                latestOnUpdateCam(nextTarget, latestZoom, latestTracking)
                                change.consume()
                            }
                        }
                    }

                    if (!wasMultiTouch && !movedPastSlop) {
                        val vw = viewSize.width.toFloat().coerceAtLeast(1f)
                        val vh = viewSize.height.toFloat().coerceAtLeast(1f)
                        val curB = latestBattle
                        val ppu = pixelsPerWorldUnit(vw, vh, latestZoom, curB.arenaWidth, curB.arenaHeight)
                        val curClamped = clampCamTarget(latestTarget, vw, vh, ppu, curB.arenaWidth, curB.arenaHeight)
                        val wx = (curClamped.x + (downPos.x - vw * 0.5f) / ppu).coerceIn(20f, curB.arenaWidth - 20f)
                        val wy = (curClamped.y + (downPos.y - vh * 0.5f) / ppu).coerceIn(20f, curB.arenaHeight - 20f)
                        SoundManager.playUiClick()
                        latestOnTap(wx, wy)
                    }
                }
            }
    ) {
        val vw = size.width
        val vh = size.height
        val ppu = pixelsPerWorldUnit(vw, vh, userZoom, battle.arenaWidth, battle.arenaHeight)
        val clampedTarget = clampCamTarget(camTarget, vw, vh, ppu, battle.arenaWidth, battle.arenaHeight)
        val shakeAmp = if (battle.screenShakeTimer > 0f) (battle.screenShakeTimer * 14f).coerceAtMost(6f) else 0f
        val shakeX = if (shakeAmp > 0f) (Random.nextFloat() * 2f - 1f) * shakeAmp else 0f
        val shakeY = if (shakeAmp > 0f) (Random.nextFloat() * 2f - 1f) * shakeAmp else 0f
        val halfW = vw * 0.5f + shakeX
        val halfH = vh * 0.5f + shakeY

        fun w2sx(wx: Float) = (wx - clampedTarget.x) * ppu + halfW
        fun w2sy(wy: Float) = (wy - clampedTarget.y) * ppu + halfH

        drawIntoCanvas { composeCanvas ->
            val nc = composeCanvas.nativeCanvas
            val bmp = terrainBitmap
            if (bmp != null && !bmp.isRecycled) {
                srcRect.set(0, 0, bmp.width, bmp.height)
                dstRect.set(w2sx(0f), w2sy(0f), w2sx(battle.arenaWidth), w2sy(battle.arenaHeight))
                nc.drawBitmap(bmp, srcRect, dstRect, bmpPaint)
            } else {
                // Instant biome tint while HD terrain bitmap prepares on first frame (~40ms)
                fillPaint.color = when (battle.biome) {
                    BattleBiome.DESERT -> Color.rgb(194, 162, 108)
                    BattleBiome.SNOW_TUNDRA -> Color.rgb(212, 222, 232)
                    BattleBiome.STEPPE -> Color.rgb(162, 146, 98)
                    else -> Color.rgb(88, 114, 62)
                }
                nc.drawRect(0f, 0f, vw, vh, fillPaint)
            }

            // Retreat zone perimeter border line during live battle
            if (!battle.isDeploymentPhase && battle.battleType != BattleType.TOURNAMENT) {
                strokePaint.color = if (battle.playerInEscapeZone) Color.argb(200, 96, 226, 142) else Color.argb(90, 224, 198, 132)
                strokePaint.strokeWidth = 3f
                strokePaint.pathEffect = retreatDash
                dstRect.set(
                    w2sx(26f),
                    w2sy(26f),
                    w2sx(battle.arenaWidth - 26f),
                    w2sy(battle.arenaHeight - 26f)
                )
                nc.drawRect(dstRect, strokePaint)
                strokePaint.pathEffect = null
            }

            // Siege courtyard capture ring & rolling timber engines
            battle.siegeGate?.let { gate ->
                val cx = w2sx(battle.arenaWidth * 0.5f)
                val cy = w2sy(battle.arenaHeight * 0.14f)
                val ringR = 92f * ppu
                strokePaint.color = if (gate.keepCaptureProgress > 0f) Color.argb(215, 76, 224, 132) else Color.argb(170, 236, 192, 86)
                strokePaint.strokeWidth = 3.5f
                nc.drawCircle(cx, cy, ringR, strokePaint)
                val sweep = ((gate.keepCaptureProgress + 1f) * 0.5f).coerceIn(0f, 1f) * 360f
                dstRect.set(cx - ringR, cy - ringR, cx + ringR, cy + ringR)
                strokePaint.color = Color.argb(235, 255, 218, 96)
                strokePaint.strokeWidth = 6f
                nc.drawArc(dstRect, -90f, sweep, false, strokePaint)

                // Battering ram
                if (gate.ramAlive) {
                    val startZ = gate.y + 420f
                    val ramZ = startZ + (gate.y + 44f - startZ) * gate.batteringRamProgress
                    drawSiegeEngineRam(nc, context, w2sx(gate.x), w2sy(ramZ), ppu, gate.batteringRamHp / gate.batteringRamMaxHp.coerceAtLeast(1f), engineFill, engineStroke, bmpPaint)
                }
                // Twin rolling siege towers
                if (gate.leftTowerHp > 0f) {
                    val tx = battle.arenaWidth * 0.28f
                    val tz = (gate.y + 400f) + (gate.y + 28f - (gate.y + 400f)) * gate.leftTowerProgress
                    drawSiegeTower(nc, context, w2sx(tx), w2sy(tz), ppu, gate.leftTowerHp / gate.leftTowerMaxHp.coerceAtLeast(1f), engineFill, engineStroke, bmpPaint)
                }
                if (gate.rightTowerHp > 0f) {
                    val tx = battle.arenaWidth * 0.72f
                    val tz = (gate.y + 400f) + (gate.y + 28f - (gate.y + 400f)) * gate.rightTowerProgress
                    drawSiegeTower(nc, context, w2sx(tx), w2sy(tz), ppu, gate.rightTowerHp / gate.rightTowerMaxHp.coerceAtLeast(1f), engineFill, engineStroke, bmpPaint)
                }
            }

            // Build Y-sorted draw queue (obstacles + fallen corpses + living units)
            drawEntries.clear()
            for (i in battle.obstacles.indices) {
                val obs = battle.obstacles[i]
                val sx = w2sx(obs.x)
                val sy = w2sy(obs.y)
                if (sx < -160f || sx > vw + 160f || sy < -160f || sy > vh + 180f) continue
                drawEntries.add(SortableDraw(obs.y, isObstacle = true, index = i))
            }
            for (i in battle.units.indices) {
                val u = battle.units[i]
                if (u.escaped) continue
                val sx = w2sx(u.x)
                val sy = w2sy(u.y)
                if (sx < -120f || sx > vw + 120f || sy < -120f || sy > vh + 120f) continue
                // Fallen units sort slightly behind living troops at the same Y
                drawEntries.add(SortableDraw(if (u.alive) u.y else u.y - 1000f, isObstacle = false, index = i))
            }
            drawEntries.sortBy { it.sortY }

            val unitScale = (ppu * 1.18f).coerceIn(0.72f, 2.38f)
            val obsScale = (ppu * 1.12f).coerceIn(0.62f, 2.15f)

            for (entry in drawEntries) {
                if (entry.isObstacle) {
                    val obs = battle.obstacles[entry.index]
                    painter.drawBattleObstacle(nc, context, obs, battle.biome, w2sx(obs.x), w2sy(obs.y), obsScale)
                } else {
                    val u = battle.units[entry.index]
                    val isSelected = u.isPlayerTeam && (
                        battle.selectedFormation == FormationSelection.ALL ||
                            battle.selectedFormation.name == u.formation.name
                        )
                    painter.drawBattleUnit(nc, context, u, w2sx(u.x), w2sy(u.y), unitScale, animTimeSec, isSelected)
                }
            }

            // Detailed HD layered projectiles (arrows, bolts, javelins) with faction fletching,
            // tapered parabolic air-stream trails, forged arrowheads & altitude-scaled shadows
            for (p in battle.projectiles) {
                val gx = w2sx(p.x)
                val gy = w2sy(p.y)
                val sx = gx
                val sy = gy - p.zHeight * ppu * 0.44f
                if (sx < -60f || sx > vw + 60f || sy < -60f || sy > vh + 60f) continue
                drawHdProjectile(
                    canvas = nc,
                    p = p,
                    gx = gx,
                    gy = gy,
                    sx = sx,
                    sy = sy,
                    unitScale = unitScale,
                    timeSec = animTimeSec,
                    fill = fillPaint,
                    stroke = strokePaint
                )
            }

            // Subtle crisp hit sparks (skip dark brown/red ground splatter puffs)
            for (pt in battle.particles) {
                val sx = w2sx(pt.x)
                val sy = w2sy(pt.y)
                if (sx < -20f || sx > vw + 20f || sy < -20f || sy > vh + 20f) continue
                val rC = ((pt.colorHex ushr 16) and 0xFFL).toInt()
                val gC = ((pt.colorHex ushr 8) and 0xFFL).toInt()
                val bC = (pt.colorHex and 0xFFL).toInt()
                // Only render crisp bright steel sparks & golden oil/fire embers (no red/mud blotches)
                val isSparkOrEmber = (rC > 180 && gC > 130) || (rC > 200 && gC > 180 && bC > 180)
                if (!isSparkOrEmber) continue
                val lifeFrac = (pt.life / pt.maxLife.coerceAtLeast(0.01f)).coerceIn(0f, 1f)
                fillPaint.color = Color.argb((lifeFrac * 225).toInt(), rC, gC, bC)
                nc.drawCircle(sx, sy - 10f * unitScale, (pt.radius * ppu * 0.45f).coerceIn(1.5f, 5.5f), fillPaint)
            }

            // Siege Gate HP bar
            battle.siegeGate?.let { gate ->
                if (!gate.isBreached) {
                    val sx = w2sx(gate.x)
                    val sy = w2sy(gate.y) - 64f * obsScale
                    val bw = 96f
                    val bh = 8f
                    val ratio = (gate.hp / gate.maxHp).coerceIn(0f, 1f)
                    fillPaint.color = Color.argb(215, 18, 16, 14)
                    nc.drawRoundRect(sx - bw * 0.5f - 2f, sy - 2f, sx + bw * 0.5f + 2f, sy + bh + 2f, 4f, 4f, fillPaint)
                    fillPaint.color = Color.rgb(218, 168, 72)
                    nc.drawRect(sx - bw * 0.5f, sy, sx - bw * 0.5f + bw * ratio, sy + bh, fillPaint)
                }
            }

            // Crisp Unit Health Bars (always show Hero & Commanders; show damaged soldiers)
            for (u in battle.units) {
                if (!u.alive || u.escaped) continue
                val showBar = u.isHero || u.isCommanderLord || u.hp < u.maxHp - 0.5f
                if (!showBar) continue
                val sx = w2sx(u.x)
                val headOffset = (if (u.isMounted) 82f else 56f) * unitScale
                val sy = w2sy(u.y) - headOffset
                if (sx < -40f || sx > vw + 40f || sy < -20f || sy > vh + 20f) continue
                val bw = when {
                    u.isHero -> 46f
                    u.isCommanderLord -> 36f
                    else -> 26f
                }
                val bh = if (u.isHero) 5.5f else 4.0f
                val ratio = (u.hp / u.maxHp).coerceIn(0f, 1f)
                fillPaint.color = if (u.isHero) Color.argb(240, 240, 198, 86) else Color.argb(215, 18, 16, 14)
                nc.drawRect(sx - bw * 0.5f - 1.5f, sy - 1.5f, sx + bw * 0.5f + 1.5f, sy + bh + 1.5f, fillPaint)
                fillPaint.color = Color.argb(225, 22, 18, 16)
                nc.drawRect(sx - bw * 0.5f, sy, sx + bw * 0.5f, sy + bh, fillPaint)
                fillPaint.color = when {
                    u.isHero -> Color.rgb(255, 214, 82)
                    u.teamId == 0 -> Color.rgb(74, 224, 122)
                    else -> Color.rgb(238, 82, 78)
                }
                nc.drawRect(sx - bw * 0.5f, sy, sx - bw * 0.5f + bw * ratio, sy + bh, fillPaint)
            }

            // Soft drifting translucent cloud shadows sweeping slowly over the battlefield for living depth
            fillPaint.color = Color.argb(18, 12, 18, 26)
            for (c in 0 until 4) {
                val cw = vw * (0.28f + (c % 2) * 0.12f)
                val ch = vh * (0.26f + ((c + 1) % 2) * 0.10f)
                val cx = ((c * vw * 0.44f + animTimeSec * (11f + c * 2.5f)) % (vw + cw * 1.8f)) - cw * 0.9f
                val cy = vh * (0.18f + (c * 0.23f))
                dstRect.set(cx - cw * 0.5f, cy - ch * 0.5f, cx + cw * 0.5f, cy + ch * 0.5f)
                nc.drawOval(dstRect, fillPaint)
            }

            // Subtle drifting clean ambient breeze motes (golden pollen/petals or gentle snow flurries)
            val moteCount = when (battle.biome) {
                BattleBiome.SNOW_TUNDRA -> 42
                BattleBiome.PLAINS, BattleBiome.FOREST -> 22
                else -> 0
            }
            if (moteCount > 0) {
                fillPaint.color = if (battle.biome == BattleBiome.SNOW_TUNDRA) {
                    Color.argb(145, 240, 246, 255)
                } else {
                    Color.argb(105, 255, 242, 186)
                }
                for (i in 0 until moteCount) {
                    val speed = if (battle.biome == BattleBiome.SNOW_TUNDRA) 38f else 22f
                    val px = ((i * 211f + animTimeSec * speed + sin(animTimeSec * 1.4f + i) * 18f) % vw + vw) % vw
                    val py = ((i * 137f + animTimeSec * speed * 0.55f) % vh + vh) % vh
                    val rad = if (battle.biome == BattleBiome.SNOW_TUNDRA) 1.8f + (i % 3) * 0.9f else 1.6f + (i % 2) * 0.8f
                    nc.drawCircle(px, py, rad, fillPaint)
                }
            }

            // Floating crisp Damage Pops
            for (dp in battle.damagePops) {
                val alpha = (dp.life / 0.85f).coerceIn(0f, 1f)
                val rise = (0.85f - dp.life).coerceIn(0f, 0.85f) * 38f
                val sx = w2sx(dp.x)
                val sy = w2sy(dp.y) - 64f * unitScale - rise
                if (sx < -60f || sx > vw + 60f || sy < -40f || sy > vh + 40f) continue
                val rgb = (dp.colorHex and 0xFFFFFFL).toInt()
                dmgPaint.color = ((alpha * 255).toInt() shl 24) or rgb
                nc.drawText(dp.text, sx, sy, dmgPaint)
            }
        }
    }
}

private data class SortableDraw(
    val sortY: Float,
    val isObstacle: Boolean,
    val index: Int
)

private fun drawSiegeEngineRam(
    canvas: Canvas,
    context: Context,
    cx: Float,
    cy: Float,
    scale: Float,
    hpRatio: Float,
    fill: Paint,
    stroke: Paint,
    bmpPaint: Paint
) {
    val sprite = Hd2DTextureBank.getPropSprite(context, Hd2DTextureBank.PropSprite.SIEGE_RAM)
    if (sprite != null && !sprite.isRecycled) {
        val targetH = 128f * scale
        val targetW = targetH * (sprite.width.toFloat() / sprite.height.coerceAtLeast(1))
        fill.color = Color.argb(96, 12, 10, 8)
        canvas.drawOval(cx - targetW * 0.46f, cy - targetH * 0.10f, cx + targetW * 0.50f, cy + targetH * 0.40f, fill)
        canvas.drawBitmap(sprite, null, RectF(cx - targetW * 0.5f, cy - targetH * 0.62f, cx + targetW * 0.5f, cy + targetH * 0.38f), bmpPaint)
        val bw = 54f
        fill.color = Color.argb(215, 18, 16, 14)
        canvas.drawRect(cx - bw * 0.5f, cy + targetH * 0.42f, cx + bw * 0.5f, cy + targetH * 0.42f + 5f, fill)
        fill.color = Color.rgb(228, 178, 74)
        canvas.drawRect(cx - bw * 0.5f, cy + targetH * 0.42f, cx - bw * 0.5f + bw * hpRatio.coerceIn(0f, 1f), cy + targetH * 0.42f + 5f, fill)
        return
    }
    val hw = 28f * scale
    val hh = 44f * scale
    fill.color = Color.argb(92, 12, 10, 8)
    canvas.drawRoundRect(cx - hw - 5f, cy - hh + 8f, cx + hw + 9f, cy + hh + 10f, 8f, 8f, fill)
    fill.color = Color.rgb(122, 82, 46)
    canvas.drawRoundRect(cx - hw, cy - hh, cx + hw, cy + hh, 4f, 4f, fill)
    stroke.color = Color.rgb(42, 28, 16); stroke.strokeWidth = 2.0f
    canvas.drawRoundRect(cx - hw, cy - hh, cx + hw, cy + hh, 6f, 6f, stroke)
    val bw = 48f
    fill.color = Color.argb(215, 18, 16, 14)
    canvas.drawRect(cx - bw * 0.5f, cy + hh + 9f, cx + bw * 0.5f, cy + hh + 14f, fill)
    fill.color = Color.rgb(228, 178, 74)
    canvas.drawRect(cx - bw * 0.5f, cy + hh + 9f, cx - bw * 0.5f + bw * hpRatio.coerceIn(0f, 1f), cy + hh + 14f, fill)
}

private fun drawSiegeTower(
    canvas: Canvas,
    context: Context,
    cx: Float,
    cy: Float,
    scale: Float,
    hpRatio: Float,
    fill: Paint,
    stroke: Paint,
    bmpPaint: Paint
) {
    val sprite = Hd2DTextureBank.getPropSprite(context, Hd2DTextureBank.PropSprite.SIEGE_TOWER)
    if (sprite != null && !sprite.isRecycled) {
        val targetH = 164f * scale
        val targetW = targetH * (sprite.width.toFloat() / sprite.height.coerceAtLeast(1))
        fill.color = Color.argb(98, 12, 10, 8)
        canvas.drawOval(cx - targetW * 0.48f, cy - targetH * 0.08f, cx + targetW * 0.52f, cy + targetH * 0.34f, fill)
        canvas.drawBitmap(sprite, null, RectF(cx - targetW * 0.5f, cy - targetH * 0.72f, cx + targetW * 0.5f, cy + targetH * 0.28f), bmpPaint)
        val bw = 58f
        fill.color = Color.argb(215, 18, 16, 14)
        canvas.drawRect(cx - bw * 0.5f, cy + targetH * 0.32f, cx + bw * 0.5f, cy + targetH * 0.32f + 5f, fill)
        fill.color = Color.rgb(228, 178, 74)
        canvas.drawRect(cx - bw * 0.5f, cy + targetH * 0.32f, cx - bw * 0.5f + bw * hpRatio.coerceIn(0f, 1f), cy + targetH * 0.32f + 5f, fill)
        return
    }
    val hw = 32f * scale
    val hh = 50f * scale
    fill.color = Color.argb(96, 12, 10, 8)
    canvas.drawRect(cx - hw - 5f, cy - hh + 8f, cx + hw + 10f, cy + hh + 10f, fill)
    fill.color = Color.rgb(122, 82, 46)
    canvas.drawRect(cx - hw, cy - hh, cx + hw, cy + hh, fill)
    stroke.color = Color.rgb(44, 28, 16); stroke.strokeWidth = 2.0f
    canvas.drawRect(cx - hw, cy - hh, cx + hw, cy + hh, stroke)
    val bw = 54f
    fill.color = Color.argb(215, 18, 16, 14)
    canvas.drawRect(cx - bw * 0.5f, cy + hh + 9f, cx + bw * 0.5f, cy + hh + 14f, fill)
    fill.color = Color.rgb(228, 178, 74)
    canvas.drawRect(cx - bw * 0.5f, cy + hh + 9f, cx - bw * 0.5f + bw * hpRatio.coerceIn(0f, 1f), cy + hh + 14f, fill)
}

/**
 * Generates a crisp, seamless 2D HD terrain bitmap for the current battle biome.
 * Completely clean — zero blood pools, zero mud splotches, zero ground decals!
 */
private fun buildBattleTerrainBitmap(context: Context, battle: BattleState): Bitmap {
    val bmpW = 2048
    val bmpH = (2048f * (battle.arenaHeight / battle.arenaWidth.coerceAtLeast(100f))).toInt().coerceIn(1024, 1536)
    val bitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)

    val tileTex = when {
        battle.battleType == BattleType.TOURNAMENT -> Hd2DTextureBank.SurfaceTex.ARENA
        battle.biome == BattleBiome.DESERT -> Hd2DTextureBank.SurfaceTex.DESERT
        battle.biome == BattleBiome.SNOW_TUNDRA -> Hd2DTextureBank.SurfaceTex.SNOW
        battle.biome == BattleBiome.STEPPE -> Hd2DTextureBank.SurfaceTex.STEPPE
        battle.biome == BattleBiome.HIGHLANDS -> Hd2DTextureBank.SurfaceTex.ROCK
        else -> Hd2DTextureBank.SurfaceTex.MEADOW
    }
    val basePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = Hd2DTextureBank.getShader(context, tileTex)
    }
    canvas.drawRect(0f, 0f, bmpW.toFloat(), bmpH.toFloat(), basePaint)

    // Soft multi-layer organic variation patches break up tiling naturally (zero harsh blocks or mud stains!)
    val seed = battle.terrainSeed
    if (battle.battleType != BattleType.TOURNAMENT && battle.biome != BattleBiome.SNOW_TUNDRA) {
        val patchPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = Hd2DTextureBank.getShader(
                context,
                when (battle.biome) {
                    BattleBiome.DESERT -> Hd2DTextureBank.SurfaceTex.ARENA
                    BattleBiome.PLAINS, BattleBiome.FOREST -> Hd2DTextureBank.SurfaceTex.STEPPE
                    else -> Hd2DTextureBank.SurfaceTex.DIRT
                }
            )
            alpha = 48
        }
        for (i in 0 until 22) {
            val px = ((((i * 92821) xor seed) and 0x7FFF) / 32767f) * bmpW
            val py = ((((i * 68917) xor (seed * 5)) and 0x7FFF) / 32767f) * bmpH
            val rx = 110f + (i % 4) * 55f
            val ry = 70f + (i % 3) * 42f
            canvas.drawOval(px - rx, py - ry, px + rx, py + ry, patchPaint)
        }
    }

    // Blend subtle organic secondary grass/earth patches so tiling feels natural & hand-painted
    if (battle.battleType == BattleType.TOURNAMENT) {
        // Blend warm dirt earth over arena swirls so it looks compact and natural
        val dirtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = Hd2DTextureBank.getShader(context, Hd2DTextureBank.SurfaceTex.DIRT)
            alpha = 115
        }
        canvas.drawRect(0f, 0f, bmpW.toFloat(), bmpH.toFloat(), dirtPaint)
        val cx = bmpW * 0.5f
        val cy = bmpH * 0.5f
        val rx = bmpW * 0.41f
        val ry = bmpH * 0.40f
        val stoneStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = Hd2DTextureBank.getShader(context, Hd2DTextureBank.SurfaceTex.STONE)
            style = Paint.Style.STROKE
            strokeWidth = 34f
        }
        canvas.drawOval(cx - rx, cy - ry, cx + rx, cy + ry, stoneStroke)
        val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(175, 48, 36, 22)
            style = Paint.Style.STROKE
            strokeWidth = 3.5f
        }
        canvas.drawOval(cx - rx + 16f, cy - ry + 16f, cx + rx - 16f, cy + ry - 16f, rim)
        canvas.drawOval(cx - rx - 16f, cy - ry - 16f, cx + rx + 16f, cy + ry + 16f, rim)
        // Subtle raked arena center ring lines
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(85, 240, 222, 180)
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        canvas.drawOval(cx - rx * 0.45f, cy - ry * 0.45f, cx + rx * 0.45f, cy + ry * 0.45f, ringPaint)
        return bitmap
    }

    if (battle.battleType == BattleType.SIEGE_ASSAULT || battle.battleType == BattleType.SIEGE_DEFENSE) {
        val wallY = bmpH * 0.36f
        val cobble = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = Hd2DTextureBank.getShader(context, Hd2DTextureBank.SurfaceTex.STONE)
            alpha = 185
        }
        canvas.drawRect(0f, 0f, bmpW.toFloat(), wallY, cobble)
        val approach = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = Hd2DTextureBank.getShader(context, Hd2DTextureBank.SurfaceTex.DIRT)
            alpha = 145
        }
        canvas.drawRect(bmpW * 0.38f, wallY, bmpW * 0.62f, bmpH.toFloat(), approach)
        return bitmap
    }

    // Subtle organic winding road across open field battles
    val p1 = ((battle.terrainSeed and 0xFF) / 255f) * 6.283f
    val roadPath = Path()
    for (i in 0..24) {
        val t = i / 24f
        val x = t * bmpW
        val y = bmpH * 0.50f + sin(t * 5.2f + p1) * bmpH * 0.09f
        if (i == 0) roadPath.moveTo(x, y) else roadPath.lineTo(x, y)
    }
    if (battle.biome == BattleBiome.COASTAL_RIVER) {
        val bankPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = Hd2DTextureBank.getShader(context, Hd2DTextureBank.SurfaceTex.DIRT)
            style = Paint.Style.STROKE
            strokeWidth = 96f
            strokeCap = Paint.Cap.ROUND
        }
        val waterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = Hd2DTextureBank.getShader(context, Hd2DTextureBank.SurfaceTex.WATER)
            style = Paint.Style.STROKE
            strokeWidth = 68f
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawPath(roadPath, bankPaint)
        canvas.drawPath(roadPath, waterPaint)
        // Shallow stone ford crossing in the middle
        val fordPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(110, 178, 166, 134)
            style = Paint.Style.FILL
        }
        canvas.drawRect(bmpW * 0.42f, bmpH * 0.38f, bmpW * 0.58f, bmpH * 0.64f, fordPaint)
    } else {
        val dirtRoad = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = Hd2DTextureBank.getShader(context, Hd2DTextureBank.SurfaceTex.DIRT)
            style = Paint.Style.STROKE
            strokeWidth = 48f
            strokeCap = Paint.Cap.ROUND
            alpha = 115
        }
        canvas.drawPath(roadPath, dirtRoad)
    }

    // Subtle sunlit meadow wildflowers / steppe tufts / snow pebbles for handcrafted HD richness
    val tuftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    val bladePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 2.0f
    }
    for (i in 0 until 240) {
        val hx = ((((i * 73856093) xor seed) and 0x7FFF) / 32767f) * bmpW
        val hy = ((((i * 19349663) xor (seed * 3)) and 0x7FFF) / 32767f) * bmpH
        when (battle.biome) {
            BattleBiome.PLAINS, BattleBiome.FOREST -> {
                if (i % 6 == 0) {
                    tuftPaint.color = if (i % 12 == 0) Color.argb(175, 250, 232, 134) else Color.argb(165, 245, 248, 252)
                    canvas.drawCircle(hx, hy, 2.6f, tuftPaint)
                } else {
                    bladePaint.color = Color.argb(95, 42, 74, 30)
                    canvas.drawLine(hx, hy, hx - 3f, hy - 7f, bladePaint)
                    canvas.drawLine(hx + 2f, hy, hx + 5f, hy - 6f, bladePaint)
                }
            }
            BattleBiome.SNOW_TUNDRA -> {
                tuftPaint.color = Color.argb(90, 146, 164, 184)
                canvas.drawCircle(hx, hy, 2.8f, tuftPaint)
            }
            BattleBiome.DESERT -> {
                tuftPaint.color = Color.argb(92, 174, 134, 76)
                canvas.drawCircle(hx, hy, 2.8f, tuftPaint)
            }
            else -> {
                bladePaint.color = Color.argb(82, 114, 96, 52)
                canvas.drawLine(hx, hy, hx - 2.5f, hy - 6f, bladePaint)
                canvas.drawLine(hx + 2f, hy, hx + 4f, hy - 5f, bladePaint)
            }
        }
    }

    // Subtle warm NW golden-hour sunlit temperature grading for genuine painterly depth
    val lightGlaze = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(
            0f, 0f, bmpW.toFloat(), bmpH.toFloat(),
            Color.argb(30, 255, 232, 174),
            Color.argb(28, 16, 26, 38),
            Shader.TileMode.CLAMP
        )
    }
    canvas.drawRect(0f, 0f, bmpW.toFloat(), bmpH.toFloat(), lightGlaze)

    return bitmap
}

/**
 * Draws richly detailed painterly 2D projectiles with tapered air trails, forged arrowheads,
 * team-tinted feather fletching, leather-wrapped javelin grips, and altitude-scaled shadows.
 */
private fun drawHdProjectile(
    canvas: Canvas,
    p: BattleProjectile,
    gx: Float,
    gy: Float,
    sx: Float,
    sy: Float,
    unitScale: Float,
    timeSec: Float,
    fill: Paint,
    stroke: Paint
) {
    val ang = atan2(p.vy - p.vz * 0.35f, p.vx)
    val s = unitScale.coerceIn(0.75f, 1.48f)
    val isBolt = p.isCrossbowBolt
    val isJav = p.isJavelin
    val len = (if (isJav) 34f else if (isBolt) 18f else 25f) * s
    val dx = cos(ang) * len
    val dy = sin(ang) * len

    // 1. Altitude-scaled dynamic ground shadow directly beneath (gx, gy)
    if (p.zHeight > 1.5f) {
        val altNorm = (p.zHeight / 140f).coerceIn(0f, 1f)
        val shAlpha = ((1f - altNorm * 0.62f) * 76f).toInt().coerceIn(22, 76)
        val shScale = 1f - altNorm * 0.35f
        stroke.color = Color.argb(shAlpha, 14, 16, 10)
        stroke.strokeWidth = (if (isJav) 2.8f else 2.0f) * shScale
        canvas.drawLine(gx - dx * 0.85f * shScale, gy, gx + dx * 0.25f * shScale, gy, stroke)
    }

    // 2. Smooth multi-segment tapered parabolic air-stream trail
    val trailMult = if (isBolt) 2.9f else if (isJav) 2.3f else 2.1f
    val trailColor = when {
        isBolt -> if (p.teamId == 0) Color.rgb(255, 248, 206) else Color.rgb(255, 214, 198)
        isJav -> Color.rgb(246, 238, 216)
        else -> if (p.teamId == 0) Color.rgb(238, 246, 224) else Color.rgb(248, 226, 216)
    }
    val tr = Color.red(trailColor)
    val tg = Color.green(trailColor)
    val tb = Color.blue(trailColor)
    for (seg in 0..2) {
        val t0 = seg / 3f
        val t1 = (seg + 1) / 3f
        val segAlpha = ((1f - t0) * (if (isBolt) 155 else if (isJav) 118 else 128)).toInt().coerceIn(18, 160)
        stroke.color = Color.argb(segAlpha, tr, tg, tb)
        stroke.strokeWidth = (if (isJav) 3.0f else if (isBolt) 2.2f else 1.8f) * (1f - t0 * 0.65f)
        canvas.drawLine(
            sx - dx * (0.2f + t0 * trailMult),
            sy - dy * (0.2f + t0 * trailMult),
            sx - dx * (0.2f + t1 * trailMult),
            sy - dy * (0.2f + t1 * trailMult),
            stroke
        )
    }

    // 3. Draw rotated detailed weapon body anchored at tip (sx, sy)
    canvas.save()
    canvas.translate(sx, sy)
    canvas.rotate(Math.toDegrees(ang.toDouble()).toFloat())
    // Subtle flight wobble on heavy thrown javelins
    if (isJav) {
        canvas.rotate(sin(timeSec * 28f + p.id.hashCode() * 0.1f) * 3.5f)
    }

    if (isJav) {
        // Heavy ash javelin shaft with dark leather grip band & forged leaf-shaped spearhead
        stroke.color = Color.rgb(42, 26, 14)
        stroke.strokeWidth = 4.2f * s
        canvas.drawLine(-len, 0f, -len * 0.14f, 0f, stroke)
        stroke.color = Color.rgb(128, 86, 46)
        stroke.strokeWidth = 2.9f * s
        canvas.drawLine(-len, 0f, -len * 0.14f, 0f, stroke)
        // Wrapped leather grip + brass collars
        stroke.color = Color.rgb(74, 42, 22)
        stroke.strokeWidth = 3.6f * s
        canvas.drawLine(-len * 0.62f, 0f, -len * 0.42f, 0f, stroke)
        stroke.color = Color.rgb(212, 174, 92)
        stroke.strokeWidth = 1.6f * s
        canvas.drawLine(-len * 0.16f, -1.8f * s, -len * 0.16f, 1.8f * s, stroke)
        // Broad leaf-shaped steel head with bright ridge glint
        val headPath = Path().apply {
            moveTo(len * 0.24f, 0f)
            lineTo(-len * 0.04f, -3.5f * s)
            lineTo(-len * 0.16f, -1.4f * s)
            lineTo(-len * 0.16f, 1.4f * s)
            lineTo(-len * 0.04f, 3.5f * s)
            close()
        }
        fill.color = Color.rgb(168, 178, 190)
        canvas.drawPath(headPath, fill)
        stroke.color = Color.rgb(38, 44, 52)
        stroke.strokeWidth = 1.0f
        canvas.drawPath(headPath, stroke)
        stroke.color = Color.rgb(248, 252, 255)
        stroke.strokeWidth = 1.2f * s
        canvas.drawLine(-len * 0.08f, -0.6f * s, len * 0.20f, -0.2f * s, stroke)
    } else if (isBolt) {
        // Thick dark-iron crossbow quarrel with parchment/team vanes & diamond armor-piercing bodkin head
        stroke.color = Color.rgb(42, 32, 22)
        stroke.strokeWidth = 3.6f * s
        canvas.drawLine(-len, 0f, -len * 0.12f, 0f, stroke)
        stroke.color = Color.rgb(92, 68, 42)
        stroke.strokeWidth = 2.4f * s
        canvas.drawLine(-len, 0f, -len * 0.12f, 0f, stroke)
        // Stiff leather/parchment fletching vanes
        val vaneColor = if (p.teamId == 0) Color.rgb(228, 206, 132) else Color.rgb(212, 82, 74)
        fill.color = vaneColor
        val vaneTop = Path().apply {
            moveTo(-len * 0.98f, 0f)
            lineTo(-len * 0.72f, -3.2f * s)
            lineTo(-len * 0.60f, 0f)
            close()
        }
        val vaneBot = Path().apply {
            moveTo(-len * 0.98f, 0f)
            lineTo(-len * 0.72f, 3.2f * s)
            lineTo(-len * 0.60f, 0f)
            close()
        }
        canvas.drawPath(vaneTop, fill)
        canvas.drawPath(vaneBot, fill)
        // Heavy diamond chisel steel bolt head
        val boltHead = Path().apply {
            moveTo(len * 0.26f, 0f)
            lineTo(-len * 0.02f, -3.1f * s)
            lineTo(-len * 0.14f, 0f)
            lineTo(-len * 0.02f, 3.1f * s)
            close()
        }
        fill.color = Color.rgb(226, 236, 248)
        canvas.drawPath(boltHead, fill)
        stroke.color = Color.rgb(34, 40, 48)
        stroke.strokeWidth = 0.9f
        canvas.drawPath(boltHead, stroke)
    } else {
        // War Arrow: tapered ash shaft, team-tinted tri-vane feather fletching & forged steel broadhead
        stroke.color = Color.rgb(48, 30, 14)
        stroke.strokeWidth = 3.0f * s
        canvas.drawLine(-len, 0f, -len * 0.12f, 0f, stroke)
        stroke.color = Color.rgb(154, 114, 68)
        stroke.strokeWidth = 1.9f * s
        canvas.drawLine(-len, 0f, -len * 0.12f, 0f, stroke)
        // Tri-color feather fletching (cream base + team accent tip)
        val featherAccent = if (p.teamId == 0) Color.rgb(112, 212, 134) else Color.rgb(218, 76, 68)
        fill.color = Color.rgb(242, 236, 218)
        val fTop = Path().apply {
            moveTo(-len * 0.98f, 0f)
            lineTo(-len * 0.80f, -3.5f * s)
            lineTo(-len * 0.68f, -2.5f * s)
            lineTo(-len * 0.64f, 0f)
            close()
        }
        val fBot = Path().apply {
            moveTo(-len * 0.98f, 0f)
            lineTo(-len * 0.80f, 3.5f * s)
            lineTo(-len * 0.68f, 2.5f * s)
            lineTo(-len * 0.64f, 0f)
            close()
        }
        canvas.drawPath(fTop, fill)
        canvas.drawPath(fBot, fill)
        stroke.color = featherAccent
        stroke.strokeWidth = 1.3f * s
        canvas.drawLine(-len * 0.94f, -1.6f * s, -len * 0.72f, -2.8f * s, stroke)
        canvas.drawLine(-len * 0.94f, 1.6f * s, -len * 0.72f, 2.8f * s, stroke)
        // Barbed steel broadhead arrowhead with bright specular tip
        val arrowHead = Path().apply {
            moveTo(len * 0.25f, 0f)
            lineTo(-len * 0.08f, -2.8f * s)
            lineTo(-len * 0.03f, 0f)
            lineTo(-len * 0.08f, 2.8f * s)
            close()
        }
        fill.color = Color.rgb(220, 232, 244)
        canvas.drawPath(arrowHead, fill)
        stroke.color = Color.rgb(36, 44, 52)
        stroke.strokeWidth = 0.85f
        canvas.drawPath(arrowHead, stroke)
        fill.color = Color.rgb(255, 255, 255)
        canvas.drawCircle(len * 0.14f, -0.4f * s, 1.1f * s, fill)
    }

    canvas.restore()
}
