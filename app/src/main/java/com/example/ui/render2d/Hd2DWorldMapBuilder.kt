package com.example.ui.render2d

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import com.example.data.CalradiaNavGraph
import com.example.data.WorldCatalog
import com.example.model.Settlement
import com.example.model.SettlementType
import com.example.ui.render3d.WorldMath
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Generates and caches a next-level 2400x1600 HD painted medieval world map of Calradia:
 * - Dual-scale FBM-warped multi-biome textures (zero visible tile seams even at close zoom)
 * - 3-tier coastal bathymetry, turquoise shallows, beaches & smooth marching-squares surf/ink shorelines
 * - Patchwork golden wheat farmlands, plowed furrows & farm fences around villages and towns
 * - Dense Y-sorted oak & pine forests, desert oasis palms & mossy highland boulder passes
 * - Monumental interlocking painted alpine mountain ranges with foothill shadow beds
 * - Winding rivers with glints, stone arch bridges, trade roads, rhumb lines & ornate gilded border
 * Also precomputes verified open-water sparkle coordinates and coastal sailing lanes.
 */
object Hd2DWorldMapBuilder {

    const val MAP_BMP_W = 2400
    const val MAP_BMP_H = 1600
    const val WORLD_TO_BMP = MAP_BMP_W.toFloat() / WorldCatalog.MAP_WIDTH // 0.6667f

    private val lock = Any()

    @Volatile
    private var cachedBitmap: Bitmap? = null

    @Volatile
    var seaSparklePoints: List<Pair<Float, Float>> = emptyList()
        private set

    fun getCached(): Bitmap? = cachedBitmap

    fun getOrBuild(context: Context, settlements: List<Settlement>): Bitmap {
        cachedBitmap?.let { if (!it.isRecycled) return it }
        synchronized(lock) {
            cachedBitmap?.let { if (!it.isRecycled) return it }
            val built = buildMapBitmap(context.applicationContext, settlements)
            cachedBitmap = built
            return built
        }
    }

    private fun hash2(x: Int, y: Int): Float {
        var n = x * 374761393 + y * 668265263
        n = (n xor (n ushr 13)) * 1274126177
        return ((n xor (n ushr 16)) and 0x7FFFFFFF).toFloat() / 2147483647f
    }

    private fun smoothNoise(fx: Float, fy: Float): Float {
        val ix = floor(fx).toInt()
        val iy = floor(fy).toInt()
        val tx = fx - ix
        val ty = fy - iy
        val ux = tx * tx * (3f - 2f * tx)
        val uy = ty * ty * (3f - 2f * ty)
        val a = hash2(ix, iy)
        val b = hash2(ix + 1, iy)
        val c = hash2(ix, iy + 1)
        val d = hash2(ix + 1, iy + 1)
        return a + (b - a) * ux + (c - a) * uy + (a - b - c + d) * ux * uy
    }

    private fun fbm(fx: Float, fy: Float): Float =
        smoothNoise(fx, fy) * 0.56f + smoothNoise(fx * 2.13f, fy * 2.13f) * 0.29f + smoothNoise(fx * 4.27f, fy * 4.27f) * 0.15f

    private fun clamp255(v: Float): Int = v.toInt().coerceIn(0, 255)

    private fun buildMapBitmap(context: Context, settlements: List<Settlement>): Bitmap {
        Hd2DTextureBank.prewarm(context)
        val tileMask = Hd2DTextureBank.TILE_SIZE - 1
        val tileShift = 9 // log2(512)

        val meadowPx = Hd2DTextureBank.getPixels(context, Hd2DTextureBank.SurfaceTex.MEADOW)
        val steppePx = Hd2DTextureBank.getPixels(context, Hd2DTextureBank.SurfaceTex.STEPPE)
        val desertPx = Hd2DTextureBank.getPixels(context, Hd2DTextureBank.SurfaceTex.DESERT)
        val snowPx = Hd2DTextureBank.getPixels(context, Hd2DTextureBank.SurfaceTex.SNOW)
        val rockPx = Hd2DTextureBank.getPixels(context, Hd2DTextureBank.SurfaceTex.ROCK)
        val dirtPx = Hd2DTextureBank.getPixels(context, Hd2DTextureBank.SurfaceTex.DIRT)
        val waterPx = Hd2DTextureBank.getPixels(context, Hd2DTextureBank.SurfaceTex.WATER)

        // Coarse elevation & shoreline mask (600x400 -> 4px step at 2400x1600)
        val mW = 600
        val mH = 400
        val landMask = BooleanArray(mW * mH)
        val elevGrid = FloatArray(mW * mH)
        for (my in 0 until mH) {
            val wz = (my + 0.5f) / mH * WorldCatalog.MAP_HEIGHT
            val rowOff = my * mW
            for (mx in 0 until mW) {
                val wx = (mx + 0.5f) / mW * WorldCatalog.MAP_WIDTH
                val h = WorldMath.campaignGroundBedHeight(wx, wz)
                elevGrid[rowOff + mx] = h
                landMask[rowOff + mx] = h > 0.2f
            }
        }

        // Precompute verified deep open-water sparkle coordinates (for animated shimmering ocean glints)
        val sparkles = ArrayList<Pair<Float, Float>>(64)
        for (i in 0 until 220) {
            val sx = 90f + hash2(i * 13, 91) * (WorldCatalog.MAP_WIDTH - 180f)
            val sy = 90f + hash2(i * 29, 37) * (WorldCatalog.MAP_HEIGHT - 180f)
            val mx = ((sx / WorldCatalog.MAP_WIDTH) * mW).toInt().coerceIn(0, mW - 1)
            val my = ((sy / WorldCatalog.MAP_HEIGHT) * mH).toInt().coerceIn(0, mH - 1)
            if (!landMask[my * mW + mx]) {
                sparkles.add(sx to sy)
                if (sparkles.size >= 52) break
            }
        }
        seaSparklePoints = sparkles

        // Fast two-pass chamfer distance transform (distance in coarse cells up to 14)
        val waterDist = ByteArray(mW * mH) { 14 }
        val landEdge = ByteArray(mW * mH) { 14 }
        for (idx in 0 until mW * mH) {
            if (!landMask[idx]) waterDist[idx] = 0 else landEdge[idx] = 0
        }
        for (my in 1 until mH - 1) {
            val r = my * mW
            for (mx in 1 until mW - 1) {
                val idx = r + mx
                waterDist[idx] = min(min(waterDist[idx - 1] + 1, waterDist[idx - mW] + 1), waterDist[idx].toInt()).coerceAtMost(14).toByte()
                landEdge[idx] = min(min(landEdge[idx - 1] + 1, landEdge[idx - mW] + 1), landEdge[idx].toInt()).coerceAtMost(14).toByte()
            }
        }
        for (my in mH - 2 downTo 1) {
            val r = my * mW
            for (mx in mW - 2 downTo 1) {
                val idx = r + mx
                waterDist[idx] = min(min(waterDist[idx + 1] + 1, waterDist[idx + mW] + 1), waterDist[idx].toInt()).coerceAtMost(14).toByte()
                landEdge[idx] = min(min(landEdge[idx + 1] + 1, landEdge[idx + mW] + 1), landEdge[idx].toInt()).coerceAtMost(14).toByte()
            }
        }

        val outPixels = IntArray(MAP_BMP_W * MAP_BMP_H)
        val invScale = WorldCatalog.MAP_WIDTH / MAP_BMP_W // 1.5f

        for (py in 0 until MAP_BMP_H) {
            val wz = py * invScale
            val ty = (py * 2) and tileMask
            val tyRow = ty shl tileShift
            val tyMacro = ((py * 0.65f).toInt()) and tileMask
            val tyMacroRow = tyMacro shl tileShift
            val my = (py shr 2).coerceIn(0, mH - 1)
            val mRow = my * mW
            val outRow = py * MAP_BMP_W

            for (px in 0 until MAP_BMP_W) {
                val wx = px * invScale
                val tx = (px * 2) and tileMask
                val txMacro = ((px * 0.65f).toInt() + 97) and tileMask
                val tIdx = tyRow + tx
                val tMacroIdx = tyMacroRow + txMacro

                val mx = (px shr 2).coerceIn(0, mW - 1)
                val mIdx = mRow + mx
                val isLand = landMask[mIdx]

                val macroNoise = fbm(wx * 0.0028f, wz * 0.0028f)
                val nWarp = (macroNoise - 0.5f) * 240f
                val elev = elevGrid[mIdx]

                if (!isLand) {
                    val wc1 = waterPx[tIdx]
                    val wc2 = waterPx[tMacroIdx]
                    val wr = (((wc1 ushr 16) and 0xFF) * 0.58f + ((wc2 ushr 16) and 0xFF) * 0.42f)
                    val wg = (((wc1 ushr 8) and 0xFF) * 0.58f + ((wc2 ushr 8) and 0xFF) * 0.42f)
                    val wb = ((wc1 and 0xFF) * 0.58f + (wc2 and 0xFF) * 0.42f)

                    val distFromLand = landEdge[mIdx].toFloat() // 0..14
                    val shallow = (1f - (distFromLand / 10.5f)).coerceIn(0f, 1f)
                    val shelfBand = if (distFromLand in 3.8f..5.0f || distFromLand in 8.2f..9.4f) 0.14f else 0f
                    val foam = if (distFromLand in 0.8f..2.2f) (1f - abs(distFromLand - 1.3f) / 0.9f).coerceIn(0f, 1f) * 0.40f else 0f

                    // Rich deep sapphire sea -> cerulean bathymetric shelf -> luminous turquoise shallows
                    var r = wr * 0.56f + 12f + shallow * 52f + shelfBand * 42f
                    var g = wg * 0.72f + 18f + shallow * 98f + shelfBand * 62f
                    var b = wb * 0.86f + 30f + shallow * 76f + shelfBand * 68f
                    val vignette = (1f - (hypot(wx - 1800f, wz - 1200f) / 2400f).coerceIn(0f, 1f)) * 0.18f + 0.82f
                    r = (r * vignette) * (1f - foam) + 230f * foam
                    g = (g * vignette) * (1f - foam) + 246f * foam
                    b = (b * vignette) * (1f - foam) + 252f * foam
                    outPixels[outRow + px] = (0xFF shl 24) or (clamp255(r) shl 16) or (clamp255(g) shl 8) or clamp255(b)
                    continue
                }

                // Dual-scale sampling kills visible repeating square grass/sand tiles at 2.55x zoom!
                val mC = meadowPx[tIdx]
                val mM = meadowPx[tMacroIdx]
                val mr = ((mC ushr 16) and 0xFF) * 0.62f + ((mM ushr 16) and 0xFF) * 0.38f
                val mg = ((mC ushr 8) and 0xFF) * 0.62f + ((mM ushr 8) and 0xFF) * 0.38f
                val mb = (mC and 0xFF) * 0.62f + (mM and 0xFF) * 0.38f

                val sC = steppePx[tIdx]
                val dC = desertPx[tIdx]
                val snC = snowPx[tIdx]
                val rkC = rockPx[tIdx]
                val dtC = dirtPx[tIdx]

                val snowW = ((475f + nWarp * 0.85f - wz) / 175f).coerceIn(0f, 1f) * (((wx - 500f) / 260f).coerceIn(0f, 1f))
                val desertW = ((wz - (1460f + nWarp * 0.9f)) / 210f).coerceIn(0f, 1f)
                val steppeW = ((wx - (2160f + nWarp)) / 420f).coerceIn(0f, 1f) * (1f - desertW * 0.85f) * (1f - snowW * 0.8f)
                val highlandW = ((elev - 8.0f) / 10.0f).coerceIn(0f, 1f)
                val alpineSnowW = ((elev - 19.0f) / 7.5f).coerceIn(0f, 1f) * (1f - desertW * 0.9f)
                val meadowW = (1f - snowW - desertW - steppeW).coerceAtLeast(0f)
                val wSum = (meadowW + steppeW + desertW + snowW).coerceAtLeast(0.001f)

                var r = (mr * meadowW + ((sC ushr 16) and 0xFF) * steppeW + ((dC ushr 16) and 0xFF) * desertW + ((snC ushr 16) and 0xFF) * snowW) / wSum
                var g = (mg * meadowW + ((sC ushr 8) and 0xFF) * steppeW + ((dC ushr 8) and 0xFF) * desertW + ((snC ushr 8) and 0xFF) * snowW) / wSum
                var b = (mb * meadowW + (sC and 0xFF) * steppeW + (dC and 0xFF) * desertW + (snC and 0xFF) * snowW) / wSum

                // Organic macro hue tinting so wide plains feel hand-painted & varied
                val warmth = (macroNoise - 0.5f) * 26f
                r += warmth * 0.9f
                g += warmth * 0.65f
                b -= warmth * 0.35f

                // Blend rocky mountain slopes & high-elevation snow caps
                if (highlandW > 0.01f) {
                    val rw = highlandW * 0.78f
                    r = r * (1f - rw) + ((rkC ushr 16) and 0xFF) * rw
                    g = g * (1f - rw) + ((rkC ushr 8) and 0xFF) * rw
                    b = b * (1f - rw) + (rkC and 0xFF) * rw
                }
                if (alpineSnowW > 0.01f) {
                    val sw = alpineSnowW * 0.88f
                    r = r * (1f - sw) + ((snC ushr 16) and 0xFF) * sw
                    g = g * (1f - sw) + ((snC ushr 8) and 0xFF) * sw
                    b = b * (1f - sw) + (snC and 0xFF) * sw
                }

                // Warm golden sandy beaches right along coastlines
                val distWater = waterDist[mIdx].toFloat()
                if (distWater <= 2.8f) {
                    val beachW = (1f - (distWater - 0.6f) / 2.2f).coerceIn(0f, 1f) * 0.64f
                    val dr = ((dtC ushr 16) and 0xFF) * 0.98f + 26f
                    val dg = ((dtC ushr 8) and 0xFF) * 0.96f + 20f
                    val db = (dtC and 0xFF) * 0.84f + 6f
                    r = r * (1f - beachW) + dr * beachW
                    g = g * (1f - beachW) + dg * beachW
                    b = b * (1f - beachW) + db * beachW
                }

                // Crisp NW directional topographic relief hill-shading for rich tactile 2D depth
                val hL = if (mx > 0) elevGrid[mIdx - 1] else elev
                val hR = if (mx < mW - 1) elevGrid[mIdx + 1] else elev
                val hU = if (my > 0) elevGrid[mIdx - mW] else elev
                val hD = if (my < mH - 1) elevGrid[mIdx + mW] else elev
                val gx = (hR - hL) * 0.5f
                val gz = (hD - hU) * 0.5f
                val shade = (1.0f - (gx * 0.045f + gz * 0.050f)).coerceIn(0.68f, 1.24f)

                // Warm painterly sunlit palette glaze
                r = r * shade * 1.03f + 4f
                g = g * shade * 1.01f + 2f
                b = b * shade * 0.93f

                outPixels[outRow + px] = (0xFF shl 24) or (clamp255(r) shl 16) or (clamp255(g) shl 8) or clamp255(b)
            }
        }

        val bitmap = Bitmap.createBitmap(MAP_BMP_W, MAP_BMP_H, Bitmap.Config.ARGB_8888)
        bitmap.setPixels(outPixels, 0, MAP_BMP_W, 0, 0, MAP_BMP_W, MAP_BMP_H)

        val canvas = Canvas(bitmap)
        drawCartographicSeaLines(canvas)
        drawRivers(canvas)
        drawCoastlineInk(canvas, landMask, mW, mH)
        drawFarmlands(canvas, settlements)
        drawRoads(canvas, context)
        drawBridges(canvas, context)
        drawDesertOasisPalms(canvas, settlements)
        drawForestsAndWilderness(canvas, context, settlements)
        drawIllustratedMountains(canvas, context)
        drawCompassRose(canvas, 240f, 1360f, 118f)
        drawAtmosphericVignette(canvas)
        drawMapBorderFrame(canvas)

        return bitmap
    }

    private fun drawCartographicSeaLines(canvas: Canvas) {
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(30, 232, 220, 182)
            strokeWidth = 1.3f
            style = Paint.Style.STROKE
        }
        val cx = 240f
        val cy = 1360f
        for (i in 0 until 16) {
            val a = i * (PI.toFloat() / 8f)
            canvas.drawLine(cx, cy, cx + cos(a) * 2600f, cy + sin(a) * 2600f, linePaint)
        }
        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(20, 236, 224, 194)
            strokeWidth = 1.1f
            pathEffect = DashPathEffect(floatArrayOf(10f, 14f), 0f)
        }
        var gx = 200f
        while (gx < MAP_BMP_W) {
            canvas.drawLine(gx, 0f, gx, MAP_BMP_H.toFloat(), gridPaint)
            gx += 300f
        }
        var gy = 200f
        while (gy < MAP_BMP_H) {
            canvas.drawLine(0f, gy, MAP_BMP_W.toFloat(), gy, gridPaint)
            gy += 300f
        }
    }

    private fun drawFarmlands(canvas: Canvas, settlements: List<Settlement>) {
        // Golden medieval wheat plots, plowed soil & timber fence lines surrounding villages & towns!
        val wheatGold = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(148, 206, 178, 86); style = Paint.Style.FILL }
        val wheatPale = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(138, 176, 166, 78); style = Paint.Style.FILL }
        val plowed = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(135, 134, 102, 64); style = Paint.Style.FILL }
        val furrow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(95, 86, 64, 34); strokeWidth = 1.1f; style = Paint.Style.STROKE }
        val fence = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(150, 74, 52, 30); strokeWidth = 1.5f; style = Paint.Style.STROKE }
        val tmpRect = RectF()

        for ((idx, s) in settlements.withIndex()) {
            // Skip desert dunes & frozen northern tundra farms
            if (s.y > 1680f || s.y < 395f) continue
            val patchCount = when (s.type) {
                SettlementType.TOWN -> 7
                SettlementType.VILLAGE -> 6
                SettlementType.CASTLE -> 3
            }
            for (p in 0 until patchCount) {
                val seed = idx * 47 + p * 19
                val ang = hash2(seed, 11) * 2f * PI.toFloat()
                val dist = (46f + hash2(seed, 13) * (if (s.type == SettlementType.TOWN) 52f else 38f))
                val wx = s.x + cos(ang) * dist
                val wz = s.y + sin(ang) * dist
                if (!CalradiaNavGraph.isWalkableLand(wx, wz)) continue
                if (CalradiaNavGraph.isPointNearRoad(wx, wz, 22f)) continue

                val bx = wx * WORLD_TO_BMP
                val by = wz * WORLD_TO_BMP
                val pw = 18f + hash2(seed, 17) * 16f
                val ph = 11f + hash2(seed, 19) * 10f
                val rot = (hash2(seed, 23) - 0.5f) * 60f

                canvas.save()
                canvas.translate(bx, by)
                canvas.rotate(rot)
                tmpRect.set(-pw * 0.5f, -ph * 0.5f, pw * 0.5f, ph * 0.5f)
                val patchFill = when (p % 3) {
                    0 -> wheatGold
                    1 -> wheatPale
                    else -> plowed
                }
                canvas.drawRoundRect(tmpRect, 2.5f, 2.5f, patchFill)
                var fy = -ph * 0.34f
                while (fy <= ph * 0.36f) {
                    canvas.drawLine(-pw * 0.44f, fy, pw * 0.44f, fy, furrow)
                    fy += 3.2f
                }
                canvas.drawRoundRect(tmpRect, 2.5f, 2.5f, fence)
                canvas.restore()
            }
        }
    }

    private fun drawDesertOasisPalms(canvas: Canvas, settlements: List<Settlement>) {
        val trunk = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(104, 72, 40); strokeWidth = 2.6f; strokeCap = Paint.Cap.ROUND; style = Paint.Style.STROKE }
        val leafDark = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(48, 98, 42); strokeWidth = 2.2f; strokeCap = Paint.Cap.ROUND; style = Paint.Style.STROKE }
        val leafLit = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(86, 138, 56); strokeWidth = 2.0f; strokeCap = Paint.Cap.ROUND; style = Paint.Style.STROKE }
        val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(65, 22, 18, 10); style = Paint.Style.FILL }

        for ((idx, s) in settlements.withIndex()) {
            if (s.y <= 1560f) continue
            for (p in 0 until 8) {
                val seed = idx * 31 + p * 7
                val ang = hash2(seed, 3) * 2f * PI.toFloat()
                val dist = 36f + hash2(seed, 5) * 64f
                val wx = s.x + cos(ang) * dist
                val wz = s.y + sin(ang) * dist
                if (!CalradiaNavGraph.isWalkableLand(wx, wz)) continue
                val bx = wx * WORLD_TO_BMP
                val by = wz * WORLD_TO_BMP
                canvas.drawOval(bx - 6f, by - 2f, bx + 8f, by + 3.5f, shadow)
                val cx = bx + (if (p % 2 == 0) 2.5f else -2.5f)
                val cy = by - 11f
                canvas.drawLine(bx, by, cx, cy, trunk)
                for (f in 0 until 6) {
                    val fa = f * (PI.toFloat() / 3f) + (seed % 5) * 0.1f
                    canvas.drawLine(cx, cy, cx + cos(fa) * 8.5f, cy + sin(fa) * 5.5f + 2.5f, if (f % 2 == 0) leafDark else leafLit)
                }
            }
        }
    }

    private fun drawCoastlineInk(canvas: Canvas, landMask: BooleanArray, mW: Int, mH: Int) {
        val surfOuter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(46, 200, 238, 248)
            strokeWidth = 10.5f
            strokeCap = Paint.Cap.ROUND
            style = Paint.Style.STROKE
        }
        val foamPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(110, 234, 248, 254)
            strokeWidth = 3.8f
            strokeCap = Paint.Cap.ROUND
            style = Paint.Style.STROKE
        }
        val inkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(165, 34, 26, 16)
            strokeWidth = 2.1f
            strokeCap = Paint.Cap.ROUND
            style = Paint.Style.STROKE
        }
        val step = MAP_BMP_W.toFloat() / mW // 4f
        val coastPath = Path()
        for (my in 0 until mH - 1) {
            val r = my * mW
            val y = my * step
            val yMid = y + step * 0.5f
            val yBot = y + step
            for (mx in 0 until mW - 1) {
                val tl = if (landMask[r + mx]) 8 else 0
                val tr = if (landMask[r + mx + 1]) 4 else 0
                val br = if (landMask[r + mx + mW + 1]) 2 else 0
                val bl = if (landMask[r + mx + mW]) 1 else 0
                val code = tl or tr or br or bl
                if (code == 0 || code == 15) continue
                val x = mx * step
                val xMid = x + step * 0.5f
                val xRgt = x + step
                when (code) {
                    1, 14 -> { coastPath.moveTo(x, yMid); coastPath.lineTo(xMid, yBot) }
                    2, 13 -> { coastPath.moveTo(xMid, yBot); coastPath.lineTo(xRgt, yMid) }
                    3, 12 -> { coastPath.moveTo(x, yMid); coastPath.lineTo(xRgt, yMid) }
                    4, 11 -> { coastPath.moveTo(xMid, y); coastPath.lineTo(xRgt, yMid) }
                    5 -> {
                        coastPath.moveTo(x, yMid); coastPath.lineTo(xMid, y)
                        coastPath.moveTo(xMid, yBot); coastPath.lineTo(xRgt, yMid)
                    }
                    6, 9 -> { coastPath.moveTo(xMid, y); coastPath.lineTo(xMid, yBot) }
                    7, 8 -> { coastPath.moveTo(x, yMid); coastPath.lineTo(xMid, y) }
                    10 -> {
                        coastPath.moveTo(x, yMid); coastPath.lineTo(xMid, yBot)
                        coastPath.moveTo(xMid, y); coastPath.lineTo(xRgt, yMid)
                    }
                }
            }
        }
        canvas.drawPath(coastPath, surfOuter)
        canvas.drawPath(coastPath, foamPaint)
        canvas.drawPath(coastPath, inkPaint)
    }

    private fun drawRivers(canvas: Canvas) {
        val bankPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(185, 118, 108, 76)
            strokeWidth = 19f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            style = Paint.Style.STROKE
        }
        val shallowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(42, 128, 146)
            strokeWidth = 13f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            style = Paint.Style.STROKE
        }
        val deepPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(20, 82, 110)
            strokeWidth = 7.5f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            style = Paint.Style.STROKE
        }
        val glintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(128, 185, 232, 244)
            strokeWidth = 2.0f
            strokeCap = Paint.Cap.ROUND
            pathEffect = DashPathEffect(floatArrayOf(15f, 22f), 0f)
            style = Paint.Style.STROKE
        }

        for (poly in WorldMath.riverPolylines) {
            if (poly.size < 2) continue
            val path = Path()
            path.moveTo(poly[0].first * WORLD_TO_BMP, poly[0].second * WORLD_TO_BMP)
            for (i in 1 until poly.size - 1) {
                val mx = (poly[i].first + poly[i + 1].first) * 0.5f * WORLD_TO_BMP
                val my = (poly[i].second + poly[i + 1].second) * 0.5f * WORLD_TO_BMP
                path.quadTo(poly[i].first * WORLD_TO_BMP, poly[i].second * WORLD_TO_BMP, mx, my)
            }
            val last = poly.last()
            path.lineTo(last.first * WORLD_TO_BMP, last.second * WORLD_TO_BMP)
            canvas.drawPath(path, bankPaint)
            canvas.drawPath(path, shallowPaint)
            canvas.drawPath(path, deepPaint)
            canvas.drawPath(path, glintPaint)
        }
    }

    private fun drawRoads(canvas: Canvas, context: Context) {
        val nodeMap = CalradiaNavGraph.roadNodes.associateBy { it.id }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(135, 58, 42, 26)
            strokeWidth = 8.4f
            strokeCap = Paint.Cap.ROUND
            style = Paint.Style.STROKE
        }
        val roadPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = Hd2DTextureBank.getShader(context, Hd2DTextureBank.SurfaceTex.DIRT)
            strokeWidth = 5.4f
            strokeCap = Paint.Cap.ROUND
            style = Paint.Style.STROKE
        }
        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(110, 232, 206, 158)
            strokeWidth = 2.0f
            strokeCap = Paint.Cap.ROUND
            pathEffect = DashPathEffect(floatArrayOf(8f, 11f), 0f)
            style = Paint.Style.STROKE
        }

        for (edge in CalradiaNavGraph.roadEdges) {
            if (edge.isBridge) continue
            val a = nodeMap[edge.a] ?: continue
            val b = nodeMap[edge.b] ?: continue
            val ax = a.x * WORLD_TO_BMP
            val ay = a.y * WORLD_TO_BMP
            val bx = b.x * WORLD_TO_BMP
            val by = b.y * WORLD_TO_BMP
            canvas.drawLine(ax, ay, bx, by, borderPaint)
            canvas.drawLine(ax, ay, bx, by, roadPaint)
            canvas.drawLine(ax, ay, bx, by, trackPaint)
        }
    }

    private fun drawBridges(canvas: Canvas, context: Context) {
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(85, 10, 18, 22); style = Paint.Style.FILL }
        val deckPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = Hd2DTextureBank.getShader(context, Hd2DTextureBank.SurfaceTex.STONE)
            style = Paint.Style.FILL
        }
        val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(62, 52, 42); strokeWidth = 2.4f; style = Paint.Style.STROKE }
        val parapetPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(216, 206, 186); strokeWidth = 3.0f; style = Paint.Style.STROKE }

        for (b in CalradiaNavGraph.bridges) {
            val x1 = b.x1 * WORLD_TO_BMP
            val y1 = b.y1 * WORLD_TO_BMP
            val x2 = b.x2 * WORLD_TO_BMP
            val y2 = b.y2 * WORLD_TO_BMP
            val dx = x2 - x1
            val dy = y2 - y1
            val len = hypot(dx, dy).coerceAtLeast(1f)
            val nx = -dy / len
            val ny = dx / len
            val hw = (b.halfWidth * WORLD_TO_BMP * 0.70f).coerceIn(7.5f, 15f)

            val shadowPath = Path().apply {
                moveTo(x1 + nx * hw + 3f, y1 + ny * hw + 5f)
                lineTo(x2 + nx * hw + 3f, y2 + ny * hw + 5f)
                lineTo(x2 - nx * hw + 3f, y2 - ny * hw + 5f)
                lineTo(x1 - nx * hw + 3f, y1 - ny * hw + 5f)
                close()
            }
            val deckPath = Path().apply {
                moveTo(x1 + nx * hw, y1 + ny * hw)
                lineTo(x2 + nx * hw, y2 + ny * hw)
                lineTo(x2 - nx * hw, y2 - ny * hw)
                lineTo(x1 - nx * hw, y1 - ny * hw)
                close()
            }
            canvas.drawPath(shadowPath, shadowPaint)
            canvas.drawPath(deckPath, deckPaint)
            canvas.drawPath(deckPath, rimPaint)
            canvas.drawLine(x1 + nx * (hw - 1.5f), y1 + ny * (hw - 1.5f), x2 + nx * (hw - 1.5f), y2 + ny * (hw - 1.5f), parapetPaint)
            canvas.drawLine(x1 - nx * (hw - 1.5f), y1 - ny * (hw - 1.5f), x2 - nx * (hw - 1.5f), y2 - ny * (hw - 1.5f), parapetPaint)
        }
    }

    private fun drawForestsAndWilderness(canvas: Canvas, context: Context, settlements: List<Settlement>) {
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(74, 14, 18, 10); style = Paint.Style.FILL }
        val spritePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val snowFilter = PorterDuffColorFilter(Color.argb(96, 224, 238, 250), PorterDuff.Mode.SRC_ATOP)
        val steppeFilter = PorterDuffColorFilter(Color.argb(56, 186, 152, 72), PorterDuff.Mode.SRC_ATOP)
        val oakBmp = Hd2DTextureBank.getPropSprite(context, Hd2DTextureBank.PropSprite.OAK_TREE)
        val pineBmp = Hd2DTextureBank.getPropSprite(context, Hd2DTextureBank.PropSprite.PINE_TREE)
        val boulderBmp = Hd2DTextureBank.getPropSprite(context, Hd2DTextureBank.PropSprite.BOULDER_CLUSTER)
        val tmpRect = RectF()

        data class MapProp(val bx: Float, val by: Float, val scale: Float, val kind: Int, val isSnowy: Boolean, val isSteppe: Boolean, val flip: Boolean)
        val props = ArrayList<MapProp>(WorldMath.forestZones.size * 44 + 120)

        fun nearAnySettlement(wx: Float, wz: Float, minDist: Float): Boolean {
            for (s in settlements) {
                if (hypot(s.x - wx, s.y - wz) < minDist) return true
            }
            return false
        }

        // Dense lush ancient woodland groves
        for ((idx, zone) in WorldMath.forestZones.withIndex()) {
            val (fx, fz) = zone
            val treeCount = 42
            for (t in 0 until treeCount) {
                val seed = idx * 131 + t * 17
                val ang = hash2(seed, 1) * 2f * PI.toFloat()
                val rad = sqrt(hash2(seed, 2)) * 155f
                val wx = fx + cos(ang) * rad
                val wz = fz + sin(ang) * rad
                if (!CalradiaNavGraph.isWalkableLand(wx, wz)) continue
                if (CalradiaNavGraph.isPointNearRoad(wx, wz, 34f)) continue
                if (nearAnySettlement(wx, wz, 56f)) continue

                val bx = wx * WORLD_TO_BMP
                val by = wz * WORLD_TO_BMP
                val scale = 0.90f + hash2(seed, 3) * 0.62f
                val isPine = wz < 690f || hash2(seed, 4) > 0.52f
                props.add(MapProp(bx, by, scale, if (isPine) 1 else 0, wz < 415f, wx > 2180f && wz > 460f && wz < 1460f, (seed and 1) == 1))
            }
        }

        // Scattered wilderness groves & craggy boulders between towns so the world never feels empty
        for (i in 0 until 210) {
            val seed = i * 53 + 777
            val wx = 180f + hash2(seed, 21) * (WorldCatalog.MAP_WIDTH - 360f)
            val wz = 180f + hash2(seed, 23) * (WorldCatalog.MAP_HEIGHT - 360f)
            if (wz > 1520f) continue
            if (!CalradiaNavGraph.isWalkableLand(wx, wz)) continue
            if (CalradiaNavGraph.isPointNearRoad(wx, wz, 34f)) continue
            if (nearAnySettlement(wx, wz, 64f)) continue

            val bx = wx * WORLD_TO_BMP
            val by = wz * WORLD_TO_BMP
            val scale = 0.72f + hash2(seed, 29) * 0.45f
            val isBoulder = (i % 5 == 0)
            val kind = if (isBoulder) 2 else if (wz < 690f || i % 2 == 0) 1 else 0
            props.add(MapProp(bx, by, scale, kind, wz < 415f, wx > 2180f, (seed and 1) == 1))
        }

        props.sortBy { it.by }
        for (p in props) {
            val bmp = when (p.kind) {
                0 -> oakBmp
                1 -> pineBmp
                else -> boulderBmp
            }
            if (bmp == null || bmp.isRecycled) continue
            val th = when (p.kind) {
                1 -> 40f * p.scale
                0 -> 36f * p.scale
                else -> 24f * p.scale
            }
            val tw = th * (bmp.width.toFloat() / bmp.height.coerceAtLeast(1))
            canvas.drawOval(p.bx - tw * 0.40f, p.by - 2f, p.bx + tw * 0.46f, p.by + 6.5f * p.scale, shadowPaint)
            spritePaint.colorFilter = when {
                p.isSnowy -> snowFilter
                p.isSteppe && p.kind != 2 -> steppeFilter
                else -> null
            }
            tmpRect.set(p.bx - tw * 0.5f, p.by - th + 4f, p.bx + tw * 0.5f, p.by + 4f)
            if (p.flip) {
                canvas.save()
                canvas.scale(-1f, 1f, p.bx, p.by)
                canvas.drawBitmap(bmp, null, tmpRect, spritePaint)
                canvas.restore()
            } else {
                canvas.drawBitmap(bmp, null, tmpRect, spritePaint)
            }
        }
        spritePaint.colorFilter = null
    }

    private fun drawIllustratedMountains(canvas: Canvas, context: Context) {
        val mountainBmp = Hd2DTextureBank.getPropSprite(context, Hd2DTextureBank.PropSprite.MOUNTAIN_RANGE) ?: return
        val spritePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val foothillShadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(82, 16, 18, 12); style = Paint.Style.FILL }
        val desertFilter = PorterDuffColorFilter(Color.argb(122, 198, 134, 72), PorterDuff.Mode.SRC_ATOP)
        val snowFilter = PorterDuffColorFilter(Color.argb(72, 226, 240, 255), PorterDuff.Mode.SRC_ATOP)
        val tmpRect = RectF()
        val aspect = mountainBmp.height.toFloat() / mountainBmp.width.coerceAtLeast(1)

        data class RangeStamp(val bx: Float, val by: Float, val w: Float, val flip: Boolean, val desert: Boolean, val snow: Boolean)
        val stamps = ArrayList<RangeStamp>(WorldMath.mountainRidges.size * 3)

        for ((idx, ridge) in WorldMath.mountainRidges.withIndex()) {
            val (rx, rz, rr) = ridge
            val isDesert = rz > 1620f
            val isSnow = rz < 540f
            val count = if (rr > 135f) 4 else 2
            for (p in 0 until count) {
                val seed = idx * 37 + p * 19
                val ox = (hash2(seed, 5) - 0.5f) * rr * 0.80f
                val oy = (hash2(seed, 6) - 0.5f) * rr * 0.42f
                val bx = (rx + ox) * WORLD_TO_BMP
                val by = (rz + oy) * WORLD_TO_BMP
                val w = (108f + rr * 0.34f + hash2(seed, 7) * 42f).coerceIn(102f, 200f)
                stamps.add(RangeStamp(bx, by, w, (seed and 1) == 1, isDesert, isSnow))
            }
        }
        stamps.sortBy { it.by }
        for (st in stamps) {
            val h = st.w * aspect
            canvas.drawOval(st.bx - st.w * 0.48f, st.by - h * 0.14f, st.bx + st.w * 0.50f, st.by + h * 0.22f, foothillShadow)
            spritePaint.colorFilter = when {
                st.desert -> desertFilter
                st.snow -> snowFilter
                else -> null
            }
            tmpRect.set(st.bx - st.w * 0.5f, st.by - h * 0.72f, st.bx + st.w * 0.5f, st.by + h * 0.28f)
            if (st.flip) {
                canvas.save()
                canvas.scale(-1f, 1f, st.bx, st.by)
                canvas.drawBitmap(mountainBmp, null, tmpRect, spritePaint)
                canvas.restore()
            } else {
                canvas.drawBitmap(mountainBmp, null, tmpRect, spritePaint)
            }
        }
        spritePaint.colorFilter = null
    }

    private fun drawAtmosphericVignette(canvas: Canvas) {
        val vignette = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                MAP_BMP_W * 0.5f, MAP_BMP_H * 0.5f,
                MAP_BMP_W * 0.68f,
                intArrayOf(Color.argb(0, 0, 0, 0), Color.argb(0, 0, 0, 0), Color.argb(92, 10, 16, 20)),
                floatArrayOf(0f, 0.62f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, MAP_BMP_W.toFloat(), MAP_BMP_H.toFloat(), vignette)
        val sun = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, MAP_BMP_W.toFloat(), MAP_BMP_H.toFloat(),
                Color.argb(30, 255, 232, 174),
                Color.argb(20, 18, 28, 44),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, MAP_BMP_W.toFloat(), MAP_BMP_H.toFloat(), sun)
    }

    private fun drawCompassRose(canvas: Canvas, cx: Float, cy: Float, r: Float) {
        val outerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(150, 232, 194, 114)
            strokeWidth = 2.4f
            style = Paint.Style.STROKE
        }
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(cx, cy, r, Color.argb(110, 14, 32, 46), Color.argb(0, 14, 32, 46), Shader.TileMode.CLAMP)
        }
        canvas.drawCircle(cx, cy, r, bgPaint)
        canvas.drawCircle(cx, cy, r * 0.88f, outerPaint)
        canvas.drawCircle(cx, cy, r * 0.72f, outerPaint)

        val goldLight = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(198, 244, 212, 134); style = Paint.Style.FILL }
        val goldDark = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(175, 138, 98, 42); style = Paint.Style.FILL }
        for (i in 0 until 8) {
            val a = i * (PI.toFloat() / 4f) - PI.toFloat() * 0.5f
            val tipR = if (i % 2 == 0) r * 0.94f else r * 0.62f
            val baseR = r * 0.16f
            val pL = Path().apply {
                moveTo(cx + cos(a) * tipR, cy + sin(a) * tipR)
                lineTo(cx, cy)
                lineTo(cx + cos(a - 0.35f) * baseR, cy + sin(a - 0.35f) * baseR)
                close()
            }
            val pR = Path().apply {
                moveTo(cx + cos(a) * tipR, cy + sin(a) * tipR)
                lineTo(cx + cos(a + 0.35f) * baseR, cy + sin(a + 0.35f) * baseR)
                lineTo(cx, cy)
                close()
            }
            canvas.drawPath(pL, goldLight)
            canvas.drawPath(pR, goldDark)
        }
        canvas.drawCircle(cx, cy, r * 0.12f, goldLight)
        canvas.drawCircle(cx, cy, r * 0.12f, outerPaint)
        val nPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(230, 248, 228, 168)
            textSize = 24f
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
        canvas.drawText("N", cx, cy - r * 1.01f, nPaint)
    }

    private fun drawMapBorderFrame(canvas: Canvas) {
        val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(175, 212, 172, 92)
            strokeWidth = 6f
            style = Paint.Style.STROKE
        }
        val innerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(140, 42, 30, 16)
            strokeWidth = 2.6f
            style = Paint.Style.STROKE
        }
        val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(150, 232, 198, 118)
            strokeWidth = 2.2f
        }
        canvas.drawRect(RectF(8f, 8f, MAP_BMP_W - 8f, MAP_BMP_H - 8f), framePaint)
        canvas.drawRect(RectF(20f, 20f, MAP_BMP_W - 20f, MAP_BMP_H - 20f), innerPaint)
        // Cartographic degree ticks along top/bottom/left/right margins
        var x = 100f
        while (x < MAP_BMP_W - 80f) {
            canvas.drawLine(x, 8f, x, 20f, tickPaint)
            canvas.drawLine(x, MAP_BMP_H - 20f, x, MAP_BMP_H - 8f, tickPaint)
            x += 120f
        }
        var y = 100f
        while (y < MAP_BMP_H - 80f) {
            canvas.drawLine(8f, y, 20f, y, tickPaint)
            canvas.drawLine(MAP_BMP_W - 20f, y, MAP_BMP_W - 8f, y, tickPaint)
            y += 120f
        }
    }
}
