package com.example.ui.render2d

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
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
import com.example.data.WorldCatalog
import com.example.engine.CampaignEngine
import com.example.model.CampaignState
import com.example.model.Settlement
import com.example.model.SettlementType
import com.example.model.StrategicOrderType
import com.example.model.WorldParty
import com.example.model.WorldPartyType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

private val REALM_TITLES_2D = listOf(
    Triple("VLANDIR", 610f, 890f),
    Triple("STYRGJA", 1620f, 240f),
    Triple("BATTANIA", 1140f, 700f),
    Triple("NORTH EMPIRE", 1910f, 560f),
    Triple("WEST EMPIRE", 1360f, 1120f),
    Triple("SOUTH EMPIRE", 2290f, 1140f),
    Triple("KHUZAAR", 2820f, 860f),
    Triple("ASARAI", 1980f, 1940f)
)

/**
 * Pure 2D HD Interactive Calradia Campaign World Map.
 * Uses hardware-accelerated Android 2D Canvas over a cached 1800x1200 multi-biome
 * HD texture-blended bitmap. Zero OpenGL, zero 3D, zero EGL errors, locked 60 FPS.
 */
@Composable
fun Hd2DCampaignMapView(
    campaign: CampaignState,
    camTarget: Offset,
    zoom: Float,
    showTerritoryOverlay: Boolean,
    playerHeadingRad: Float,
    onUpdateCamera: (Offset, Float) -> Unit,
    onSelectParty: (String) -> Unit,
    onSelectSettlement: (String) -> Unit,
    onMarchToPoint: (Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var viewSize by remember { mutableStateOf(IntSize(2400, 1080)) }
    var mapBitmap by remember { mutableStateOf<Bitmap?>(Hd2DWorldMapBuilder.getCached()) }
    val painter = remember { Hd2DUnitSpritePainter() }
    val bmpPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    }
    val overlayFill = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL } }
    val overlayStroke = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE } }
    val routePaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(220, 245, 206, 108)
            strokeWidth = 3.6f
            strokeCap = Paint.Cap.ROUND
            style = Paint.Style.STROKE
            pathEffect = DashPathEffect(floatArrayOf(12f, 9f), 0f)
        }
    }
    val territoryDash = remember { DashPathEffect(floatArrayOf(10f, 8f), 0f) }
    val labelBg = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = Color.argb(198, 22, 18, 14) } }
    val labelBorder = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.2f; color = Color.argb(120, 198, 162, 92) } }
    val textPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            color = Color.rgb(244, 232, 202)
        }
    }
    val realmTitlePaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.14f
            color = Color.argb(165, 250, 236, 198)
            setShadowLayer(4f, 0f, 2f, Color.argb(210, 16, 12, 8))
        }
    }
    val srcRect = remember { Rect(0, 0, Hd2DWorldMapBuilder.MAP_BMP_W, Hd2DWorldMapBuilder.MAP_BMP_H) }
    val dstRect = remember { RectF() }

    LaunchedEffect(Unit) {
        if (mapBitmap == null) {
            val built = try {
                withContext(Dispatchers.Default) {
                    Hd2DTextureBank.prewarm(context)
                    Hd2DWorldMapBuilder.getOrBuild(context, campaign.settlements)
                }
            } catch (_: Throwable) {
                null
            }
            mapBitmap = built
        }
    }

    // Smooth monotonic animation clock driven by Compose frame ticks (for waving flags & sea shimmer)
    var animTimeSec by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val startNanos = System.nanoTime()
        while (true) {
            withFrameNanos { now ->
                animTimeSec = ((now - startNanos) / 1_000_000_000.0).toFloat()
            }
        }
    }

    val latestCampaign by rememberUpdatedState(campaign)
    val latestTarget by rememberUpdatedState(camTarget)
    val latestZoom by rememberUpdatedState(zoom)
    val latestOnUpdateCam by rememberUpdatedState(onUpdateCamera)
    val latestOnSelectParty by rememberUpdatedState(onSelectParty)
    val latestOnSelectSettlement by rememberUpdatedState(onSelectSettlement)
    val latestOnMarch by rememberUpdatedState(onMarchToPoint)

    val partyHealthy = remember(campaign.playerTroops) {
        CampaignEngine.totalHealthySize(campaign.playerTroops)
    }
    val factionColorMap = remember(campaign.factions) {
        campaign.factions.associate { it.id to it.colorHex }
    }
    val factionCultureMap = remember(campaign.factions) {
        campaign.factions.associate { it.id to it.culture }
    }

    fun pixelsPerWorldUnit(viewW: Float, viewH: Float, curZoom: Float): Float {
        val baseFit = maxOf((viewW + 4f) / WorldCatalog.MAP_WIDTH, (viewH + 4f) / WorldCatalog.MAP_HEIGHT)
            .coerceAtLeast(0.05f)
        return (baseFit * curZoom.coerceIn(1.0f, 4.6f)).coerceAtLeast(baseFit)
    }

    fun clampCampaignTarget(target: Offset, viewW: Float, viewH: Float, ppu: Float): Offset {
        val halfVW = (viewW * 0.5f + 2f) / ppu
        val halfVH = (viewH * 0.5f + 2f) / ppu
        val minX = minOf(halfVW, WorldCatalog.MAP_WIDTH * 0.5f)
        val maxX = maxOf(WorldCatalog.MAP_WIDTH - halfVW, WorldCatalog.MAP_WIDTH * 0.5f)
        val minY = minOf(halfVH, WorldCatalog.MAP_HEIGHT * 0.5f)
        val maxY = maxOf(WorldCatalog.MAP_HEIGHT - halfVH, WorldCatalog.MAP_HEIGHT * 0.5f)
        return Offset(
            target.x.coerceIn(minX, maxX),
            target.y.coerceIn(minY, maxY)
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .background(androidx.compose.ui.graphics.Color(0xFF142A3A))
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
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

                            if (pressed > 1) {
                                wasMultiTouch = true
                                val gZoom = event.calculateZoom()
                                val pan = event.calculatePan()
                                val newZoom = (latestZoom * gZoom).coerceIn(1.0f, 4.6f)
                                val ppu = pixelsPerWorldUnit(vw, vh, newZoom)
                                val curClamped = clampCampaignTarget(latestTarget, vw, vh, ppu)
                                val nextTarget = clampCampaignTarget(
                                    Offset(curClamped.x - pan.x / ppu, curClamped.y - pan.y / ppu),
                                    vw, vh, ppu
                                )
                                latestOnUpdateCam(nextTarget, newZoom)
                                event.changes.forEach { it.consume() }
                            } else {
                                val change = event.changes.first()
                                val delta = change.positionChange()
                                totalPan += delta
                                if (totalPan.getDistance() > touchSlop) {
                                    movedPastSlop = true
                                }
                                if (movedPastSlop && !wasMultiTouch) {
                                    val ppu = pixelsPerWorldUnit(vw, vh, latestZoom)
                                    val curClamped = clampCampaignTarget(latestTarget, vw, vh, ppu)
                                    val nextTarget = clampCampaignTarget(
                                        Offset(curClamped.x - delta.x / ppu, curClamped.y - delta.y / ppu),
                                        vw, vh, ppu
                                    )
                                    latestOnUpdateCam(nextTarget, latestZoom)
                                    change.consume()
                                }
                            }
                        }

                        if (!wasMultiTouch && !movedPastSlop) {
                            val vw = viewSize.width.toFloat().coerceAtLeast(1f)
                            val vh = viewSize.height.toFloat().coerceAtLeast(1f)
                            val ppu = pixelsPerWorldUnit(vw, vh, latestZoom)
                            val curClamped = clampCampaignTarget(latestTarget, vw, vh, ppu)
                            val wx = (curClamped.x + (downPos.x - vw * 0.5f) / ppu)
                            val wy = (curClamped.y + (downPos.y - vh * 0.5f) / ppu)
                            val curCamp = latestCampaign

                            // 1) Check party taps in screen space
                            var hitParty: WorldParty? = null
                            var bestPD = 52f
                            for (p in curCamp.worldParties) {
                                if (p.defeatedUntilDay > curCamp.day || p.totalHealthy <= 0) continue
                                val sx = (p.x - curClamped.x) * ppu + vw * 0.5f
                                val sy = (p.y - curClamped.y) * ppu + vh * 0.5f - 10f
                                val d = hypot(sx - downPos.x, sy - downPos.y)
                                if (d < bestPD) {
                                    bestPD = d
                                    hitParty = p
                                }
                            }
                            if (hitParty != null) {
                                latestOnSelectParty(hitParty.id)
                                return@awaitEachGesture
                            }

                            // 2) Check settlement taps in screen space
                            var hitSett: Settlement? = null
                            var bestSD = Float.MAX_VALUE
                            for (s in curCamp.settlements) {
                                val sx = (s.x - curClamped.x) * ppu + vw * 0.5f
                                val sy = (s.y - curClamped.y) * ppu + vh * 0.5f - 8f
                                val rad = when (s.type) {
                                    SettlementType.TOWN -> 84f
                                    SettlementType.CASTLE -> 64f
                                    SettlementType.VILLAGE -> 48f
                                }
                                val d = hypot(sx - downPos.x, sy - downPos.y)
                                if (d < rad && d < bestSD) {
                                    bestSD = d
                                    hitSett = s
                                }
                            }
                            if (hitSett != null) {
                                latestOnSelectSettlement(hitSett.id)
                                return@awaitEachGesture
                            }

                            // 3) March to tapped ground coordinate
                            latestOnMarch(
                                wx.coerceIn(40f, WorldCatalog.MAP_WIDTH - 40f),
                                wy.coerceIn(40f, WorldCatalog.MAP_HEIGHT - 40f)
                            )
                        }
                    }
                }
        ) {
            val vw = size.width
            val vh = size.height
            val ppu = pixelsPerWorldUnit(vw, vh, zoom)
            val clampedTarget = clampCampaignTarget(camTarget, vw, vh, ppu)
            val halfW = vw * 0.5f
            val halfH = vh * 0.5f

            fun w2sx(wx: Float) = (wx - clampedTarget.x) * ppu + halfW
            fun w2sy(wy: Float) = (wy - clampedTarget.y) * ppu + halfH

            drawIntoCanvas { composeCanvas ->
                val nc = composeCanvas.nativeCanvas
                val bmp = mapBitmap
                if (bmp != null && !bmp.isRecycled && bmp.width > 0 && bmp.height > 0) {
                    srcRect.set(0, 0, bmp.width, bmp.height)
                    dstRect.set(w2sx(0f), w2sy(0f), w2sx(WorldCatalog.MAP_WIDTH), w2sy(WorldCatalog.MAP_HEIGHT))
                    nc.drawBitmap(bmp, srcRect, dstRect, bmpPaint)
                }

                // Subtle Day/Dusk/Night atmospheric glaze
                val hour = campaign.hourOfDay
                val nightAlpha = when {
                    hour >= 21f || hour < 5f -> 46
                    hour in 18.5f..21f -> ((hour - 18.5f) / 2.5f * 46f).toInt()
                    hour in 5f..7.5f -> ((7.5f - hour) / 2.5f * 46f).toInt()
                    else -> 0
                }
                if (nightAlpha > 0) {
                    overlayFill.color = Color.argb(nightAlpha, 14, 24, 52)
                    nc.drawRect(0f, 0f, vw, vh, overlayFill)
                }

                // Animated sparkling ocean glints over verified open-water coordinates
                val sparkles = Hd2DWorldMapBuilder.seaSparklePoints
                if (sparkles.isNotEmpty()) {
                    for ((i, pt) in sparkles.withIndex()) {
                        val sx = w2sx(pt.first)
                        val sy = w2sy(pt.second)
                        if (sx < -20f || sx > vw + 20f || sy < -20f || sy > vh + 20f) continue
                        val twinkle = (sin(animTimeSec * 2.1f + i * 1.37f) * 0.5f + 0.5f)
                        if (twinkle < 0.45f) continue
                        val len = (5f + twinkle * 7f) * (zoom * 0.35f + 0.5f)
                        overlayStroke.color = Color.argb((twinkle * 110).toInt(), 224, 246, 255)
                        overlayStroke.strokeWidth = 1.6f
                        nc.drawLine(sx - len, sy, sx + len, sy, overlayStroke)
                    }
                }

                // Animated sailing medieval cog ships with white wakes on outer seas
                val shipRoutes = listOf(
                    Triple(250f, 1180f, 220f),  // West ocean
                    Triple(1380f, 1680f, 210f), // Southern bay
                    Triple(300f, 520f, 160f)    // Northern coast
                )
                for ((idx, route) in shipRoutes.withIndex()) {
                    val (bx, by, span) = route
                    val t = animTimeSec * (0.045f + idx * 0.01f) + idx * 2.1f
                    val wx = bx + sin(t) * span
                    val wy = by + cos(t * 0.6f) * 28f
                    if (com.example.ui.render3d.WorldMath.campaignGroundBedHeight(wx, wy) > 0.05f) continue
                    val sx = w2sx(wx)
                    val sy = w2sy(wy)
                    if (sx < -60f || sx > vw + 60f || sy < -60f || sy > vh + 60f) continue
                    val dir = if (cos(t) >= 0f) 1f else -1f
                    val shScale = (0.72f + zoom * 0.16f).coerceIn(0.65f, 1.35f)
                    nc.save()
                    nc.translate(sx, sy)
                    nc.scale(dir * shScale, shScale)
                    // Soft wake V-ripple
                    overlayStroke.color = Color.argb(95, 225, 246, 255)
                    overlayStroke.strokeWidth = 1.6f
                    nc.drawLine(-10f, 3f, -24f, 0f, overlayStroke)
                    nc.drawLine(-10f, 3f, -24f, 6f, overlayStroke)
                    // Wooden hull
                    overlayFill.color = Color.rgb(104, 68, 36)
                    dstRect.set(-12f, -3f, 12f, 5f)
                    nc.drawRoundRect(dstRect, 4f, 4f, overlayFill)
                    // Billowing cream square sail
                    overlayFill.color = Color.rgb(242, 232, 206)
                    dstRect.set(-7f, -20f, 8f, -5f)
                    nc.drawRoundRect(dstRect, 3f, 3f, overlayFill)
                    overlayStroke.color = Color.rgb(62, 42, 24)
                    overlayStroke.strokeWidth = 1.4f
                    nc.drawLine(0f, -22f, 0f, 0f, overlayStroke)
                    nc.restore()
                }

                // Subtle drifting sunlit cloud shadows gliding across Calradia
                overlayFill.color = Color.argb(20, 10, 16, 24)
                for (c in 0 until 5) {
                    val cw = vw * (0.24f + (c % 2) * 0.10f)
                    val ch = vh * (0.22f + ((c + 1) % 2) * 0.10f)
                    val cx = ((c * vw * 0.36f + animTimeSec * (8f + c * 1.8f)) % (vw + cw * 1.8f)) - cw * 0.9f
                    val cy = vh * (0.14f + c * 0.18f)
                    dstRect.set(cx - cw * 0.5f, cy - ch * 0.5f, cx + cw * 0.5f, cy + ch * 0.5f)
                    nc.drawOval(dstRect, overlayFill)
                }

                // Subtle Kingdom Territory Wash Overlay around Towns & Castles
                if (showTerritoryOverlay) {
                    for (s in campaign.settlements) {
                        if (s.type == SettlementType.VILLAGE) continue
                        val sx = w2sx(s.x)
                        val sy = w2sy(s.y)
                        val rad = (if (s.type == SettlementType.TOWN) 138f else 98f) * ppu
                        if (sx + rad < 0f || sx - rad > vw || sy + rad < 0f || sy - rad > vh) continue
                        val fc = ((factionColorMap[s.factionId] ?: 0xFF888888L) and 0xFFFFFFL).toInt()
                        overlayFill.color = (0x24 shl 24) or fc
                        nc.drawCircle(sx, sy, rad, overlayFill)
                        overlayStroke.color = (0x5A shl 24) or fc
                        overlayStroke.strokeWidth = 2.0f
                        overlayStroke.pathEffect = territoryDash
                        nc.drawCircle(sx, sy, rad, overlayStroke)
                    }
                    overlayStroke.pathEffect = null
                }

                // Kingdom Realm Titles when zoomed out
                if (zoom < 1.35f) {
                    val alpha = ((1.35f - zoom) / 0.55f).coerceIn(0f, 1f)
                    realmTitlePaint.alpha = (alpha * 195).toInt()
                    realmTitlePaint.textSize = (22f * (zoom * 0.72f + 0.35f)).coerceIn(14f, 34f)
                    for ((title, rx, ry) in REALM_TITLES_2D) {
                        val sx = w2sx(rx)
                        val sy = w2sy(ry)
                        if (sx < -160f || sx > vw + 160f || sy < -60f || sy > vh + 60f) continue
                        nc.drawText(title, sx, sy, realmTitlePaint)
                    }
                }

                // Player march dashed route preview & animated destination flag
                val goalWaypoints = campaign.targetWaypoints
                if (goalWaypoints.isNotEmpty()) {
                    val path = Path()
                    path.moveTo(w2sx(campaign.playerX), w2sy(campaign.playerY))
                    for (wp in goalWaypoints) {
                        path.lineTo(w2sx(wp.x), w2sy(wp.y))
                    }
                    nc.drawPath(path, routePaint)
                    val end = goalWaypoints.last()
                    val ex = w2sx(end.x)
                    val ey = w2sy(end.y)
                    overlayStroke.color = Color.argb(225, 255, 214, 96)
                    overlayStroke.strokeWidth = 2.5f
                    nc.drawCircle(ex, ey, 8f + sin(animTimeSec * 5f) * 2.5f, overlayStroke)
                    painter.drawWavingPennant(nc, ex, ey, 22f, Color.rgb(245, 200, 88), animTimeSec)
                } else {
                    val dGoal = hypot(campaign.targetX - campaign.playerX, campaign.targetY - campaign.playerY)
                    if (dGoal > 18f) {
                        val sx = w2sx(campaign.playerX)
                        val sy = w2sy(campaign.playerY)
                        val ex = w2sx(campaign.targetX)
                        val ey = w2sy(campaign.targetY)
                        nc.drawLine(sx, sy, ex, ey, routePaint)
                        painter.drawWavingPennant(nc, ex, ey, 20f, Color.rgb(245, 200, 88), animTimeSec)
                    }
                }

                // Strategic Kingdom Order Beacon
                val myFac = campaign.clan.allegianceFactionId?.let { fid -> campaign.factions.firstOrNull { it.id == fid } }
                if (myFac != null && myFac.strategicOrder != StrategicOrderType.NONE) {
                    val ox = myFac.strategicTargetX
                    val oz = myFac.strategicTargetY
                    if (ox != null && oz != null) {
                        val sx = w2sx(ox)
                        val sy = w2sy(oz)
                        val oc = when (myFac.strategicOrder) {
                            StrategicOrderType.ATTACK_SETTLEMENT -> Color.rgb(220, 74, 62)
                            StrategicOrderType.DEFEND_SETTLEMENT -> Color.rgb(74, 148, 228)
                            else -> Color.rgb(236, 192, 82)
                        }
                        val pulse = 24f + sin(animTimeSec * 4.2f) * 5f
                        overlayFill.color = (oc and 0xFFFFFF) or (0x38 shl 24)
                        nc.drawCircle(sx, sy, pulse, overlayFill)
                        overlayStroke.color = oc
                        overlayStroke.strokeWidth = 3.0f
                        nc.drawCircle(sx, sy, pulse, overlayStroke)
                    }
                }

                val settScale = (0.94f + zoom * 0.28f).coerceIn(0.84f, 1.92f)

                // Draw Settlements (Towns, Castles, Villages) sorted top-to-bottom
                val sortedSetts = campaign.settlements.sortedBy { it.y }
                for (s in sortedSetts) {
                    val sx = w2sx(s.x)
                    val sy = w2sy(s.y)
                    if (sx < -140f || sx > vw + 140f || sy < -140f || sy > vh + 140f) continue
                    val fc = factionColorMap[s.factionId] ?: 0xFFB0A080L
                    painter.drawSettlementIcon(nc, context, s, fc, sx, sy, settScale, animTimeSec)
                    // Warm golden lantern glow inside Towns & Castles at dusk/night
                    if (nightAlpha >= 14 && s.type != SettlementType.VILLAGE) {
                        val pulse = (sin(animTimeSec * 2.8f + s.x * 0.05f) * 0.2f + 0.8f)
                        overlayFill.color = Color.argb((nightAlpha * 1.4f * pulse).toInt().coerceIn(0, 95), 255, 204, 102)
                        nc.drawCircle(sx, sy - 18f * settScale, (if (s.type == SettlementType.TOWN) 22f else 15f) * settScale, overlayFill)
                    }
                }

                // Draw World Parties (armies, lords, caravans, raiders)
                val unitScale = (0.86f + zoom * 0.24f).coerceIn(0.76f, 1.72f)
                val visibleParties = campaign.worldParties
                    .filter { it.defeatedUntilDay <= campaign.day && it.totalHealthy > 0 }
                    .sortedBy { it.y }
                for (p in visibleParties) {
                    val sx = w2sx(p.x)
                    val sy = w2sy(p.y)
                    if (sx < -80f || sx > vw + 80f || sy < -80f || sy > vh + 80f) continue
                    val fc = when {
                        p.type == WorldPartyType.BANDIT -> 0xFFB83A2DL
                        p.type == WorldPartyType.CARAVAN && !p.isPlayerCaravan -> factionColorMap[p.factionId] ?: 0xFFC29A4EL
                        p.isPlayerCaravan || p.type == WorldPartyType.COMMANDER -> campaign.hero.bannerColorHex
                        else -> factionColorMap[p.factionId] ?: 0xFF8F8F8FL
                    }
                    val heading = atan2(p.targetY - p.y, p.targetX - p.x)
                    val moving = !campaign.isPaused && hypot(p.targetX - p.x, p.targetY - p.y) > 4f
                    painter.drawCampaignPartyToken(
                        canvas = nc,
                        sx = sx,
                        sy = sy,
                        facingRad = heading,
                        factionColorHex = fc,
                        isPlayer = false,
                        isCaravan = p.isPlayerCaravan || p.type == WorldPartyType.CARAVAN,
                        isMoving = moving,
                        timeSec = animTimeSec + p.id.hashCode() * 0.03f,
                        scale = unitScale * (if (p.type == WorldPartyType.COMMANDER) 1.08f else 0.94f),
                        context = context,
                        isLordCommander = p.type == WorldPartyType.LORD || p.type == WorldPartyType.COMMANDER,
                        isBandit = p.type == WorldPartyType.BANDIT,
                        culture = if (p.type == WorldPartyType.COMMANDER) campaign.hero.culture else factionCultureMap[p.factionId]
                    )
                    if (p.clashAnimTicks > 0) {
                        val pulse = 18f + sin(animTimeSec * 12f) * 4f
                        overlayStroke.color = Color.argb(235, 255, 168, 52)
                        overlayStroke.strokeWidth = 3.0f
                        nc.drawCircle(sx, sy - 14f, pulse, overlayStroke)
                    }
                }

                // Draw Player Warband Hero Token
                val px = w2sx(campaign.playerX)
                val py = w2sy(campaign.playerY)
                val playerMoving = !campaign.isPaused && (
                    campaign.targetWaypoints.isNotEmpty() ||
                        hypot(campaign.targetX - campaign.playerX, campaign.targetY - campaign.playerY) > 6f
                    )
                painter.drawCampaignPartyToken(
                    canvas = nc,
                    sx = px,
                    sy = py,
                    facingRad = playerHeadingRad,
                    factionColorHex = campaign.hero.bannerColorHex,
                    isPlayer = true,
                    isCaravan = false,
                    isMoving = playerMoving,
                    timeSec = animTimeSec,
                    scale = unitScale * 1.15f,
                    sigil = campaign.clan.bannerSigil ?: campaign.hero.sigil,
                    context = context,
                    culture = campaign.hero.culture
                )

                // Draw Envoys
                for (envoy in campaign.activeEnvoys) {
                    val ex = w2sx(envoy.x)
                    val ey = w2sy(envoy.y)
                    val tx = w2sx(envoy.targetX)
                    val ty = w2sy(envoy.targetY)
                    nc.drawLine(ex, ey, tx, ty, routePaint)
                    overlayFill.color = Color.rgb(232, 192, 86)
                    nc.drawCircle(ex, ey, 7.5f, overlayFill)
                    overlayStroke.color = Color.rgb(26, 20, 14)
                    overlayStroke.strokeWidth = 2f
                    nc.drawCircle(ex, ey, 7.5f, overlayStroke)
                }

                // Tiny soaring flocks of birds drifting lazily across the living world
                overlayStroke.color = Color.argb(145, 34, 30, 26)
                overlayStroke.strokeWidth = 1.6f
                for (f in 0 until 4) {
                    val fx = ((f * vw * 0.34f + animTimeSec * (26f + f * 5f)) % (vw + 140f)) - 70f
                    val fy = vh * (0.20f + f * 0.19f) + sin(animTimeSec * 0.7f + f) * 26f
                    val flap = sin(animTimeSec * 7.5f + f * 1.4f) * 3.0f
                    for (b in 0 until 3) {
                        val bx = fx - b * 12f
                        val by = fy + (b % 2) * 6f
                        nc.drawLine(bx - 5f, by + flap, bx, by, overlayStroke)
                        nc.drawLine(bx, by, bx + 5f, by + flap, overlayStroke)
                    }
                }

                // Draw Crisp Cartographic Labels for Settlements
                textPaint.textSize = (20f * (0.68f + zoom * 0.14f)).coerceIn(14f, 27f)
                for (s in sortedSetts) {
                    val showLabel = when (s.type) {
                        SettlementType.TOWN -> zoom >= 0.72f
                        SettlementType.CASTLE -> zoom >= 1.05f
                        SettlementType.VILLAGE -> zoom >= 1.65f
                    }
                    if (!showLabel) continue
                    val sx = w2sx(s.x)
                    val sy = w2sy(s.y) + (when (s.type) {
                        SettlementType.TOWN -> 24f
                        SettlementType.CASTLE -> 19f
                        SettlementType.VILLAGE -> 15f
                    }) * settScale
                    if (sx < -120f || sx > vw + 120f || sy < -40f || sy > vh + 40f) continue
                    val label = s.name
                    val tw = textPaint.measureText(label)
                    val th = textPaint.textSize
                    val padX = 7f
                    val padY = 4f
                    dstRect.set(sx - tw * 0.5f - padX, sy - th * 0.85f - padY, sx + tw * 0.5f + padX, sy + padY + 2f)
                    textPaint.color = when (s.type) {
                        SettlementType.TOWN -> Color.rgb(252, 232, 178)
                        SettlementType.CASTLE -> Color.rgb(228, 224, 210)
                        SettlementType.VILLAGE -> Color.rgb(198, 204, 186)
                    }
                    nc.drawRoundRect(dstRect, 5f, 5f, labelBg)
                    nc.drawRoundRect(dstRect, 5f, 5f, labelBorder)
                    nc.drawText(label, sx, sy, textPaint)
                }

                // Draw World Party Strength Pill Badges
                val badgeSize = 15.5f
                textPaint.textSize = badgeSize
                for (p in visibleParties) {
                    if (zoom < 1.1f && p.clashAnimTicks <= 0) continue
                    val sx = w2sx(p.x)
                    val sy = w2sy(p.y) - 64f * unitScale
                    if (sx < -80f || sx > vw + 80f || sy < -40f || sy > vh + 40f) continue
                    val txt = when {
                        p.clashAnimTicks > 0 -> "CLASH! ${p.totalHealthy}"
                        zoom >= 2.0f -> "${p.name} (${p.totalHealthy})"
                        else -> "${p.totalHealthy}"
                    }
                    val tw = textPaint.measureText(txt)
                    dstRect.set(sx - tw * 0.5f - 6f, sy - badgeSize * 0.85f - 3f, sx + tw * 0.5f + 6f, sy + 4f)
                    textPaint.color = if (p.clashAnimTicks > 0) Color.rgb(255, 198, 86) else if (p.isPlayerCaravan) Color.rgb(112, 230, 148) else Color.rgb(244, 232, 204)
                    nc.drawRoundRect(dstRect, 4f, 4f, labelBg)
                    nc.drawText(txt, sx, sy, textPaint)
                }

                // Player Warband Label
                val pLabel = "${campaign.hero.name} ($partyHealthy)"
                textPaint.textSize = 18f
                val ptw = textPaint.measureText(pLabel)
                val ply = py - 72f * unitScale
                dstRect.set(px - ptw * 0.5f - 8f, ply - 17f, px + ptw * 0.5f + 8f, ply + 5f)
                textPaint.color = Color.rgb(255, 224, 128)
                nc.drawRoundRect(dstRect, 5f, 5f, labelBg)
                nc.drawRoundRect(dstRect, 5f, 5f, labelBorder)
                nc.drawText(pLabel, px, ply, textPaint)
            }
        }
    }
}
