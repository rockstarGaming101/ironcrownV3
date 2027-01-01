package com.example.ui.render2d

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import com.example.model.BannerSigil
import com.example.model.BattleBiome
import com.example.model.BattleObstacle
import com.example.model.BattleUnit
import com.example.model.CultureId
import com.example.model.ObstacleKind
import com.example.model.Settlement
import com.example.model.SettlementType
import com.example.model.TroopFormation
import com.example.model.WeaponKind
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Pure 2D HD Painter using hand-painted Battle Brothers / Banner Saga style cutout sprites
 * with cached faction heraldic cloth recoloring, grounded zero-bounce cavalry animations,
 * dynamic billowing lance pennants & capes, crisp steel swing arcs, mossy boulder clusters,
 * detailed masonry walls & gates, and illustrated campaign settlements & caravans.
 *
 * Strictly zero 3D, zero OpenGL, zero ground blood/mud decals, zero horse jumping.
 */
class Hd2DUnitSpritePainter {

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val spritePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    private val snowTint = PorterDuffColorFilter(Color.argb(96, 224, 238, 252), PorterDuff.Mode.SRC_ATOP)
    private val steppeTint = PorterDuffColorFilter(Color.argb(56, 186, 152, 72), PorterDuff.Mode.SRC_ATOP)
    private val desertRockTint = PorterDuffColorFilter(Color.argb(92, 198, 146, 82), PorterDuff.Mode.SRC_ATOP)
    private val hitFlashFilter = PorterDuffColorFilter(Color.argb(175, 255, 250, 240), PorterDuff.Mode.SRC_ATOP)
    private val fallenFilter = PorterDuffColorFilter(Color.argb(98, 36, 32, 26), PorterDuff.Mode.SRC_ATOP)
    private val heroGoldTint = PorterDuffColorFilter(Color.argb(26, 255, 218, 118), PorterDuff.Mode.SRC_ATOP)
    private val levyTint = PorterDuffColorFilter(Color.argb(38, 112, 86, 56), PorterDuff.Mode.SRC_ATOP)
    private val banditTint = PorterDuffColorFilter(Color.argb(66, 58, 42, 34), PorterDuff.Mode.SRC_ATOP)
    private val asaraiTint = PorterDuffColorFilter(Color.argb(26, 218, 168, 86), PorterDuff.Mode.SRC_ATOP)
    private val styrgjaTint = PorterDuffColorFilter(Color.argb(24, 152, 186, 218), PorterDuff.Mode.SRC_ATOP)
    private val battaniaTint = PorterDuffColorFilter(Color.argb(24, 96, 138, 88), PorterDuff.Mode.SRC_ATOP)
    private val khuzaarTint = PorterDuffColorFilter(Color.argb(24, 198, 156, 86), PorterDuff.Mode.SRC_ATOP)

    private val tmpPath = Path()
    private val tmpRect = RectF()

    private fun shadeColor(rgb: Int, factor: Float): Int {
        val r = (((rgb ushr 16) and 0xFF) * factor).toInt().coerceIn(0, 255)
        val g = (((rgb ushr 8) and 0xFF) * factor).toInt().coerceIn(0, 255)
        val b = ((rgb and 0xFF) * factor).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    /**
     * Draws a hand-painted HD 2D medieval unit (cavalry, infantry, or archer) anchored at
     * its grounded feet/hooves point (sx, sy). Horses stay planted with zero vertical bounce.
     */
    fun drawBattleUnit(
        canvas: Canvas,
        context: Context,
        u: BattleUnit,
        sx: Float,
        sy: Float,
        scale: Float,
        timeSec: Float,
        isSelected: Boolean
    ) {
        val seed = u.id.hashCode()
        val facingRight = cos(u.facingAngle) >= -0.05f
        val factionRgb = (u.colorHex and 0xFFFFFFL).toInt()
        val factionColor = factionRgb or (0xFF shl 24)
        val speed = hypot(u.vx, u.vy)
        val moveWeight = (speed / 82f).coerceIn(0f, 1f)
        val phase = timeSec * (if (u.isMounted) 6.2f else 7.4f) + (seed and 0xFF) * 0.09f
        val hitFlash = (u.hitFlashTimer / 0.18f).coerceIn(0f, 1f)
        val swingT = if (u.swingAnimTimer > 0f) (1f - (u.swingAnimTimer / 0.45f).coerceIn(0f, 1f)) else 0f

        // Clean crisp selection ring for player units (bright gold for Hero)
        if (u.alive && (u.isHero || isSelected)) {
            stroke.color = if (u.isHero) Color.argb(240, 255, 214, 92) else Color.argb(145, 232, 198, 114)
            stroke.strokeWidth = (if (u.isHero) 2.6f else 1.6f) * scale.coerceAtLeast(0.7f)
            val rx = (if (u.isMounted) 28f else 16f) * scale
            val ry = rx * 0.36f
            tmpRect.set(sx - rx, sy - ry, sx + rx, sy + ry)
            canvas.drawOval(tmpRect, stroke)
            if (u.isHero) {
                fill.color = Color.argb(38, 255, 214, 96)
                canvas.drawOval(tmpRect, fill)
            }
        }

        // Grounded directional contact shadow directly beneath hooves/boots
        fill.color = Color.argb(if (u.alive) 86 else 52, 14, 16, 10)
        val shRx = (if (u.isMounted) 29f else 15.5f) * scale
        val shRy = (if (u.isMounted) 9.5f else 5.5f) * scale
        tmpRect.set(sx - shRx, sy - shRy * 0.48f, sx + shRx * 1.12f, sy + shRy * 0.85f)
        canvas.drawOval(tmpRect, fill)

        val prop = resolveBattleUnitSprite(u)
        val bmp = Hd2DTextureBank.getFactionUnitSprite(context, prop, factionRgb)
            ?: Hd2DTextureBank.getPropSprite(context, prop)
            ?: return

        // Distinct silhouette height hierarchy by unit class, rank & noble tier
        val tierScale = when {
            u.isHero -> 1.12f
            u.isCommanderLord -> 1.08f
            u.tier >= 5 -> 1.06f
            u.tier <= 2 -> 0.94f
            else -> 1.0f
        }
        val baseH = (when (prop) {
            Hd2DTextureBank.PropSprite.UNIT_HERO_LORD,
            Hd2DTextureBank.PropSprite.UNIT_VLA_BANNER_KNIGHT,
            Hd2DTextureBank.PropSprite.UNIT_EMP_ELITE_CATAPHRACT,
            Hd2DTextureBank.PropSprite.UNIT_STY_DRUZHINNIK_CHAMP,
            Hd2DTextureBank.PropSprite.UNIT_ASA_VANGUARD_FARIS -> 84f
            Hd2DTextureBank.PropSprite.UNIT_EMP_CATAPHRACT,
            Hd2DTextureBank.PropSprite.UNIT_VLA_CHAMPION,
            Hd2DTextureBank.PropSprite.UNIT_ASA_MAMLUKE_CAV,
            Hd2DTextureBank.PropSprite.UNIT_KHU_KHAN_GUARD -> 82f
            Hd2DTextureBank.PropSprite.UNIT_CAVALRY,
            Hd2DTextureBank.PropSprite.UNIT_VLA_VANGUARD,
            Hd2DTextureBank.PropSprite.UNIT_EMP_EQUITE,
            Hd2DTextureBank.PropSprite.UNIT_EMP_HEAVY_HORSEMAN,
            Hd2DTextureBank.PropSprite.UNIT_EMP_BUCELLARII,
            Hd2DTextureBank.PropSprite.UNIT_STY_DRUZHINNIK,
            Hd2DTextureBank.PropSprite.UNIT_ASA_FARIS,
            Hd2DTextureBank.PropSprite.UNIT_KHU_LANCER,
            Hd2DTextureBank.PropSprite.UNIT_MERC_WATCHMAN -> 78f
            Hd2DTextureBank.PropSprite.UNIT_VLA_SQUIRE,
            Hd2DTextureBank.PropSprite.UNIT_KHU_RAIDER,
            Hd2DTextureBank.PropSprite.UNIT_ASA_MAMLUKE_REGULAR -> 75f
            Hd2DTextureBank.PropSprite.UNIT_HORSE_ARCHER,
            Hd2DTextureBank.PropSprite.UNIT_KHU_HORSE_ARCHER,
            Hd2DTextureBank.PropSprite.UNIT_BAT_RAIDER_CAV,
            Hd2DTextureBank.PropSprite.UNIT_BAT_HORSEMAN -> 74f
            Hd2DTextureBank.PropSprite.UNIT_SPEARMAN,
            Hd2DTextureBank.PropSprite.UNIT_VLA_PIKEMAN,
            Hd2DTextureBank.PropSprite.UNIT_VLA_BILLMAN,
            Hd2DTextureBank.PropSprite.UNIT_EMP_MENAVLIATON,
            Hd2DTextureBank.PropSprite.UNIT_EMP_ELITE_MENAVLIATON,
            Hd2DTextureBank.PropSprite.UNIT_STY_SPEARMAN,
            Hd2DTextureBank.PropSprite.UNIT_KHU_DARKHAN,
            Hd2DTextureBank.PropSprite.UNIT_KHU_SPEARMAN,
            Hd2DTextureBank.PropSprite.UNIT_BAT_OATHSWORN -> 58f
            Hd2DTextureBank.PropSprite.UNIT_TWO_HANDED,
            Hd2DTextureBank.PropSprite.UNIT_VLA_VOULGIER,
            Hd2DTextureBank.PropSprite.UNIT_STY_BERSERKER,
            Hd2DTextureBank.PropSprite.UNIT_STY_ULFHEDNAR,
            Hd2DTextureBank.PropSprite.UNIT_ASA_PALACE_GUARD,
            Hd2DTextureBank.PropSprite.UNIT_ASA_MAMLUKE_AXEMAN,
            Hd2DTextureBank.PropSprite.UNIT_BAT_FALXMAN -> 57f
            Hd2DTextureBank.PropSprite.UNIT_INFANTRY,
            Hd2DTextureBank.PropSprite.UNIT_VLA_SERGEANT,
            Hd2DTextureBank.PropSprite.UNIT_EMP_LEGIONARY,
            Hd2DTextureBank.PropSprite.UNIT_EMP_TRAINED_INF,
            Hd2DTextureBank.PropSprite.UNIT_EMP_INFANTRY,
            Hd2DTextureBank.PropSprite.UNIT_EMP_VIGLA,
            Hd2DTextureBank.PropSprite.UNIT_STY_HUSCARL,
            Hd2DTextureBank.PropSprite.UNIT_STY_VARYAG,
            Hd2DTextureBank.PropSprite.UNIT_ASA_INFANTRY,
            Hd2DTextureBank.PropSprite.UNIT_BAT_CLANWARRIOR,
            Hd2DTextureBank.PropSprite.UNIT_MERC_SELLSWORD -> 55f
            Hd2DTextureBank.PropSprite.UNIT_STY_SKIRMISHER,
            Hd2DTextureBank.PropSprite.UNIT_ASA_SKIRMISHER,
            Hd2DTextureBank.PropSprite.UNIT_BAT_WILDLING -> 53f
            Hd2DTextureBank.PropSprite.UNIT_PEASANT_RECRUIT,
            Hd2DTextureBank.PropSprite.UNIT_EMP_RECRUIT,
            Hd2DTextureBank.PropSprite.UNIT_VLA_LEVY,
            Hd2DTextureBank.PropSprite.UNIT_STY_WOODSMAN,
            Hd2DTextureBank.PropSprite.UNIT_BAT_VOLUNTEER,
            Hd2DTextureBank.PropSprite.UNIT_KHU_NOMAD,
            Hd2DTextureBank.PropSprite.UNIT_ASA_TRIBESMAN -> 50f
            Hd2DTextureBank.PropSprite.UNIT_CROSSBOW,
            Hd2DTextureBank.PropSprite.UNIT_VLA_LEVY_CROSSBOW,
            Hd2DTextureBank.PropSprite.UNIT_EMP_CROSSBOW,
            Hd2DTextureBank.PropSprite.UNIT_ARCHER,
            Hd2DTextureBank.PropSprite.UNIT_EMP_ARCHER,
            Hd2DTextureBank.PropSprite.UNIT_EMP_PALATINE,
            Hd2DTextureBank.PropSprite.UNIT_STY_ARCHER,
            Hd2DTextureBank.PropSprite.UNIT_KHU_MARKSMAN,
            Hd2DTextureBank.PropSprite.UNIT_ASA_ARCHER,
            Hd2DTextureBank.PropSprite.UNIT_BAT_SCOUT,
            Hd2DTextureBank.PropSprite.UNIT_BAT_FIANN,
            Hd2DTextureBank.PropSprite.UNIT_BANDIT_RAIDER -> 52f
            else -> 54f
        }) * tierScale
        val aspect = bmp.width.toFloat() / bmp.height.coerceAtLeast(1)
        val drawW = baseH * aspect
        val drawH = baseH

        canvas.save()
        canvas.translate(sx, sy)
        if (!facingRight) canvas.scale(-1f, 1f)
        canvas.scale(scale, scale)

        if (!u.alive) {
            // Smooth animated collapse tumble onto field driven by u.deathTimer (zero blood pools/splatters)
            val fallT = (1f - (u.deathTimer / 0.55f).coerceIn(0f, 1f))
            val easedFall = 1f - (1f - fallT) * (1f - fallT) * (1f - fallT)
            val fallDir = if ((seed and 1) == 0) 1f else -1f
            canvas.rotate(fallDir * 86f * easedFall, 0f, -6f * easedFall)
            canvas.translate(0f, 10f * easedFall)
            spritePaint.colorFilter = fallenFilter
            spritePaint.alpha = (255f - 50f * easedFall).toInt()
            tmpRect.set(-drawW * 0.5f, -drawH + 2f, drawW * 0.5f, 2f)
            canvas.drawBitmap(bmp, null, tmpRect, spritePaint)
            spritePaint.colorFilter = null
            spritePaint.alpha = 255
            canvas.restore()
            return
        }

        // Articulated 3-phase attack choreography & grounded stride cycle (strictly ZERO vertical horse bounce!)
        val isTwoHanded = prop == Hd2DTextureBank.PropSprite.UNIT_TWO_HANDED ||
            prop == Hd2DTextureBank.PropSprite.UNIT_VLA_VOULGIER ||
            prop == Hd2DTextureBank.PropSprite.UNIT_STY_BERSERKER ||
            prop == Hd2DTextureBank.PropSprite.UNIT_STY_ULFHEDNAR ||
            prop == Hd2DTextureBank.PropSprite.UNIT_ASA_PALACE_GUARD ||
            prop == Hd2DTextureBank.PropSprite.UNIT_ASA_MAMLUKE_AXEMAN ||
            prop == Hd2DTextureBank.PropSprite.UNIT_BAT_FALXMAN
        val isPolearmThrust = prop == Hd2DTextureBank.PropSprite.UNIT_SPEARMAN ||
            prop == Hd2DTextureBank.PropSprite.UNIT_VLA_PIKEMAN ||
            prop == Hd2DTextureBank.PropSprite.UNIT_VLA_BILLMAN ||
            prop == Hd2DTextureBank.PropSprite.UNIT_EMP_MENAVLIATON ||
            prop == Hd2DTextureBank.PropSprite.UNIT_EMP_ELITE_MENAVLIATON ||
            prop == Hd2DTextureBank.PropSprite.UNIT_STY_SPEARMAN ||
            prop == Hd2DTextureBank.PropSprite.UNIT_KHU_DARKHAN ||
            prop == Hd2DTextureBank.PropSprite.UNIT_KHU_SPEARMAN ||
            prop == Hd2DTextureBank.PropSprite.UNIT_BAT_OATHSWORN
        val isThrowSwing = u.lastAttackWasThrow && swingT > 0.01f
        val isBowUnit = u.isRanged && !u.isCrossbow
        val recoilAmt = (u.hitRecoilTimer / 0.25f).coerceIn(0f, 1f)
        val knockAmt = (u.knockbackTimer / 0.30f).coerceIn(0f, 1f)

        // Three-phase melee envelope: anticipation windup (0..0.24), explosive lunge (0.24..0.64), settle (0.64..1.0)
        val windupK = if (swingT in 0.01f..0.24f) sin((swingT / 0.24f) * PI.toFloat() * 0.5f) else 0f
        val strikeK = if (swingT in 0.24f..0.64f) sin(((swingT - 0.24f) / 0.40f) * PI.toFloat()) else 0f
        val settleK = if (swingT > 0.64f) (1f - (swingT - 0.64f) / 0.36f) else 0f

        val lungeX = when {
            isThrowSwing -> -windupK * 4.5f + strikeK * 7.5f
            u.isCrossbow && swingT in 0.05f..0.35f -> -sin(((swingT - 0.05f) / 0.30f) * PI.toFloat()) * 4.2f
            isBowUnit && swingT in 0.02f..0.30f -> -sin(((swingT - 0.02f) / 0.28f) * PI.toFloat()) * 2.4f
            !u.isRanged -> -windupK * (if (isTwoHanded) 5.5f else 3.2f) + strikeK * when {
                isTwoHanded -> 12.5f
                isPolearmThrust -> 11.0f
                u.isMounted -> 9.0f
                else -> 7.6f
            }
            else -> 0f
        } - recoilAmt * 5.2f - knockAmt * 4.8f

        val strideSkewX = if (u.isMounted) {
            sin(phase) * moveWeight * 0.065f + (if (u.chargeMomentum > 0.3f) 0.045f * moveWeight else 0f)
        } else {
            sin(phase) * moveWeight * 0.055f + (if (moveWeight > 0.5f) 0.03f else 0f)
        }
        val strideScaleX = 1.0f + sin(phase * 2f) * moveWeight * (if (u.isMounted) 0.032f else 0.020f)
        val strideScaleY = 1.0f - sin(phase * 2f) * moveWeight * (if (u.isMounted) 0.020f else 0.022f)
        val breathScaleY = 1.0f + sin(timeSec * 3.1f + seed * 0.04f) * (if (moveWeight < 0.2f) 0.016f else 0.006f)

        val pitchDeg = when {
            u.isBraced && !u.isMounted -> 6.8f
            u.isBlocking && !u.isMounted -> -3.5f
            isThrowSwing -> -windupK * 11f + strikeK * 12f
            u.isCrossbow && swingT in 0.05f..0.38f -> -sin(((swingT - 0.05f) / 0.33f) * PI.toFloat()) * 5.5f
            isBowUnit && swingT in 0.02f..0.28f -> -sin(((swingT - 0.02f) / 0.26f) * PI.toFloat()) * 3.8f
            u.isMounted -> sin(phase) * (0.4f + moveWeight * 2.2f) + (if (!u.isRanged) -windupK * 3.5f + strikeK * 5.2f else 0f)
            else -> sin(phase) * moveWeight * 3.4f +
                (if (!u.isRanged) -windupK * (if (isTwoHanded) 9.5f else 5.0f) + strikeK * (if (isTwoHanded) 11.5f else 7.2f) + settleK * 1.5f else 0f)
        }
        val recoilDeg = -(hitFlash * 6.5f + recoilAmt * 9.5f + knockAmt * 6f)

        // Subtle crisp speed wind-lines trailing charging cavalry (zero ground dirt/dust!)
        if (u.isMounted && (u.chargeMomentum > 0.35f || moveWeight > 0.72f)) {
            val windAlpha = ((moveWeight * 0.65f + u.chargeMomentum * 0.4f).coerceIn(0f, 1f) * 125).toInt()
            stroke.color = Color.argb(windAlpha, 245, 244, 232)
            stroke.strokeWidth = 1.6f
            for (l in 0..2) {
                val ly = -drawH * (0.28f + l * 0.22f)
                val lx = -drawW * 0.36f - ((timeSec * 90f + seed * 7 + l * 19f) % 18f)
                canvas.drawLine(lx, ly, lx - 18f - moveWeight * 14f, ly, stroke)
            }
        }

        canvas.translate(lungeX, 0f)
        canvas.skew(strideSkewX, 0f)
        canvas.rotate(pitchDeg + recoilDeg, 0f, 0f)
        canvas.scale(strideScaleX, strideScaleY * breathScaleY, 0f, 0f)

        // Subtle animated heraldic cape streaming behind heroes, lords & elite T5-T6 noble warriors
        if (u.isHero || u.isCommanderLord || u.tier >= 5) {
            val wave = sin(timeSec * 6.8f + phase * 0.45f) * (2.8f + moveWeight * 6.0f)
            val anchorX = if (u.isMounted) -9f else -7f
            val anchorY = if (u.isMounted) -54f else -36f
            tmpPath.reset()
            tmpPath.moveTo(anchorX, anchorY)
            tmpPath.cubicTo(
                anchorX - 10f - moveWeight * 10f, anchorY + 8f,
                anchorX - 17f - moveWeight * 14f, anchorY + 20f + wave * 0.4f,
                anchorX - 14f - moveWeight * 17f, anchorY + 29f + wave
            )
            tmpPath.lineTo(anchorX - 2f, anchorY + 22f + wave * 0.3f)
            tmpPath.close()
            fill.color = shadeColor(factionColor, 0.86f)
            canvas.drawPath(tmpPath, fill)
            stroke.color = Color.argb(190, 26, 18, 12)
            stroke.strokeWidth = 1.1f
            canvas.drawPath(tmpPath, stroke)
        }

        // Draw the real hand-painted class sprite anchored firmly on y = 0 with tier & culture tone
        val isBandit = u.troopId.startsWith("bandit")
        spritePaint.colorFilter = when {
            hitFlash > 0.12f -> hitFlashFilter
            u.isHero -> heroGoldTint
            isBandit -> banditTint
            u.tier <= 2 -> levyTint
            u.culture == CultureId.ASARAI -> asaraiTint
            u.culture == CultureId.STYRGJA -> styrgjaTint
            u.culture == CultureId.BATTANIA -> battaniaTint
            u.culture == CultureId.KHUZAAR -> khuzaarTint
            else -> null
        }
        spritePaint.alpha = if (u.isRouting) 215 else 255
        val anchorShiftX = if (u.isMounted) -0.02f * drawW else -0.03f * drawW
        tmpRect.set(-drawW * 0.5f + anchorShiftX, -drawH + 2f, drawW * 0.5f + anchorShiftX, 2f)
        canvas.drawBitmap(bmp, null, tmpRect, spritePaint)
        spritePaint.colorFilter = null
        spritePaint.alpha = 255

        // Fluttering faction heraldic pennant flying from cavalry lance tip
        // (skip sprites whose painted artwork already includes a lance pennant)
        if (prop == Hd2DTextureBank.PropSprite.UNIT_CAVALRY ||
            prop == Hd2DTextureBank.PropSprite.UNIT_VLA_BANNER_KNIGHT ||
            prop == Hd2DTextureBank.PropSprite.UNIT_VLA_VANGUARD ||
            prop == Hd2DTextureBank.PropSprite.UNIT_VLA_SQUIRE ||
            prop == Hd2DTextureBank.PropSprite.UNIT_EMP_EQUITE ||
            prop == Hd2DTextureBank.PropSprite.UNIT_EMP_HEAVY_HORSEMAN ||
            prop == Hd2DTextureBank.PropSprite.UNIT_EMP_CATAPHRACT ||
            prop == Hd2DTextureBank.PropSprite.UNIT_STY_DRUZHINNIK ||
            prop == Hd2DTextureBank.PropSprite.UNIT_STY_DRUZHINNIK_CHAMP ||
            prop == Hd2DTextureBank.PropSprite.UNIT_KHU_RAIDER ||
            prop == Hd2DTextureBank.PropSprite.UNIT_KHU_LANCER ||
            prop == Hd2DTextureBank.PropSprite.UNIT_ASA_FARIS ||
            prop == Hd2DTextureBank.PropSprite.UNIT_ASA_VANGUARD_FARIS ||
            prop == Hd2DTextureBank.PropSprite.UNIT_BAT_HORSEMAN ||
            prop == Hd2DTextureBank.PropSprite.UNIT_MERC_WATCHMAN
        ) {
            val tipX = drawW * 0.42f + anchorShiftX
            val tipY = -drawH * 0.85f + 2f
            val wave = sin(timeSec * 8.6f + (seed and 0x1F) * 0.25f) * (2.4f + moveWeight * 3.0f)
            tmpPath.reset()
            tmpPath.moveTo(tipX - 5f, tipY + 2.5f)
            tmpPath.lineTo(tipX - 22f - moveWeight * 6f, tipY + 5.5f + wave * 0.5f)
            tmpPath.lineTo(tipX - 16f - moveWeight * 4f, tipY + 8.5f + wave * 0.65f)
            tmpPath.lineTo(tipX - 22f - moveWeight * 6f, tipY + 11.5f + wave)
            tmpPath.lineTo(tipX - 5f, tipY + 7.5f)
            tmpPath.close()
            fill.color = factionColor
            canvas.drawPath(tmpPath, fill)
            stroke.color = Color.argb(190, 26, 18, 12)
            stroke.strokeWidth = 0.85f
            canvas.drawPath(tmpPath, stroke)
        }

        // Crisp steel glint spark on braced anti-cavalry spear tip
        if (u.isBraced && isPolearmThrust) {
            val gleam = 0.55f + 0.45f * sin(timeSec * 7f + seed * 0.1f)
            fill.color = Color.argb((gleam * 225).toInt(), 240, 248, 255)
            canvas.drawCircle(drawW * 0.43f, -drawH * 0.84f, 3.8f, fill)
        }

        // Subtle golden-white defensive shield glint arc + parry spark flash when blocking
        if (u.isBlocking && !u.isRanged) {
            stroke.color = Color.argb(if (hitFlash > 0.1f) 245 else 185, 255, 232, 166)
            stroke.strokeWidth = if (hitFlash > 0.1f) 3.8f else 2.6f
            tmpRect.set(4f, -drawH * 0.72f, 22f, -drawH * 0.22f)
            canvas.drawArc(tmpRect, -62f, 124f, false, stroke)
            if (hitFlash > 0.15f) {
                fill.color = Color.argb((hitFlash * 240).toInt(), 255, 248, 214)
                canvas.drawCircle(18f, -drawH * 0.48f, 6.5f * hitFlash, fill)
            }
        }

        // Ranged release flash: crisp bowstring snap / crossbow steel muzzle glint
        if (u.isRanged && swingT in 0.04f..0.28f) {
            val snapA = ((1f - (swingT - 0.04f) / 0.24f) * 215).toInt().coerceIn(0, 215)
            val mx = if (u.isMounted) drawW * 0.34f else drawW * 0.38f
            val my = if (u.isMounted) -drawH * 0.68f else -drawH * 0.64f
            stroke.color = Color.argb(snapA, 255, 248, 224)
            stroke.strokeWidth = if (u.isCrossbow) 2.4f else 1.8f
            canvas.drawLine(mx - 6f, my, mx + 12f, my - 2f, stroke)
            if (u.isCrossbow) {
                fill.color = Color.argb(snapA, 255, 236, 178)
                canvas.drawCircle(mx + 2f, my, 3.2f, fill)
            }
        }

        // Multi-layer kinetic attack VFX (linear pike thrust streak vs curved 1H/2H steel slash ribbon!)
        if (!u.isRanged && swingT in 0.22f..0.88f) {
            val pFrac = ((swingT - 0.22f) / 0.66f).coerceIn(0f, 1f)
            val arcAlpha = ((1f - pFrac) * (if (isTwoHanded) 245 else 220)).toInt().coerceIn(0, 245)
            val coreAlpha = ((1f - pFrac) * 255).toInt().coerceIn(0, 255)
            if (isPolearmThrust) {
                // Fast linear spear/pike thrust gleam
                val yOff = if (u.isMounted) -drawH * 0.56f else -drawH * 0.52f
                val reach = (32f + pFrac * 24f)
                stroke.color = Color.argb(arcAlpha, 214, 232, 255)
                stroke.strokeWidth = 4.6f * (1f - pFrac * 0.55f)
                canvas.drawLine(4f, yOff, reach, yOff - 5f, stroke)
                stroke.color = Color.argb(coreAlpha, 255, 255, 255)
                stroke.strokeWidth = 2.0f * (1f - pFrac * 0.45f)
                canvas.drawLine(10f, yOff - 1f, reach + 4f, yOff - 5.5f, stroke)
            } else {
                // Sweeping outer blade smear + hot white-gold specular core edge
                val ax = if (u.isMounted) 15f else 9f
                val ay = if (u.isMounted) -48f else -31f
                val ar = when {
                    isTwoHanded -> 33f
                    u.isMounted -> 31f
                    else -> 24f
                }
                val startAng = if (isTwoHanded) -98f else -70f
                val sweepAng = if (isTwoHanded) 144f else 96f
                tmpRect.set(ax - ar, ay - ar, ax + ar, ay + ar)
                stroke.color = if (isTwoHanded) Color.argb(arcAlpha, 255, 224, 152) else Color.argb(arcAlpha, 206, 228, 255)
                stroke.strokeWidth = (if (isTwoHanded) 7.4f else if (u.isMounted) 5.8f else 4.6f) * (1f - pFrac * 0.45f)
                canvas.drawArc(tmpRect, startAng + pFrac * 18f, sweepAng * (1f - pFrac * 0.25f), false, stroke)
                stroke.color = Color.argb(coreAlpha, 255, 255, 255)
                stroke.strokeWidth = (if (isTwoHanded) 2.6f else 1.8f) * (1f - pFrac * 0.45f)
                canvas.drawArc(tmpRect, startAng + pFrac * 20f, sweepAng * (1f - pFrac * 0.28f), false, stroke)
            }
        }

        // Subtle routing white flag indicator if morale broke
        if (u.isRouting) {
            drawWavingPennant(canvas, -6f, -drawH + 6f, 14f, Color.rgb(236, 238, 242), timeSec * 1.4f + seed)
        }

        // Raised golden crown shimmer badge directly above the player hero for instant battlefield clarity
        if (u.isHero) {
            val hy = -drawH - 6f
            tmpPath.reset()
            tmpPath.moveTo(-6f, hy + 4f)
            tmpPath.lineTo(-7f, hy - 3f)
            tmpPath.lineTo(-2.5f, hy + 0.5f)
            tmpPath.lineTo(0f, hy - 5f)
            tmpPath.lineTo(2.5f, hy + 0.5f)
            tmpPath.lineTo(7f, hy - 3f)
            tmpPath.lineTo(6f, hy + 4f)
            tmpPath.close()
            fill.color = Color.rgb(255, 216, 88)
            canvas.drawPath(tmpPath, fill)
            stroke.color = Color.argb(215, 42, 26, 10)
            stroke.strokeWidth = 1.1f
            canvas.drawPath(tmpPath, stroke)
        }

        canvas.restore()
    }

    /**
     * Draws a hand-painted HD 2D battlefield obstacle (oak/pine/palm tree, mossy boulder cluster,
     * detailed layered masonry siege wall, or arched iron-studded portcullis gate).
     */
    fun drawBattleObstacle(
        canvas: Canvas,
        context: Context,
        obs: BattleObstacle,
        biome: BattleBiome,
        sx: Float,
        sy: Float,
        scale: Float
    ) {
        val ink = Color.argb(215, 26, 20, 14)
        val r = obs.radius * scale
        when (obs.kind) {
            ObstacleKind.TREE -> {
                val seed = (obs.x * 13 + obs.y * 7).toInt()
                fill.color = Color.argb(76, 12, 16, 10)
                tmpRect.set(sx - r * 1.45f, sy - r * 0.34f, sx + r * 1.75f, sy + r * 0.58f)
                canvas.drawOval(tmpRect, fill)

                if (biome == BattleBiome.DESERT) {
                    stroke.color = Color.rgb(104, 72, 42)
                    stroke.strokeWidth = (6.8f * scale).coerceAtLeast(3.2f)
                    tmpPath.reset()
                    tmpPath.moveTo(sx, sy + 2f)
                    tmpPath.quadTo(sx - r * 0.32f, sy - r * 1.15f, sx + r * 0.1f, sy - r * 2.25f)
                    canvas.drawPath(tmpPath, stroke)
                    val cx = sx + r * 0.1f
                    val cy = sy - r * 2.25f
                    for (i in 0 until 8) {
                        val a = i * (2f * PI.toFloat() / 8f) + (seed % 5) * 0.12f
                        val ex = cx + cos(a) * r * 1.65f
                        val ey = cy + sin(a) * r * 0.9f + r * 0.48f
                        stroke.color = if (i % 2 == 0) Color.rgb(48, 98, 38) else Color.rgb(86, 138, 52)
                        stroke.strokeWidth = (5.0f * scale).coerceAtLeast(2.4f)
                        tmpPath.reset()
                        tmpPath.moveTo(cx, cy)
                        tmpPath.quadTo((cx + ex) * 0.5f, cy - r * 0.42f, ex, ey)
                        canvas.drawPath(tmpPath, stroke)
                    }
                    return
                }

                val isPine = biome == BattleBiome.SNOW_TUNDRA || biome == BattleBiome.HIGHLANDS || (seed and 3 == 0)
                val prop = if (isPine) Hd2DTextureBank.PropSprite.PINE_TREE else Hd2DTextureBank.PropSprite.OAK_TREE
                val sprite = Hd2DTextureBank.getPropSprite(context, prop)
                if (sprite != null && !sprite.isRecycled) {
                    val targetH = r * (if (isPine) 4.6f else 4.2f)
                    val aspect = sprite.width.toFloat() / sprite.height.coerceAtLeast(1)
                    val targetW = targetH * aspect
                    spritePaint.colorFilter = when (biome) {
                        BattleBiome.SNOW_TUNDRA -> snowTint
                        BattleBiome.STEPPE -> steppeTint
                        else -> null
                    }
                    tmpRect.set(sx - targetW * 0.5f, sy - targetH + r * 0.25f, sx + targetW * 0.5f, sy + r * 0.25f)
                    canvas.save()
                    if ((seed and 1) == 1) canvas.scale(-1f, 1f, sx, sy)
                    canvas.drawBitmap(sprite, null, tmpRect, spritePaint)
                    canvas.restore()
                    spritePaint.colorFilter = null
                }
            }
            ObstacleKind.ROCK -> {
                val seed = (obs.x * 17 + obs.y * 11).toInt()
                fill.color = Color.argb(82, 14, 12, 10)
                tmpRect.set(sx - r * 1.35f, sy - r * 0.28f, sx + r * 1.50f, sy + r * 0.48f)
                canvas.drawOval(tmpRect, fill)

                val boulder = Hd2DTextureBank.getPropSprite(context, Hd2DTextureBank.PropSprite.BOULDER_CLUSTER)
                if (boulder != null && !boulder.isRecycled) {
                    val targetW = r * 2.55f
                    val aspect = boulder.height.toFloat() / boulder.width.coerceAtLeast(1)
                    val targetH = targetW * aspect
                    spritePaint.colorFilter = when (biome) {
                        BattleBiome.SNOW_TUNDRA -> snowTint
                        BattleBiome.DESERT -> desertRockTint
                        else -> null
                    }
                    tmpRect.set(sx - targetW * 0.5f, sy - targetH + r * 0.38f, sx + targetW * 0.5f, sy + r * 0.38f)
                    canvas.save()
                    if ((seed and 1) == 1) canvas.scale(-1f, 1f, sx, sy)
                    canvas.drawBitmap(boulder, null, tmpRect, spritePaint)
                    canvas.restore()
                    spritePaint.colorFilter = null
                }
            }
            ObstacleKind.CASTLE_WALL -> {
                val hw = r * 1.36f
                val hh = r * 2.15f
                // Long directional cast shadow
                fill.color = Color.argb(92, 12, 10, 8)
                canvas.drawRect(sx - hw, sy - r * 0.12f, sx + hw + 10f * scale, sy + r * 0.78f, fill)
                // Main stone masonry wall face
                fill.shader = Hd2DTextureBank.getShader(context, Hd2DTextureBank.SurfaceTex.STONE)
                tmpRect.set(sx - hw, sy - hh, sx + hw, sy + r * 0.32f)
                canvas.drawRect(tmpRect, fill)
                fill.shader = null
                // Weathered moss/dark foundation + crisp ashlar joint line
                fill.color = Color.argb(85, 22, 26, 18)
                canvas.drawRect(sx - hw, sy - r * 0.42f, sx + hw, sy + r * 0.32f, fill)
                // Sunlit beveled upper rampart ledge
                fill.color = Color.rgb(206, 198, 180)
                canvas.drawRect(sx - hw, sy - hh, sx + hw, sy - hh + 7f * scale, fill)
                fill.color = Color.argb(65, 24, 20, 14)
                canvas.drawRect(sx - hw, sy - hh + 7f * scale, sx + hw, sy - hh + 12f * scale, fill)
                // Stone arrow slit with recessed bevel
                fill.color = Color.rgb(26, 22, 18)
                canvas.drawRect(sx - 2.4f * scale, sy - hh * 0.66f, sx + 2.4f * scale, sy - hh * 0.34f, fill)
                canvas.drawRect(sx - 5.5f * scale, sy - hh * 0.52f, sx + 5.5f * scale, sy - hh * 0.46f, fill)
                // Crenellated merlons with sunlit bevel tops & crisp ink outlines
                val step = hw * 0.66f
                var mx = sx - hw
                while (mx < sx + hw - 2f) {
                    val mw = step * 0.60f
                    fill.color = Color.rgb(184, 176, 160)
                    canvas.drawRect(mx, sy - hh - 10f * scale, mx + mw, sy - hh, fill)
                    fill.color = Color.rgb(218, 210, 194)
                    canvas.drawRect(mx, sy - hh - 10f * scale, mx + mw, sy - hh - 6.5f * scale, fill)
                    stroke.color = ink
                    stroke.strokeWidth = 1.25f
                    canvas.drawRect(mx, sy - hh - 10f * scale, mx + mw, sy - hh, stroke)
                    mx += step
                }
                stroke.color = ink
                stroke.strokeWidth = 1.7f
                canvas.drawRect(tmpRect, stroke)
            }
            ObstacleKind.GATE_INTACT, ObstacleKind.GATE_BROKEN -> {
                val hw = r * 1.62f
                val hh = r * 2.08f
                // Heavy flanking stone gatehouse jambs
                fill.shader = Hd2DTextureBank.getShader(context, Hd2DTextureBank.SurfaceTex.STONE)
                canvas.drawRect(sx - hw - 10f * scale, sy - hh - 8f * scale, sx + hw + 10f * scale, sy + r * 0.28f, fill)
                fill.shader = null
                stroke.color = ink
                stroke.strokeWidth = 1.8f
                canvas.drawRect(sx - hw - 10f * scale, sy - hh - 8f * scale, sx + hw + 10f * scale, sy + r * 0.28f, stroke)

                // Recessed arched oak/iron portcullis gate
                fill.color = if (obs.kind == ObstacleKind.GATE_INTACT) Color.rgb(96, 62, 34) else Color.rgb(28, 22, 18)
                tmpRect.set(sx - hw * 0.85f, sy - hh * 0.86f, sx + hw * 0.85f, sy + r * 0.26f)
                canvas.drawRoundRect(tmpRect, 14f * scale, 14f * scale, fill)
                if (obs.kind == ObstacleKind.GATE_INTACT) {
                    // Iron horizontal bands & rivets
                    stroke.color = Color.rgb(44, 42, 40)
                    stroke.strokeWidth = 3.0f * scale
                    canvas.drawLine(sx - hw * 0.80f, sy - hh * 0.62f, sx + hw * 0.80f, sy - hh * 0.62f, stroke)
                    canvas.drawLine(sx - hw * 0.80f, sy - hh * 0.28f, sx + hw * 0.80f, sy - hh * 0.28f, stroke)
                    stroke.strokeWidth = 2.0f * scale
                    canvas.drawLine(sx, sy - hh * 0.86f, sx, sy + r * 0.26f, stroke)
                    // Raised iron grate spikes across top arch
                    for (gx in -2..2) {
                        val px = sx + gx * hw * 0.30f
                        canvas.drawLine(px, sy - hh * 0.84f, px, sy - hh * 0.42f, stroke)
                    }
                }
                stroke.color = ink
                stroke.strokeWidth = 2.2f
                canvas.drawRoundRect(tmpRect, 14f * scale, 14f * scale, stroke)
            }
        }
    }

    /**
     * Draws a rich, iconic hand-painted HD 2D medieval settlement (Town, Castle, or Village) on the campaign map.
     */
    fun drawSettlementIcon(
        canvas: Canvas,
        context: Context,
        s: Settlement,
        factionColorHex: Long,
        sx: Float,
        sy: Float,
        scale: Float,
        timeSec: Float
    ) {
        val fColor = (factionColorHex and 0xFFFFFFL).toInt() or (0xFF shl 24)
        canvas.save()
        canvas.translate(sx, sy)
        canvas.scale(scale, scale)

        val prop = when (s.type) {
            SettlementType.TOWN -> Hd2DTextureBank.PropSprite.TOWN_CITADEL
            SettlementType.CASTLE -> Hd2DTextureBank.PropSprite.CASTLE_KEEP
            SettlementType.VILLAGE -> Hd2DTextureBank.PropSprite.VILLAGE_HAMLET
        }
        val targetW = when (s.type) {
            SettlementType.TOWN -> 96f
            SettlementType.CASTLE -> 74f
            SettlementType.VILLAGE -> 56f
        }
        val shRx = targetW * 0.45f
        val shRy = targetW * 0.16f
        fill.color = Color.argb(88, 12, 10, 6)
        tmpRect.set(-shRx, -shRy * 0.28f, shRx + 8f, shRy * 1.18f)
        canvas.drawOval(tmpRect, fill)

        val bmp = Hd2DTextureBank.getPropSprite(context, prop)
        if (bmp != null && !bmp.isRecycled) {
            val aspect = bmp.height.toFloat() / bmp.width.coerceAtLeast(1)
            val targetH = targetW * aspect
            tmpRect.set(-targetW * 0.5f, 12f - targetH, targetW * 0.5f, 12f)
            spritePaint.colorFilter = null
            canvas.drawBitmap(bmp, null, tmpRect, spritePaint)

            val flagTop = when (s.type) {
                SettlementType.TOWN -> 12f - targetH * 0.94f
                SettlementType.CASTLE -> 12f - targetH * 0.90f
                SettlementType.VILLAGE -> 12f - targetH * 0.80f
            }
            val flagX = when (s.type) {
                SettlementType.TOWN -> targetW * 0.15f
                SettlementType.CASTLE -> 0f
                SettlementType.VILLAGE -> targetW * 0.05f
            }
            drawWavingPennant(canvas, flagX, flagTop + 4f, if (s.type == SettlementType.TOWN) 20f else 14f, fColor, timeSec + s.x * 0.01f)
        }

        if (s.isUnderSiege) {
            val pulse = 0.7f + 0.3f * sin(timeSec * 6f)
            stroke.color = Color.argb((pulse * 240).toInt(), 242, 74, 58)
            stroke.strokeWidth = 3.0f
            canvas.drawCircle(0f, -14f, targetW * 0.45f, stroke)
        }

        if (s.type != SettlementType.VILLAGE) {
            val crestBmp: Bitmap? = Hd2DTextureBank.getFactionCrestBitmap(context, s.factionId)
            if (crestBmp != null) {
                val cSize = if (s.type == SettlementType.TOWN) 24f else 18f
                val cx = targetW * 0.24f
                tmpRect.set(cx, -12f, cx + cSize, -12f + cSize)
                canvas.drawBitmap(crestBmp, null, tmpRect, spritePaint)
            }
        }
        canvas.restore()
    }

    /**
     * Draws an animated fluttering medieval banner pennant on a timber pole.
     */
    fun drawWavingPennant(
        canvas: Canvas,
        x: Float,
        topY: Float,
        height: Float,
        color: Int,
        phase: Float
    ) {
        val wave = sin(phase * 4.6f) * 2.4f
        stroke.color = Color.rgb(58, 42, 26)
        stroke.strokeWidth = 1.7f
        canvas.drawLine(x, topY, x, topY - height, stroke)
        tmpPath.reset()
        tmpPath.moveTo(x, topY - height)
        tmpPath.lineTo(x + 12f, topY - height + 2.5f + wave * 0.5f)
        tmpPath.lineTo(x + 8.5f, topY - height + 5.6f + wave * 0.65f)
        tmpPath.lineTo(x + 12f, topY - height + 8.6f + wave)
        tmpPath.lineTo(x, topY - height + 8.6f)
        tmpPath.close()
        fill.color = color
        canvas.drawPath(tmpPath, fill)
        stroke.color = Color.argb(190, 24, 18, 12)
        stroke.strokeWidth = 0.85f
        canvas.drawPath(tmpPath, stroke)
    }

    /**
     * Draws a crisp hand-painted HD 2D knight warband token (or richly detailed ribbed merchant caravan)
     * on the campaign world map.
     */
    fun drawCampaignPartyToken(
        canvas: Canvas,
        sx: Float,
        sy: Float,
        facingRad: Float,
        factionColorHex: Long,
        isPlayer: Boolean,
        isCaravan: Boolean,
        isMoving: Boolean,
        timeSec: Float,
        scale: Float,
        sigil: BannerSigil? = null,
        context: Context? = null,
        isLordCommander: Boolean = false,
        isBandit: Boolean = false,
        culture: CultureId? = null
    ) {
        val factionRgb = (factionColorHex and 0xFFFFFFL).toInt()
        val fColor = factionRgb or (0xFF shl 24)
        val facingRight = cos(facingRad) >= -0.05f
        val pitchDeg = if (isMoving) sin(timeSec * 6.4f) * 2.2f else 0f

        canvas.save()
        canvas.translate(sx, sy)
        canvas.scale(scale, scale)

        if (isPlayer) {
            fill.color = Color.argb(46, 255, 214, 96)
            tmpRect.set(-24f, -8f, 24f, 9f)
            canvas.drawOval(tmpRect, fill)
            stroke.color = Color.argb(235, 255, 214, 96)
            stroke.strokeWidth = 2.2f
            canvas.drawOval(tmpRect, stroke)
        }

        fill.color = Color.argb(82, 14, 12, 8)
        tmpRect.set(-20f, -5f, 20f, 7f)
        canvas.drawOval(tmpRect, fill)

        canvas.save()
        if (!facingRight) canvas.scale(-1f, 1f)
        canvas.rotate(pitchDeg, 0f, 0f)

        if (isCaravan) {
            // Illustrated timber-framed covered merchant wagon with ribbed canopy & spoked wheels
            val ink = Color.rgb(34, 24, 16)
            // Cargo crate tucked on front bench
            fill.color = Color.rgb(138, 92, 52)
            tmpRect.set(7f, -15f, 13f, -7f)
            canvas.drawRect(tmpRect, fill)
            // Oak wagon bed
            fill.color = Color.rgb(106, 68, 36)
            tmpRect.set(-16f, -14f, 12f, -4f)
            canvas.drawRoundRect(tmpRect, 2f, 2f, fill)
            stroke.color = ink; stroke.strokeWidth = 1.2f
            canvas.drawRoundRect(tmpRect, 2f, 2f, stroke)
            // Rounded warm canvas hoop canopy with rib lines
            fill.color = Color.rgb(232, 220, 194)
            tmpRect.set(-15f, -26f, 8f, -10f)
            canvas.drawRoundRect(tmpRect, 8f, 8f, fill)
            fill.color = Color.argb(55, 92, 72, 48)
            tmpRect.set(-15f, -17f, 8f, -10f)
            canvas.drawRoundRect(tmpRect, 4f, 4f, fill)
            stroke.color = Color.argb(120, 122, 98, 68); stroke.strokeWidth = 1.0f
            for (rx in floatArrayOf(-10f, -4f, 2f)) {
                canvas.drawLine(rx, -25.5f, rx, -11.5f, stroke)
            }
            stroke.color = ink; stroke.strokeWidth = 1.2f
            tmpRect.set(-15f, -26f, 8f, -10f)
            canvas.drawRoundRect(tmpRect, 8f, 8f, stroke)
            // Spoked wooden wagon wheels
            for (wx in floatArrayOf(-10f, 6f)) {
                fill.color = Color.rgb(74, 48, 26)
                canvas.drawCircle(wx, -3.5f, 4.4f, fill)
                stroke.color = Color.rgb(172, 146, 108); stroke.strokeWidth = 0.8f
                canvas.drawLine(wx - 3.2f, -3.5f, wx + 3.2f, -3.5f, stroke)
                canvas.drawLine(wx, -6.7f, wx, -0.3f, stroke)
                stroke.color = ink; stroke.strokeWidth = 1.1f
                canvas.drawCircle(wx, -3.5f, 4.4f, stroke)
            }
        } else {
            val tokenProp = when {
                isPlayer -> Hd2DTextureBank.PropSprite.UNIT_HERO_LORD
                isBandit -> Hd2DTextureBank.PropSprite.UNIT_PEASANT_RECRUIT
                isLordCommander -> when (culture) {
                    CultureId.EMPIRE -> Hd2DTextureBank.PropSprite.UNIT_EMP_ELITE_CATAPHRACT
                    CultureId.STYRGJA -> Hd2DTextureBank.PropSprite.UNIT_STY_DRUZHINNIK_CHAMP
                    CultureId.KHUZAAR -> Hd2DTextureBank.PropSprite.UNIT_KHU_KHAN_GUARD
                    CultureId.ASARAI -> Hd2DTextureBank.PropSprite.UNIT_ASA_VANGUARD_FARIS
                    CultureId.BATTANIA -> Hd2DTextureBank.PropSprite.UNIT_BAT_RAIDER_CAV
                    CultureId.VLANDIR, null -> Hd2DTextureBank.PropSprite.UNIT_VLA_BANNER_KNIGHT
                }
                else -> when (culture) {
                    CultureId.EMPIRE -> Hd2DTextureBank.PropSprite.UNIT_EMP_EQUITE
                    CultureId.STYRGJA -> Hd2DTextureBank.PropSprite.UNIT_STY_DRUZHINNIK
                    CultureId.KHUZAAR -> Hd2DTextureBank.PropSprite.UNIT_KHU_LANCER
                    CultureId.ASARAI -> Hd2DTextureBank.PropSprite.UNIT_ASA_FARIS
                    CultureId.BATTANIA -> Hd2DTextureBank.PropSprite.UNIT_BAT_RAIDER_CAV
                    CultureId.VLANDIR, null -> Hd2DTextureBank.PropSprite.UNIT_VLA_VANGUARD
                }
            }
            val bmp = if (context != null) {
                Hd2DTextureBank.getFactionUnitSprite(context, tokenProp, factionRgb)
                    ?: Hd2DTextureBank.getPropSprite(context, tokenProp)
            } else null

            if (bmp != null && !bmp.isRecycled) {
                val drawH = when {
                    isPlayer -> 60f
                    isLordCommander -> 56f
                    isBandit -> 46f
                    else -> 52f
                }
                val drawW = drawH * (bmp.width.toFloat() / bmp.height.coerceAtLeast(1))
                spritePaint.colorFilter = when {
                    isPlayer -> heroGoldTint
                    isBandit -> banditTint
                    else -> null
                }
                tmpRect.set(-drawW * 0.5f, -drawH + 2f, drawW * 0.5f, 2f)
                canvas.drawBitmap(bmp, null, tmpRect, spritePaint)
                spritePaint.colorFilter = null
            }
        }
        canvas.restore()

        // Tall fluttering heraldic warband banner pole above rider
        drawWavingPennant(canvas, if (facingRight) -10f else 10f, -34f, 28f, fColor, timeSec)
        if (isPlayer && sigil != null && context != null) {
            Hd2DTextureBank.getSigilBitmap(context, sigil)?.let { bmp ->
                tmpRect.set(-7f, -64f, 7f, -50f)
                canvas.drawBitmap(bmp, null, tmpRect, spritePaint)
            }
        }
        canvas.restore()
    }

    /**
     * Resolves all 115 Bannerlord troops across every culture, tier, weapon class, and role
     * to our 74 unique hand-painted HD cultural & troop-specific unit sprites.
     */
    private fun resolveBattleUnitSprite(u: BattleUnit): Hd2DTextureBank.PropSprite {
        val id = u.troopId.lowercase()
        // Player hero rides gilded royal warhorse
        if (u.isHero && u.isMounted) return Hd2DTextureBank.PropSprite.UNIT_HERO_LORD

        // 1. Exact troop-ID mapping for distinct iconic Bannerlord units
        when (id) {
            // Empire
            "emp_recruit" -> return Hd2DTextureBank.PropSprite.UNIT_EMP_RECRUIT
            "emp_vigla_recruit" -> return Hd2DTextureBank.PropSprite.UNIT_EMP_VIGLA
            "emp_equite" -> return Hd2DTextureBank.PropSprite.UNIT_EMP_EQUITE
            "emp_heavy_horseman" -> return Hd2DTextureBank.PropSprite.UNIT_EMP_HEAVY_HORSEMAN
            "emp_cataphract" -> return Hd2DTextureBank.PropSprite.UNIT_EMP_CATAPHRACT
            "emp_elite_cataphract" -> return Hd2DTextureBank.PropSprite.UNIT_EMP_ELITE_CATAPHRACT
            "emp_infantry" -> return Hd2DTextureBank.PropSprite.UNIT_EMP_INFANTRY
            "emp_trained_inf" -> return Hd2DTextureBank.PropSprite.UNIT_EMP_TRAINED_INF
            "emp_vet_infantry", "emp_legionary" -> return Hd2DTextureBank.PropSprite.UNIT_EMP_LEGIONARY
            "emp_menavliaton" -> return Hd2DTextureBank.PropSprite.UNIT_EMP_MENAVLIATON
            "emp_elite_menavliaton" -> return Hd2DTextureBank.PropSprite.UNIT_EMP_ELITE_MENAVLIATON
            "emp_archer", "emp_trained_archer" -> return Hd2DTextureBank.PropSprite.UNIT_EMP_ARCHER
            "emp_vet_archer", "emp_palatine" -> return Hd2DTextureBank.PropSprite.UNIT_EMP_PALATINE
            "emp_crossbowman", "emp_vet_crossbow", "emp_sergeant_crossbow" -> return Hd2DTextureBank.PropSprite.UNIT_EMP_CROSSBOW
            "emp_bucellarii" -> return Hd2DTextureBank.PropSprite.UNIT_EMP_BUCELLARII
            // Vlandia
            "vla_levy" -> return Hd2DTextureBank.PropSprite.UNIT_VLA_LEVY
            "vla_footman", "vla_spearman" -> return Hd2DTextureBank.PropSprite.UNIT_SPEARMAN
            "vla_pikeman" -> return Hd2DTextureBank.PropSprite.UNIT_VLA_PIKEMAN
            "vla_billman" -> return Hd2DTextureBank.PropSprite.UNIT_VLA_BILLMAN
            "vla_voulgier" -> return Hd2DTextureBank.PropSprite.UNIT_VLA_VOULGIER
            "vla_infantry", "vla_swordsman" -> return Hd2DTextureBank.PropSprite.UNIT_INFANTRY
            "vla_sergeant" -> return Hd2DTextureBank.PropSprite.UNIT_VLA_SERGEANT
            "vla_levy_crossbow" -> return Hd2DTextureBank.PropSprite.UNIT_VLA_LEVY_CROSSBOW
            "vla_crossbowman", "vla_hardened_crossbow", "vla_crossbow" -> return Hd2DTextureBank.PropSprite.UNIT_CROSSBOW
            "vla_squire" -> return Hd2DTextureBank.PropSprite.UNIT_VLA_SQUIRE
            "vla_gallant", "vla_light_cav" -> return Hd2DTextureBank.PropSprite.UNIT_VLA_VANGUARD
            "vla_knight" -> return Hd2DTextureBank.PropSprite.UNIT_CAVALRY
            "vla_champion" -> return Hd2DTextureBank.PropSprite.UNIT_VLA_CHAMPION
            "vla_banner_knight" -> return Hd2DTextureBank.PropSprite.UNIT_VLA_BANNER_KNIGHT
            // Sturgia
            "sty_woodsman" -> return Hd2DTextureBank.PropSprite.UNIT_STY_WOODSMAN
            "sty_warrior", "sty_soldier", "sty_varyag_youth", "sty_varyag_vet" -> return Hd2DTextureBank.PropSprite.UNIT_STY_VARYAG
            "sty_axeman", "sty_huscarl" -> return Hd2DTextureBank.PropSprite.UNIT_STY_HUSCARL
            "sty_spearman", "sty_heavy_spearman" -> return Hd2DTextureBank.PropSprite.UNIT_STY_SPEARMAN
            "sty_brigand" -> return Hd2DTextureBank.PropSprite.UNIT_STY_SKIRMISHER
            "sty_ulfhednar" -> return Hd2DTextureBank.PropSprite.UNIT_STY_ULFHEDNAR
            "sty_berserker" -> return Hd2DTextureBank.PropSprite.UNIT_STY_BERSERKER
            "sty_skirmisher", "sty_archer", "sty_hunter_archer" -> return Hd2DTextureBank.PropSprite.UNIT_STY_ARCHER
            "sty_druzhinnik" -> return Hd2DTextureBank.PropSprite.UNIT_STY_DRUZHINNIK
            "sty_raider_cav" -> return Hd2DTextureBank.PropSprite.UNIT_STY_DRUZHINNIK_CHAMP
            // Khuzait
            "khu_nomad", "khu_tribal_warrior", "khu_tribesman" -> return Hd2DTextureBank.PropSprite.UNIT_KHU_NOMAD
            "khu_spearman" -> return Hd2DTextureBank.PropSprite.UNIT_KHU_SPEARMAN
            "khu_darkhan" -> return Hd2DTextureBank.PropSprite.UNIT_KHU_DARKHAN
            "khu_raider" -> return Hd2DTextureBank.PropSprite.UNIT_KHU_RAIDER
            "khu_horseman", "khu_heavy_lancer" -> return Hd2DTextureBank.PropSprite.UNIT_KHU_LANCER
            "khu_hunter", "khu_marksman" -> return Hd2DTextureBank.PropSprite.UNIT_KHU_MARKSMAN
            "khu_raider_ha", "khu_noble_son", "khu_qangli" -> return Hd2DTextureBank.PropSprite.UNIT_KHU_HORSE_ARCHER
            "khu_heavy_ha", "khu_torguud" -> return Hd2DTextureBank.PropSprite.UNIT_HORSE_ARCHER
            "khu_kheshig", "khu_khan_guard" -> return Hd2DTextureBank.PropSprite.UNIT_KHU_KHAN_GUARD
            // Aserai
            "asa_tribesman", "asa_footman" -> return Hd2DTextureBank.PropSprite.UNIT_ASA_TRIBESMAN
            "asa_infantry", "asa_vet_infantry", "asa_mamluke_soldier" -> return Hd2DTextureBank.PropSprite.UNIT_ASA_INFANTRY
            "asa_skirmisher", "asa_veteran_skirmisher" -> return Hd2DTextureBank.PropSprite.UNIT_ASA_SKIRMISHER
            "asa_archer_t3", "asa_archer_t4", "asa_archer" -> return Hd2DTextureBank.PropSprite.UNIT_ASA_ARCHER
            "asa_mamluke_axeman" -> return Hd2DTextureBank.PropSprite.UNIT_ASA_MAMLUKE_AXEMAN
            "asa_mamluke_guard", "asa_palace_guard" -> return Hd2DTextureBank.PropSprite.UNIT_ASA_PALACE_GUARD
            "asa_mamluke_regular" -> return Hd2DTextureBank.PropSprite.UNIT_ASA_MAMLUKE_REGULAR
            "asa_mamluke" -> return Hd2DTextureBank.PropSprite.UNIT_ASA_MAMLUKE_CAV
            "asa_youth", "asa_tribal_horse", "asa_faris", "asa_vet_faris" -> return Hd2DTextureBank.PropSprite.UNIT_ASA_FARIS
            "asa_vanguard_faris" -> return Hd2DTextureBank.PropSprite.UNIT_ASA_VANGUARD_FARIS
            // Battania
            "bat_volunteer" -> return Hd2DTextureBank.PropSprite.UNIT_BAT_VOLUNTEER
            "bat_clanwarrior" -> return Hd2DTextureBank.PropSprite.UNIT_BAT_CLANWARRIOR
            "bat_trained_warrior", "bat_picked_warrior", "bat_oathsworn" -> return Hd2DTextureBank.PropSprite.UNIT_BAT_OATHSWORN
            "bat_skirmisher", "bat_woodrunner", "bat_wildling" -> return Hd2DTextureBank.PropSprite.UNIT_BAT_WILDLING
            "bat_falx", "bat_vet_falx" -> return Hd2DTextureBank.PropSprite.UNIT_BAT_FALXMAN
            "bat_scout" -> return Hd2DTextureBank.PropSprite.UNIT_BAT_SCOUT
            "bat_highborn_youth", "bat_highborn_warrior", "bat_hero", "bat_fiann", "bat_fiann_champion" -> return Hd2DTextureBank.PropSprite.UNIT_BAT_FIANN
            "bat_raider" -> return Hd2DTextureBank.PropSprite.UNIT_BAT_RAIDER_CAV
            "bat_horseman" -> return Hd2DTextureBank.PropSprite.UNIT_BAT_HORSEMAN
            // Mercenaries & Bandits
            "merc_sellsword" -> return Hd2DTextureBank.PropSprite.UNIT_MERC_SELLSWORD
            "merc_watchman" -> return Hd2DTextureBank.PropSprite.UNIT_MERC_WATCHMAN
            "bandit_looter" -> return Hd2DTextureBank.PropSprite.UNIT_PEASANT_RECRUIT
            "bandit_raider" -> return Hd2DTextureBank.PropSprite.UNIT_BANDIT_RAIDER
        }

        // 2. Fallback by culture + role + weapon
        val isTwoHanded = u.weaponKind == WeaponKind.TWO_HANDED
        val isPolearm = u.isAntiCavalry || u.weaponKind == WeaponKind.POLEARM
        if (u.isMounted && u.isCommanderLord) {
            return when (u.culture) {
                CultureId.EMPIRE -> Hd2DTextureBank.PropSprite.UNIT_EMP_CATAPHRACT
                CultureId.STYRGJA -> Hd2DTextureBank.PropSprite.UNIT_STY_DRUZHINNIK
                CultureId.KHUZAAR -> Hd2DTextureBank.PropSprite.UNIT_KHU_KHAN_GUARD
                CultureId.ASARAI -> Hd2DTextureBank.PropSprite.UNIT_ASA_MAMLUKE_CAV
                CultureId.BATTANIA -> Hd2DTextureBank.PropSprite.UNIT_BAT_RAIDER_CAV
                CultureId.VLANDIR, null -> Hd2DTextureBank.PropSprite.UNIT_VLA_BANNER_KNIGHT
            }
        }
        if (u.isMounted) {
            if (u.isRanged || u.formation == TroopFormation.HORSE_ARCHERS) {
                return when (u.culture) {
                    CultureId.EMPIRE -> Hd2DTextureBank.PropSprite.UNIT_EMP_BUCELLARII
                    CultureId.KHUZAAR -> if (u.tier >= 5) Hd2DTextureBank.PropSprite.UNIT_KHU_KHAN_GUARD else Hd2DTextureBank.PropSprite.UNIT_HORSE_ARCHER
                    else -> Hd2DTextureBank.PropSprite.UNIT_HORSE_ARCHER
                }
            }
            return when (u.culture) {
                CultureId.EMPIRE -> Hd2DTextureBank.PropSprite.UNIT_EMP_CATAPHRACT
                CultureId.STYRGJA -> Hd2DTextureBank.PropSprite.UNIT_STY_DRUZHINNIK
                CultureId.KHUZAAR -> Hd2DTextureBank.PropSprite.UNIT_KHU_LANCER
                CultureId.ASARAI -> Hd2DTextureBank.PropSprite.UNIT_ASA_FARIS
                CultureId.BATTANIA -> Hd2DTextureBank.PropSprite.UNIT_BAT_RAIDER_CAV
                CultureId.VLANDIR, null -> Hd2DTextureBank.PropSprite.UNIT_CAVALRY
            }
        }
        if (u.isRanged) {
            if (u.isCrossbow) {
                return if (u.culture == CultureId.EMPIRE) Hd2DTextureBank.PropSprite.UNIT_EMP_CROSSBOW
                else Hd2DTextureBank.PropSprite.UNIT_CROSSBOW
            }
            return when (u.culture) {
                CultureId.EMPIRE -> Hd2DTextureBank.PropSprite.UNIT_EMP_PALATINE
                CultureId.STYRGJA -> Hd2DTextureBank.PropSprite.UNIT_STY_ARCHER
                CultureId.KHUZAAR -> Hd2DTextureBank.PropSprite.UNIT_KHU_MARKSMAN
                CultureId.ASARAI -> Hd2DTextureBank.PropSprite.UNIT_ASA_ARCHER
                CultureId.BATTANIA -> Hd2DTextureBank.PropSprite.UNIT_BAT_FIANN
                CultureId.VLANDIR, null -> Hd2DTextureBank.PropSprite.UNIT_ARCHER
            }
        }
        if (isTwoHanded) {
            return when (u.culture) {
                CultureId.STYRGJA -> Hd2DTextureBank.PropSprite.UNIT_STY_BERSERKER
                CultureId.ASARAI -> Hd2DTextureBank.PropSprite.UNIT_ASA_PALACE_GUARD
                CultureId.BATTANIA -> Hd2DTextureBank.PropSprite.UNIT_BAT_FALXMAN
                CultureId.EMPIRE -> Hd2DTextureBank.PropSprite.UNIT_EMP_MENAVLIATON
                CultureId.KHUZAAR -> Hd2DTextureBank.PropSprite.UNIT_KHU_DARKHAN
                CultureId.VLANDIR, null -> Hd2DTextureBank.PropSprite.UNIT_VLA_VOULGIER
            }
        }
        if (isPolearm) {
            return when (u.culture) {
                CultureId.EMPIRE -> Hd2DTextureBank.PropSprite.UNIT_EMP_MENAVLIATON
                CultureId.STYRGJA -> Hd2DTextureBank.PropSprite.UNIT_STY_SPEARMAN
                CultureId.KHUZAAR -> Hd2DTextureBank.PropSprite.UNIT_KHU_DARKHAN
                CultureId.BATTANIA -> Hd2DTextureBank.PropSprite.UNIT_BAT_OATHSWORN
                CultureId.ASARAI -> Hd2DTextureBank.PropSprite.UNIT_ASA_INFANTRY
                CultureId.VLANDIR, null -> Hd2DTextureBank.PropSprite.UNIT_VLA_PIKEMAN
            }
        }
        return when (u.culture) {
            CultureId.EMPIRE -> Hd2DTextureBank.PropSprite.UNIT_EMP_LEGIONARY
            CultureId.STYRGJA -> Hd2DTextureBank.PropSprite.UNIT_STY_HUSCARL
            CultureId.KHUZAAR -> Hd2DTextureBank.PropSprite.UNIT_KHU_DARKHAN
            CultureId.ASARAI -> Hd2DTextureBank.PropSprite.UNIT_ASA_INFANTRY
            CultureId.BATTANIA -> Hd2DTextureBank.PropSprite.UNIT_BAT_OATHSWORN
            CultureId.VLANDIR, null -> Hd2DTextureBank.PropSprite.UNIT_VLA_SERGEANT
        }
    }
}
