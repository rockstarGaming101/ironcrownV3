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
import kotlin.math.atan2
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
        val isHorseArcherPhase = u.isMounted && (u.isRanged || u.formation == TroopFormation.HORSE_ARCHERS)
        val strideFreq = when {
            isHorseArcherPhase -> 6.8f + moveWeight * 5.6f
            u.isMounted -> 5.8f + moveWeight * 5.2f
            else -> 7.4f
        }
        val phase = timeSec * strideFreq + (seed and 0xFF) * 0.09f
        val hitFlash = (u.hitFlashTimer / 0.18f).coerceIn(0f, 1f)
        val swingT = if (u.swingAnimTimer > 0f) {
            (1f - (u.swingAnimTimer / u.swingDuration.coerceAtLeast(0.45f)).coerceIn(0f, 1f))
        } else 0f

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
            Hd2DTextureBank.PropSprite.UNIT_ASA_VET_FARIS,
            Hd2DTextureBank.PropSprite.UNIT_KHU_KHESHIG,
            Hd2DTextureBank.PropSprite.UNIT_KHU_KHAN_GUARD,
            Hd2DTextureBank.PropSprite.UNIT_MINOR_GHILMAN,
            Hd2DTextureBank.PropSprite.UNIT_MINOR_BENI_ZILAL -> 82f
            Hd2DTextureBank.PropSprite.UNIT_CAVALRY,
            Hd2DTextureBank.PropSprite.UNIT_VLA_VANGUARD,
            Hd2DTextureBank.PropSprite.UNIT_VLA_GALLANT,
            Hd2DTextureBank.PropSprite.UNIT_EMP_EQUITE,
            Hd2DTextureBank.PropSprite.UNIT_EMP_HEAVY_HORSEMAN,
            Hd2DTextureBank.PropSprite.UNIT_EMP_BUCELLARII,
            Hd2DTextureBank.PropSprite.UNIT_STY_DRUZHINNIK,
            Hd2DTextureBank.PropSprite.UNIT_ASA_FARIS,
            Hd2DTextureBank.PropSprite.UNIT_KHU_HORSEMAN,
            Hd2DTextureBank.PropSprite.UNIT_KHU_LANCER,
            Hd2DTextureBank.PropSprite.UNIT_MERC_WATCHMAN,
            Hd2DTextureBank.PropSprite.UNIT_MINOR_JAWWAL_CAMELRY,
            Hd2DTextureBank.PropSprite.UNIT_MINOR_KARAKHERGIT -> 78f
            Hd2DTextureBank.PropSprite.UNIT_VLA_SQUIRE,
            Hd2DTextureBank.PropSprite.UNIT_KHU_RAIDER,
            Hd2DTextureBank.PropSprite.UNIT_KHU_TORGUUD,
            Hd2DTextureBank.PropSprite.UNIT_ASA_TRIBAL_HORSE,
            Hd2DTextureBank.PropSprite.UNIT_ASA_MAMLUKE_REGULAR,
            Hd2DTextureBank.PropSprite.UNIT_BANDIT_MOUNTAIN_HIGHWAYMAN,
            Hd2DTextureBank.PropSprite.UNIT_BANDIT_STEPPE_MARAUDER,
            Hd2DTextureBank.PropSprite.UNIT_BANDIT_DESERT_HARAMI,
            Hd2DTextureBank.PropSprite.UNIT_MERC_SCOUT -> 75f
            Hd2DTextureBank.PropSprite.UNIT_HORSE_ARCHER,
            Hd2DTextureBank.PropSprite.UNIT_KHU_NOBLE_SON,
            Hd2DTextureBank.PropSprite.UNIT_KHU_QANGLI,
            Hd2DTextureBank.PropSprite.UNIT_KHU_HORSE_ARCHER,
            Hd2DTextureBank.PropSprite.UNIT_ASA_YOUTH,
            Hd2DTextureBank.PropSprite.UNIT_BAT_RAIDER_CAV,
            Hd2DTextureBank.PropSprite.UNIT_BAT_HORSEMAN,
            Hd2DTextureBank.PropSprite.UNIT_BANDIT_STEPPE_RAIDER,
            Hd2DTextureBank.PropSprite.UNIT_BANDIT_DESERT_BEDOUIN,
            Hd2DTextureBank.PropSprite.UNIT_MERC_ARMED_TRADER -> 74f
            Hd2DTextureBank.PropSprite.UNIT_SPEARMAN,
            Hd2DTextureBank.PropSprite.UNIT_VLA_FOOTMAN,
            Hd2DTextureBank.PropSprite.UNIT_VLA_PIKEMAN,
            Hd2DTextureBank.PropSprite.UNIT_VLA_BILLMAN,
            Hd2DTextureBank.PropSprite.UNIT_EMP_MENAVLIATON,
            Hd2DTextureBank.PropSprite.UNIT_EMP_ELITE_MENAVLIATON,
            Hd2DTextureBank.PropSprite.UNIT_STY_SPEARMAN_T4,
            Hd2DTextureBank.PropSprite.UNIT_STY_SPEARMAN,
            Hd2DTextureBank.PropSprite.UNIT_KHU_DARKHAN,
            Hd2DTextureBank.PropSprite.UNIT_KHU_SPEARMAN,
            Hd2DTextureBank.PropSprite.UNIT_BAT_PICKED_WARRIOR,
            Hd2DTextureBank.PropSprite.UNIT_BAT_OATHSWORN,
            Hd2DTextureBank.PropSprite.UNIT_BANDIT_MOUNTAIN_BRIGAND,
            Hd2DTextureBank.PropSprite.UNIT_MERC_HIRED_PIKE,
            Hd2DTextureBank.PropSprite.UNIT_MILITIA_SPEARMAN,
            Hd2DTextureBank.PropSprite.UNIT_MILITIA_VET_SPEARMAN,
            Hd2DTextureBank.PropSprite.UNIT_MINOR_LAKEPIKE,
            Hd2DTextureBank.PropSprite.UNIT_MINOR_TRIARII -> 58f
            Hd2DTextureBank.PropSprite.UNIT_TWO_HANDED,
            Hd2DTextureBank.PropSprite.UNIT_VLA_VOULGIER,
            Hd2DTextureBank.PropSprite.UNIT_STY_BRIGAND,
            Hd2DTextureBank.PropSprite.UNIT_STY_BERSERKER,
            Hd2DTextureBank.PropSprite.UNIT_STY_ULFHEDNAR,
            Hd2DTextureBank.PropSprite.UNIT_ASA_MAMLUKE_GUARD,
            Hd2DTextureBank.PropSprite.UNIT_ASA_PALACE_GUARD,
            Hd2DTextureBank.PropSprite.UNIT_ASA_MAMLUKE_AXEMAN,
            Hd2DTextureBank.PropSprite.UNIT_BAT_FALX,
            Hd2DTextureBank.PropSprite.UNIT_BAT_FALXMAN,
            Hd2DTextureBank.PropSprite.UNIT_BANDIT_SEA_WARRIOR,
            Hd2DTextureBank.PropSprite.UNIT_MERC_MACEMAN,
            Hd2DTextureBank.PropSprite.UNIT_MINOR_SKOLDER_BRODA,
            Hd2DTextureBank.PropSprite.UNIT_MINOR_WOLFSKIN -> 57f
            Hd2DTextureBank.PropSprite.UNIT_INFANTRY,
            Hd2DTextureBank.PropSprite.UNIT_VLA_SWORDSMAN,
            Hd2DTextureBank.PropSprite.UNIT_VLA_SERGEANT,
            Hd2DTextureBank.PropSprite.UNIT_EMP_LEGIONARY,
            Hd2DTextureBank.PropSprite.UNIT_EMP_VET_INFANTRY,
            Hd2DTextureBank.PropSprite.UNIT_EMP_TRAINED_INF,
            Hd2DTextureBank.PropSprite.UNIT_EMP_INFANTRY,
            Hd2DTextureBank.PropSprite.UNIT_EMP_VIGLA,
            Hd2DTextureBank.PropSprite.UNIT_STY_AXEMAN,
            Hd2DTextureBank.PropSprite.UNIT_STY_HUSCARL,
            Hd2DTextureBank.PropSprite.UNIT_STY_WARRIOR,
            Hd2DTextureBank.PropSprite.UNIT_STY_SOLDIER,
            Hd2DTextureBank.PropSprite.UNIT_STY_VARYAG_YOUTH,
            Hd2DTextureBank.PropSprite.UNIT_STY_VARYAG,
            Hd2DTextureBank.PropSprite.UNIT_ASA_FOOTMAN,
            Hd2DTextureBank.PropSprite.UNIT_ASA_MAMLUKE_SOLDIER,
            Hd2DTextureBank.PropSprite.UNIT_ASA_INFANTRY,
            Hd2DTextureBank.PropSprite.UNIT_ASA_VET_INFANTRY,
            Hd2DTextureBank.PropSprite.UNIT_KHU_TRIBAL_WARRIOR,
            Hd2DTextureBank.PropSprite.UNIT_KHU_TRIBESMAN,
            Hd2DTextureBank.PropSprite.UNIT_BAT_TRAINED_WARRIOR,
            Hd2DTextureBank.PropSprite.UNIT_BAT_CLANWARRIOR,
            Hd2DTextureBank.PropSprite.UNIT_MERC_SELLSWORD,
            Hd2DTextureBank.PropSprite.UNIT_MERC_WATCHMAN_FOOT,
            Hd2DTextureBank.PropSprite.UNIT_MERC_HIRED_BLADE,
            Hd2DTextureBank.PropSprite.UNIT_BANDIT_SEA_RAIDER,
            Hd2DTextureBank.PropSprite.UNIT_MINOR_HIDDEN_HAND -> 55f
            Hd2DTextureBank.PropSprite.UNIT_ASA_SKIRMISHER,
            Hd2DTextureBank.PropSprite.UNIT_ASA_VETERAN_SKIRMISHER,
            Hd2DTextureBank.PropSprite.UNIT_BAT_SKIRMISHER,
            Hd2DTextureBank.PropSprite.UNIT_BAT_WOODRUNNER,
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
            Hd2DTextureBank.PropSprite.UNIT_VLA_CROSSBOWMAN,
            Hd2DTextureBank.PropSprite.UNIT_VLA_HARDENED_CROSSBOW,
            Hd2DTextureBank.PropSprite.UNIT_EMP_CROSSBOWMAN,
            Hd2DTextureBank.PropSprite.UNIT_EMP_VET_CROSSBOW,
            Hd2DTextureBank.PropSprite.UNIT_EMP_CROSSBOW,
            Hd2DTextureBank.PropSprite.UNIT_ARCHER,
            Hd2DTextureBank.PropSprite.UNIT_EMP_ARCHER,
            Hd2DTextureBank.PropSprite.UNIT_EMP_TRAINED_ARCHER,
            Hd2DTextureBank.PropSprite.UNIT_EMP_VET_ARCHER,
            Hd2DTextureBank.PropSprite.UNIT_EMP_PALATINE,
            Hd2DTextureBank.PropSprite.UNIT_STY_SKIRMISHER,
            Hd2DTextureBank.PropSprite.UNIT_STY_ARCHER,
            Hd2DTextureBank.PropSprite.UNIT_STY_HUNTER_ARCHER,
            Hd2DTextureBank.PropSprite.UNIT_KHU_HUNTER,
            Hd2DTextureBank.PropSprite.UNIT_KHU_MARKSMAN,
            Hd2DTextureBank.PropSprite.UNIT_ASA_ARCHER_T3,
            Hd2DTextureBank.PropSprite.UNIT_ASA_ARCHER_T4,
            Hd2DTextureBank.PropSprite.UNIT_ASA_ARCHER,
            Hd2DTextureBank.PropSprite.UNIT_BAT_SCOUT,
            Hd2DTextureBank.PropSprite.UNIT_BAT_HIGHBORN_YOUTH,
            Hd2DTextureBank.PropSprite.UNIT_BAT_HIGHBORN_WARRIOR,
            Hd2DTextureBank.PropSprite.UNIT_BAT_HERO,
            Hd2DTextureBank.PropSprite.UNIT_BAT_FIANN,
            Hd2DTextureBank.PropSprite.UNIT_BAT_FIANN_CHAMPION,
            Hd2DTextureBank.PropSprite.UNIT_BANDIT_RAIDER,
            Hd2DTextureBank.PropSprite.UNIT_BANDIT_FOREST_BUSHWHACKER,
            Hd2DTextureBank.PropSprite.UNIT_BANDIT_FOREST_FREEBOOTER,
            Hd2DTextureBank.PropSprite.UNIT_MERC_CROSSBOW,
            Hd2DTextureBank.PropSprite.UNIT_MERC_HIRED_CROSSBOW,
            Hd2DTextureBank.PropSprite.UNIT_MILITIA_ARCHER,
            Hd2DTextureBank.PropSprite.UNIT_MILITIA_VET_ARCHER,
            Hd2DTextureBank.PropSprite.UNIT_MINOR_FOREST_OUTLAW -> 52f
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
            prop == Hd2DTextureBank.PropSprite.UNIT_STY_BRIGAND ||
            prop == Hd2DTextureBank.PropSprite.UNIT_STY_BERSERKER ||
            prop == Hd2DTextureBank.PropSprite.UNIT_STY_ULFHEDNAR ||
            prop == Hd2DTextureBank.PropSprite.UNIT_ASA_MAMLUKE_GUARD ||
            prop == Hd2DTextureBank.PropSprite.UNIT_ASA_PALACE_GUARD ||
            prop == Hd2DTextureBank.PropSprite.UNIT_ASA_MAMLUKE_AXEMAN ||
            prop == Hd2DTextureBank.PropSprite.UNIT_BAT_FALX ||
            prop == Hd2DTextureBank.PropSprite.UNIT_BAT_FALXMAN ||
            prop == Hd2DTextureBank.PropSprite.UNIT_BANDIT_SEA_WARRIOR ||
            prop == Hd2DTextureBank.PropSprite.UNIT_MERC_MACEMAN ||
            prop == Hd2DTextureBank.PropSprite.UNIT_MINOR_SKOLDER_BRODA ||
            prop == Hd2DTextureBank.PropSprite.UNIT_MINOR_WOLFSKIN
        val isPolearmThrust = prop == Hd2DTextureBank.PropSprite.UNIT_SPEARMAN ||
            prop == Hd2DTextureBank.PropSprite.UNIT_VLA_FOOTMAN ||
            prop == Hd2DTextureBank.PropSprite.UNIT_VLA_PIKEMAN ||
            prop == Hd2DTextureBank.PropSprite.UNIT_VLA_BILLMAN ||
            prop == Hd2DTextureBank.PropSprite.UNIT_EMP_MENAVLIATON ||
            prop == Hd2DTextureBank.PropSprite.UNIT_EMP_ELITE_MENAVLIATON ||
            prop == Hd2DTextureBank.PropSprite.UNIT_STY_SPEARMAN_T4 ||
            prop == Hd2DTextureBank.PropSprite.UNIT_STY_SPEARMAN ||
            prop == Hd2DTextureBank.PropSprite.UNIT_KHU_DARKHAN ||
            prop == Hd2DTextureBank.PropSprite.UNIT_KHU_SPEARMAN ||
            prop == Hd2DTextureBank.PropSprite.UNIT_BAT_PICKED_WARRIOR ||
            prop == Hd2DTextureBank.PropSprite.UNIT_BAT_OATHSWORN ||
            prop == Hd2DTextureBank.PropSprite.UNIT_BANDIT_MOUNTAIN_BRIGAND ||
            prop == Hd2DTextureBank.PropSprite.UNIT_MERC_HIRED_PIKE ||
            prop == Hd2DTextureBank.PropSprite.UNIT_MILITIA_SPEARMAN ||
            prop == Hd2DTextureBank.PropSprite.UNIT_MILITIA_VET_SPEARMAN ||
            prop == Hd2DTextureBank.PropSprite.UNIT_MINOR_LAKEPIKE ||
            prop == Hd2DTextureBank.PropSprite.UNIT_MINOR_TRIARII
        val isHorseArcher = u.isMounted && (u.isRanged || u.formation == TroopFormation.HORSE_ARCHERS)
        val isShockCavalry = u.isMounted && !isHorseArcher && (
            u.weaponKind == WeaponKind.POLEARM ||
                prop == Hd2DTextureBank.PropSprite.UNIT_VLA_BANNER_KNIGHT ||
                prop == Hd2DTextureBank.PropSprite.UNIT_VLA_CHAMPION ||
                prop == Hd2DTextureBank.PropSprite.UNIT_VLA_GALLANT ||
                prop == Hd2DTextureBank.PropSprite.UNIT_VLA_VANGUARD ||
                prop == Hd2DTextureBank.PropSprite.UNIT_VLA_SQUIRE ||
                prop == Hd2DTextureBank.PropSprite.UNIT_CAVALRY ||
                prop == Hd2DTextureBank.PropSprite.UNIT_EMP_ELITE_CATAPHRACT ||
                prop == Hd2DTextureBank.PropSprite.UNIT_EMP_CATAPHRACT ||
                prop == Hd2DTextureBank.PropSprite.UNIT_EMP_HEAVY_HORSEMAN ||
                prop == Hd2DTextureBank.PropSprite.UNIT_EMP_EQUITE ||
                prop == Hd2DTextureBank.PropSprite.UNIT_STY_DRUZHINNIK ||
                prop == Hd2DTextureBank.PropSprite.UNIT_STY_DRUZHINNIK_CHAMP ||
                prop == Hd2DTextureBank.PropSprite.UNIT_ASA_VANGUARD_FARIS ||
                prop == Hd2DTextureBank.PropSprite.UNIT_ASA_VET_FARIS ||
                prop == Hd2DTextureBank.PropSprite.UNIT_ASA_FARIS ||
                prop == Hd2DTextureBank.PropSprite.UNIT_ASA_MAMLUKE_CAV ||
                prop == Hd2DTextureBank.PropSprite.UNIT_KHU_LANCER ||
                prop == Hd2DTextureBank.PropSprite.UNIT_MINOR_BENI_ZILAL ||
                prop == Hd2DTextureBank.PropSprite.UNIT_MINOR_GHILMAN
            )
        val isLightCavalry = u.isMounted && !isHorseArcher && !isShockCavalry
        val chargeK = if (u.isMounted) ((u.chargeMomentum - 0.22f) / 0.78f).coerceIn(0f, 1f) else 0f
        val isThrowSwing = u.lastAttackWasThrow && swingT > 0.01f
        val isBowUnit = u.isRanged && !u.isCrossbow
        val recoilAmt = (u.hitRecoilTimer / 0.25f).coerceIn(0f, 1f)
        val knockAmt = (u.knockbackTimer / 0.30f).coerceIn(0f, 1f)

        // Three-phase melee envelope: anticipation windup (0..0.24), explosive lunge (0.24..0.64), settle (0.64..1.0)
        val windupK = if (swingT in 0.01f..0.24f) sin((swingT / 0.24f) * PI.toFloat() * 0.5f) else 0f
        val strikeK = if (swingT in 0.24f..0.64f) sin(((swingT - 0.24f) / 0.40f) * PI.toFloat()) else 0f
        val settleK = if (swingT > 0.64f) (1f - (swingT - 0.64f) / 0.36f) else 0f

        val lungeX = when {
            isThrowSwing -> -windupK * 5.8f + strikeK * 10.5f
            u.isCrossbow && swingT in 0.04f..0.38f -> -sin(((swingT - 0.04f) / 0.34f) * PI.toFloat()) * 5.4f
            isBowUnit && swingT in 0.02f..0.34f -> -sin(((swingT - 0.02f) / 0.32f) * PI.toFloat()) * (if (isHorseArcher) 2.6f else 3.4f)
            isShockCavalry -> -windupK * 4.2f + strikeK * (15.5f + chargeK * 4.5f) + chargeK * 3.2f
            !u.isRanged -> -windupK * when {
                isTwoHanded -> 6.8f
                isPolearmThrust -> 4.4f
                else -> 3.8f
            } + strikeK * when {
                isTwoHanded -> 15.5f
                isPolearmThrust -> 13.5f
                isLightCavalry -> 12.2f
                u.isMounted -> 11.0f
                else -> 9.4f
            }
            else -> 0f
        } - recoilAmt * 5.8f - knockAmt * 5.4f

        val strideSkewX = when {
            isShockCavalry -> sin(phase) * moveWeight * 0.085f + chargeK * 0.095f
            isHorseArcher -> sin(phase) * moveWeight * 0.068f + (if (moveWeight > 0.5f) 0.025f else 0f)
            u.isMounted -> sin(phase) * moveWeight * 0.078f + chargeK * 0.055f
            else -> sin(phase) * moveWeight * 0.055f + (if (moveWeight > 0.5f) 0.03f else 0f)
        }
        val strideScaleX = 1.0f + sin(phase * 2f) * moveWeight * when {
            isShockCavalry -> 0.048f + chargeK * 0.018f
            isHorseArcher -> 0.038f
            u.isMounted -> 0.042f
            else -> 0.020f
        }
        val strideScaleY = 1.0f - sin(phase * 2f) * moveWeight * (if (u.isMounted) 0.026f else 0.022f)
        val breathScaleY = 1.0f + sin(timeSec * 3.1f + seed * 0.04f) * (if (moveWeight < 0.2f) 0.016f else 0.006f)

        val pitchDeg = when {
            u.isBraced && !u.isMounted -> 7.2f
            u.isBlocking && !u.isMounted -> -3.8f
            isThrowSwing -> -windupK * 15f + strikeK * 16f
            u.isCrossbow && swingT in 0.04f..0.40f -> -sin(((swingT - 0.04f) / 0.36f) * PI.toFloat()) * 7.0f
            isHorseArcher -> sin(phase) * (0.6f + moveWeight * 3.2f) +
                (if (swingT in 0.02f..0.32f) -sin(((swingT - 0.02f) / 0.30f) * PI.toFloat()) * 4.6f else 0f)
            isBowUnit && swingT in 0.02f..0.32f -> -sin(((swingT - 0.02f) / 0.30f) * PI.toFloat()) * 5.0f
            isShockCavalry -> sin(phase) * (0.5f + moveWeight * 3.6f) + chargeK * 7.8f +
                (if (!u.isRanged) -windupK * 3.2f + strikeK * 8.8f else 0f)
            u.isMounted -> sin(phase) * (0.5f + moveWeight * 3.0f) + chargeK * 3.4f +
                (if (!u.isRanged) -windupK * 5.0f + strikeK * 7.8f else 0f)
            else -> sin(phase) * moveWeight * 3.4f +
                (if (!u.isRanged) {
                    -windupK * (if (isTwoHanded) 14.0f else if (isPolearmThrust) 5.8f else 6.2f) +
                        strikeK * (if (isTwoHanded) 15.5f else if (isPolearmThrust) 8.4f else 9.0f) +
                        settleK * 1.8f
                } else 0f)
        }
        val recoilDeg = -(hitFlash * 7.5f + recoilAmt * 11.0f + knockAmt * 6.5f)

        // Crisp ground-skimming hoof air-wake ticks synchronized to gallop phase (ZERO mud/dust, ZERO horse bounce!)
        if (u.isMounted && moveWeight > 0.36f) {
            val hoofAlpha = ((moveWeight - 0.30f) * 1.35f).coerceIn(0f, 1f) * (if (isShockCavalry) 185 else 145)
            stroke.color = Color.argb(hoofAlpha.toInt(), 246, 244, 226)
            stroke.strokeWidth = if (isShockCavalry) 2.2f else 1.7f
            val frontCycle = (sin(phase) * 0.5f + 0.5f)
            val rearCycle = (sin(phase + PI.toFloat()) * 0.5f + 0.5f)
            if (frontCycle > 0.45f) {
                val fx = drawW * 0.22f - frontCycle * 10f
                val fy = -1f
                canvas.drawLine(fx, fy, fx - 12f - moveWeight * 8f, fy - 1.5f, stroke)
            }
            if (rearCycle > 0.45f) {
                val rx = -drawW * 0.20f - rearCycle * 10f
                val ry = -1f
                canvas.drawLine(rx, ry, rx - 14f - moveWeight * 10f, ry - 2f, stroke)
            }
        }

        // Crisp speed wind-lines trailing galloping cavalry (wider slipstream ribbons for shock cavalry!)
        if (u.isMounted && (u.chargeMomentum > 0.30f || moveWeight > 0.62f)) {
            val windNorm = (moveWeight * 0.65f + u.chargeMomentum * 0.55f).coerceIn(0f, 1f)
            val windAlpha = (windNorm * (if (isShockCavalry) 178 else 130)).toInt()
            stroke.color = if (isShockCavalry && chargeK > 0.35f) {
                Color.argb(windAlpha, 255, 240, 192)
            } else {
                Color.argb(windAlpha, 245, 244, 232)
            }
            stroke.strokeWidth = if (isShockCavalry) 2.3f else 1.6f
            val lineCount = if (isShockCavalry && chargeK > 0.25f) 4 else 3
            for (l in 0 until lineCount) {
                val ly = -drawH * (0.24f + l * (0.60f / lineCount))
                val lx = -drawW * 0.34f - ((timeSec * (if (isShockCavalry) 128f else 95f) + seed * 7 + l * 19f) % 20f)
                val len = if (isShockCavalry) 24f + moveWeight * 22f else 16f + moveWeight * 14f
                canvas.drawLine(lx, ly, lx - len, ly, stroke)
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
            prop == Hd2DTextureBank.PropSprite.UNIT_VLA_GALLANT ||
            prop == Hd2DTextureBank.PropSprite.UNIT_VLA_SQUIRE ||
            prop == Hd2DTextureBank.PropSprite.UNIT_EMP_EQUITE ||
            prop == Hd2DTextureBank.PropSprite.UNIT_EMP_HEAVY_HORSEMAN ||
            prop == Hd2DTextureBank.PropSprite.UNIT_EMP_CATAPHRACT ||
            prop == Hd2DTextureBank.PropSprite.UNIT_STY_DRUZHINNIK ||
            prop == Hd2DTextureBank.PropSprite.UNIT_STY_DRUZHINNIK_CHAMP ||
            prop == Hd2DTextureBank.PropSprite.UNIT_KHU_RAIDER ||
            prop == Hd2DTextureBank.PropSprite.UNIT_KHU_HORSEMAN ||
            prop == Hd2DTextureBank.PropSprite.UNIT_KHU_LANCER ||
            prop == Hd2DTextureBank.PropSprite.UNIT_ASA_YOUTH ||
            prop == Hd2DTextureBank.PropSprite.UNIT_ASA_TRIBAL_HORSE ||
            prop == Hd2DTextureBank.PropSprite.UNIT_ASA_FARIS ||
            prop == Hd2DTextureBank.PropSprite.UNIT_ASA_VET_FARIS ||
            prop == Hd2DTextureBank.PropSprite.UNIT_ASA_VANGUARD_FARIS ||
            prop == Hd2DTextureBank.PropSprite.UNIT_BAT_HORSEMAN ||
            prop == Hd2DTextureBank.PropSprite.UNIT_MERC_WATCHMAN ||
            prop == Hd2DTextureBank.PropSprite.UNIT_BANDIT_MOUNTAIN_HIGHWAYMAN ||
            prop == Hd2DTextureBank.PropSprite.UNIT_BANDIT_DESERT_BEDOUIN ||
            prop == Hd2DTextureBank.PropSprite.UNIT_MINOR_BENI_ZILAL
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

        // Bold golden-white defensive shield glint arc + cross-star parry flare when blocking
        if (u.isBlocking && !u.isRanged) {
            val parryHot = hitFlash > 0.1f
            stroke.color = Color.argb(if (parryHot) 252 else 195, 255, 232, 162)
            stroke.strokeWidth = if (parryHot) 4.4f else 2.8f
            tmpRect.set(3f, -drawH * 0.74f, 24f, -drawH * 0.20f)
            canvas.drawArc(tmpRect, -68f, 136f, false, stroke)
            if (parryHot) {
                stroke.color = Color.argb((hitFlash * 255).toInt(), 255, 255, 236)
                stroke.strokeWidth = 2.1f
                canvas.drawArc(tmpRect, -58f, 116f, false, stroke)
                val px = 19f
                val py = -drawH * 0.47f
                val ray = 8f + hitFlash * 11f
                fill.color = Color.argb((hitFlash * 245).toInt(), 255, 248, 214)
                canvas.drawCircle(px, py, 5.8f * hitFlash, fill)
                stroke.color = Color.argb((hitFlash * 250).toInt(), 255, 252, 224)
                stroke.strokeWidth = 2.2f
                canvas.drawLine(px - ray, py, px + ray, py, stroke)
                canvas.drawLine(px, py - ray, px, py + ray, stroke)
            }
        }

        // Shock Cavalry: glowing couched-lance readiness beam & pulsing tip star as charge momentum builds
        if (isShockCavalry && chargeK > 0.16f && swingT < 0.18f) {
            val pulse = 0.72f + 0.28f * sin(timeSec * 14f + seed * 0.17f)
            val lAlpha = (chargeK * pulse * 225).toInt().coerceIn(0, 230)
            val ly = -drawH * 0.54f
            val startX = drawW * 0.04f
            val tipX = drawW * 0.46f + 16f + chargeK * 18f
            stroke.color = Color.argb((lAlpha * 0.58f).toInt(), 255, 214, 118)
            stroke.strokeWidth = 5.4f * (0.6f + chargeK * 0.4f)
            canvas.drawLine(startX, ly + 1f, tipX, ly - 2f, stroke)
            stroke.color = Color.argb(lAlpha, 255, 252, 230)
            stroke.strokeWidth = 2.2f
            canvas.drawLine(startX + 8f, ly + 0.5f, tipX + 4f, ly - 2f, stroke)
            val gr = (4.5f + chargeK * 5.2f) * pulse
            stroke.color = Color.argb(lAlpha, 255, 248, 206)
            stroke.strokeWidth = 1.7f
            canvas.drawLine(tipX + 2f - gr, ly - 2f, tipX + 2f + gr, ly - 2f, stroke)
            canvas.drawLine(tipX + 2f, ly - 2f - gr, tipX + 2f, ly - 2f + gr, stroke)
            fill.color = Color.argb(lAlpha, 255, 255, 240)
            canvas.drawCircle(tipX + 2f, ly - 2f, gr * 0.34f, fill)
        }

        // Ranged release FX + Horse Archer true-angle draw glint & Parthian-shot bowstring snap!
        val localShotDeg = if (isHorseArcher) {
            val lx = if (facingRight) cos(u.lastShotAngle) else -cos(u.lastShotAngle)
            val ly = sin(u.lastShotAngle)
            Math.toDegrees(atan2(ly, lx).toDouble()).toFloat()
        } else 0f

        // Horse Archer pre-shot drawn composite bow glint along true aim vector (reads clearly in Cantabrian circle!)
        if (isHorseArcher && u.isRanged && u.attackCooldown < 0.55f && swingT <= 0.01f) {
            val drawNorm = (1f - (u.attackCooldown / 0.55f)).coerceIn(0f, 1f)
            val gx = 0f
            val gy = -drawH * 0.68f
            canvas.save()
            canvas.translate(gx, gy)
            canvas.rotate(localShotDeg)
            val gA = (drawNorm * 195).toInt().coerceIn(0, 195)
            stroke.color = Color.argb((gA * 0.72f).toInt(), 255, 238, 176)
            stroke.strokeWidth = 1.6f
            canvas.drawLine(14f, 0f, 24f + drawNorm * 10f, 0f, stroke)
            fill.color = Color.argb(gA, 255, 252, 224)
            canvas.drawCircle(24f + drawNorm * 10f, 0f, 2.2f + drawNorm * 1.4f, fill)
            canvas.restore()
        }

        if (u.isRanged && swingT in 0.03f..0.34f) {
            val pRel = ((swingT - 0.03f) / 0.31f).coerceIn(0f, 1f)
            val snapA = ((1f - pRel) * 240).toInt().coerceIn(0, 240)
            if (isHorseArcher) {
                // Rotate bowstring snap, air-flick ring & launch streak along true Parthian/flank shot angle
                canvas.save()
                canvas.translate(0f, -drawH * 0.68f)
                canvas.rotate(localShotDeg)
                val mx = 22f
                val stringPull = (1f - pRel) * 6.0f
                tmpPath.reset()
                tmpPath.moveTo(mx - 4f, -12f)
                tmpPath.quadTo(mx - 4f + stringPull, 0f, mx - 4f, 12f)
                stroke.color = Color.argb(snapA, 255, 248, 220)
                stroke.strokeWidth = 2.2f * (1f - pRel * 0.35f)
                canvas.drawPath(tmpPath, stroke)
                // Crisp arrow-launch flash line
                stroke.color = Color.argb(snapA, 255, 255, 238)
                stroke.strokeWidth = 2.4f * (1f - pRel * 0.45f)
                canvas.drawLine(mx, 0f, mx + 18f + pRel * 14f, 0f, stroke)
                val ringR = 4.0f + pRel * 10.5f
                stroke.color = Color.argb((snapA * 0.82f).toInt(), 242, 248, 255)
                stroke.strokeWidth = 1.7f * (1f - pRel * 0.5f)
                canvas.drawCircle(mx + 6f + pRel * 5f, 0f, ringR, stroke)
                canvas.restore()
            } else {
                val mx = if (u.isMounted) drawW * 0.34f else drawW * 0.39f
                val my = if (u.isMounted) -drawH * 0.68f else -drawH * 0.63f
                if (u.isCrossbow) {
                    val ray = 7f + (1f - pRel) * 8f
                    stroke.color = Color.argb(snapA, 255, 236, 168)
                    stroke.strokeWidth = 2.8f * (1f - pRel * 0.45f)
                    canvas.drawLine(mx - 4f, my, mx + 18f + pRel * 8f, my - 2f, stroke)
                    stroke.color = Color.argb(snapA, 255, 252, 232)
                    stroke.strokeWidth = 2.0f
                    canvas.drawLine(mx + 2f - ray * 0.55f, my, mx + 2f + ray, my, stroke)
                    canvas.drawLine(mx + 2f, my - ray * 0.85f, mx + 2f, my + ray * 0.85f, stroke)
                    fill.color = Color.argb(snapA, 255, 248, 210)
                    canvas.drawCircle(mx + 2f, my, 4.0f * (1f - pRel * 0.5f), fill)
                } else {
                    val bowX = mx - 4f
                    val stringPull = (1f - pRel) * 5.5f
                    tmpPath.reset()
                    tmpPath.moveTo(bowX, my - 13f)
                    tmpPath.quadTo(bowX + stringPull, my, bowX, my + 13f)
                    stroke.color = Color.argb(snapA, 255, 248, 224)
                    stroke.strokeWidth = 2.1f * (1f - pRel * 0.35f)
                    canvas.drawPath(tmpPath, stroke)
                    val ringR = 3.5f + pRel * 9.5f
                    stroke.color = Color.argb((snapA * 0.78f).toInt(), 242, 248, 255)
                    stroke.strokeWidth = 1.6f * (1f - pRel * 0.5f)
                    canvas.drawCircle(mx + 6f + pRel * 5f, my - 1f, ringR, stroke)
                }
            }
        }

        // Overhead circular whoosh arc on javelin throws
        if (isThrowSwing && swingT in 0.18f..0.60f) {
            val pJav = ((swingT - 0.18f) / 0.42f).coerceIn(0f, 1f)
            val javA = ((1f - pJav) * 230).toInt().coerceIn(0, 230)
            tmpRect.set(-14f, -drawH * 0.96f, 30f, -drawH * 0.44f)
            stroke.color = Color.argb(javA, 244, 240, 216)
            stroke.strokeWidth = 4.0f * (1f - pJav * 0.5f)
            canvas.drawArc(tmpRect, -135f + pJav * 22f, 128f * (1f - pJav * 0.25f), false, stroke)
            stroke.color = Color.argb((javA * 0.85f).toInt(), 255, 255, 255)
            stroke.strokeWidth = 1.8f * (1f - pJav * 0.45f)
            canvas.drawArc(tmpRect, -130f + pJav * 25f, 96f * (1f - pJav * 0.3f), false, stroke)
        }

        // Multi-layer kinetic attack VFX (shock-cav couched lance cone, mounted sabre sweep, pike thrust, 2H cleave, 1H crescent!)
        if (!u.isRanged && !isThrowSwing && swingT in 0.16f..0.90f) {
            val pFrac = ((swingT - 0.16f) / 0.74f).coerceIn(0f, 1f)
            val arcAlpha = ((1f - pFrac) * (if (isTwoHanded || isShockCavalry) 252 else 232)).toInt().coerceIn(0, 252)
            val coreAlpha = ((1f - pFrac) * 255).toInt().coerceIn(0, 255)
            when {
                isShockCavalry -> {
                    // Explosive couched-lance supersonic beam + double V-chevron shock cones + massive golden tip star!
                    val yOff = -drawH * 0.54f
                    val reach = 48f + chargeK * 18f + pFrac * 36f
                    val tipY = yOff - 4f
                    stroke.color = Color.argb((arcAlpha * 0.62f).toInt(), 255, 206, 108)
                    stroke.strokeWidth = 10.5f * (1f - pFrac * 0.55f)
                    canvas.drawLine(0f, yOff + 1f, reach, tipY, stroke)
                    stroke.color = Color.argb(arcAlpha, 224, 240, 255)
                    stroke.strokeWidth = 5.4f * (1f - pFrac * 0.5f)
                    canvas.drawLine(8f, yOff, reach + 5f, tipY, stroke)
                    stroke.color = Color.argb(coreAlpha, 255, 255, 255)
                    stroke.strokeWidth = 2.6f * (1f - pFrac * 0.4f)
                    canvas.drawLine(14f, yOff - 0.6f, reach + 10f, tipY - 0.4f, stroke)
                    // Double sliding V-chevron shock cones along the lance
                    for (c in 0..1) {
                        val cx = (reach - 10f - c * 18f).coerceAtLeast(12f)
                        val wing = (12f + pFrac * 12f) * (1f - c * 0.25f)
                        stroke.color = Color.argb((arcAlpha * (0.85f - c * 0.3f)).toInt(), 255, 244, 204)
                        stroke.strokeWidth = (2.6f - c * 0.7f) * (1f - pFrac * 0.45f)
                        canvas.drawLine(cx - wing * 0.9f, tipY - wing, cx + 6f, tipY, stroke)
                        canvas.drawLine(cx - wing * 0.9f, tipY + wing, cx + 6f, tipY, stroke)
                    }
                    // Massive lance-tip glint star burst
                    val glintR = (1f - pFrac) * (12.5f + chargeK * 4f)
                    if (glintR > 1.4f) {
                        val tx = reach + 9f
                        stroke.color = Color.argb(coreAlpha, 255, 252, 230)
                        stroke.strokeWidth = 2.2f
                        canvas.drawLine(tx - glintR, tipY, tx + glintR, tipY, stroke)
                        canvas.drawLine(tx, tipY - glintR, tx, tipY + glintR, stroke)
                        fill.color = Color.argb(coreAlpha, 255, 255, 244)
                        canvas.drawCircle(tx, tipY, glintR * 0.38f, fill)
                    }
                }
                isPolearmThrust && swingT >= 0.20f -> {
                    // Triple-layer supersonic foot spear/pike thrust streak + tip star glint burst
                    val pp = ((swingT - 0.20f) / 0.70f).coerceIn(0f, 1f)
                    val pA = ((1f - pp) * 232).toInt().coerceIn(0, 232)
                    val cA = ((1f - pp) * 255).toInt().coerceIn(0, 255)
                    val yOff = -drawH * 0.52f
                    val reach = 38f + pp * 28f
                    val tipY = yOff - 5.5f
                    stroke.color = Color.argb((pA * 0.55f).toInt(), 176, 212, 255)
                    stroke.strokeWidth = 7.2f * (1f - pp * 0.55f)
                    canvas.drawLine(2f, yOff + 0.5f, reach, tipY, stroke)
                    stroke.color = Color.argb(pA, 224, 240, 255)
                    stroke.strokeWidth = 4.2f * (1f - pp * 0.5f)
                    canvas.drawLine(8f, yOff - 0.5f, reach + 3f, tipY, stroke)
                    stroke.color = Color.argb(cA, 255, 255, 255)
                    stroke.strokeWidth = 2.0f * (1f - pp * 0.4f)
                    canvas.drawLine(14f, yOff - 1.2f, reach + 7f, tipY - 0.5f, stroke)
                    val glintR = (1f - pp) * 9.5f
                    if (glintR > 1.2f) {
                        val tx = reach + 6f
                        stroke.color = Color.argb(cA, 255, 255, 255)
                        stroke.strokeWidth = 1.9f
                        canvas.drawLine(tx - glintR, tipY, tx + glintR, tipY, stroke)
                        canvas.drawLine(tx, tipY - glintR, tx, tipY + glintR, stroke)
                        fill.color = Color.argb(cA, 255, 252, 232)
                        canvas.drawCircle(tx, tipY, glintR * 0.36f, fill)
                    }
                }
                swingT >= 0.20f -> {
                    // Wide downward-sweeping saddle sabre crescent for light/melee cavalry, double 2H cleave, or crisp 1H arc
                    val pp = ((swingT - 0.20f) / 0.70f).coerceIn(0f, 1f)
                    val sA = ((1f - pp) * (if (isTwoHanded || isLightCavalry) 248 else 232)).toInt().coerceIn(0, 248)
                    val cA = ((1f - pp) * 255).toInt().coerceIn(0, 255)
                    val ax = if (u.isMounted) 16f else 9f
                    val ay = if (u.isMounted) -46f else -31f
                    val ar = when {
                        isTwoHanded -> 38f
                        isLightCavalry -> 37f
                        u.isMounted -> 34f
                        else -> 27f
                    }
                    val startAng = when {
                        isLightCavalry -> -114f
                        isTwoHanded -> -106f
                        else -> -76f
                    }
                    val sweepAng = when {
                        isLightCavalry -> 148f
                        isTwoHanded -> 158f
                        else -> 112f
                    }
                    val curStart = startAng + pp * 22f
                    val curSweep = sweepAng * (1f - pp * 0.24f)

                    if (isTwoHanded || isLightCavalry) {
                        val trailR = ar + 6f
                        tmpRect.set(ax - trailR, ay - trailR, ax + trailR, ay + trailR)
                        stroke.color = if (isTwoHanded) {
                            Color.argb((sA * 0.44f).toInt(), 255, 206, 118)
                        } else {
                            Color.argb((sA * 0.45f).toInt(), 182, 218, 255)
                        }
                        stroke.strokeWidth = 5.2f * (1f - pp * 0.5f)
                        canvas.drawArc(tmpRect, curStart - 10f, curSweep * 0.92f, false, stroke)
                    }

                    tmpRect.set(ax - ar, ay - ar, ax + ar, ay + ar)
                    stroke.color = if (isTwoHanded) Color.argb(sA, 255, 224, 148) else Color.argb(sA, 206, 228, 255)
                    stroke.strokeWidth = (if (isTwoHanded) 8.4f else if (u.isMounted) 6.8f else 5.2f) * (1f - pp * 0.42f)
                    canvas.drawArc(tmpRect, curStart, curSweep, false, stroke)

                    stroke.color = Color.argb(cA, 255, 255, 255)
                    stroke.strokeWidth = (if (isTwoHanded) 3.0f else 2.4f) * (1f - pp * 0.42f)
                    canvas.drawArc(tmpRect, curStart + 2f, curSweep * 0.94f, false, stroke)

                    // Bright tip spark riding the leading edge of the swing
                    val tipRad = Math.toRadians((curStart + curSweep).toDouble())
                    val tipX = ax + cos(tipRad).toFloat() * ar
                    val tipY = ay + sin(tipRad).toFloat() * ar
                    val sparkR = (1f - pp) * (if (isTwoHanded || isLightCavalry) 7.5f else 5.5f)
                    if (sparkR > 1f) {
                        fill.color = Color.argb(cA, 255, 252, 228)
                        canvas.drawCircle(tipX, tipY, sparkR * 0.55f, fill)
                        stroke.color = Color.argb(cA, 255, 255, 255)
                        stroke.strokeWidth = 1.6f
                        canvas.drawLine(tipX - sparkR, tipY, tipX + sparkR, tipY, stroke)
                        canvas.drawLine(tipX, tipY - sparkR, tipX, tipY + sparkR, stroke)
                    }
                }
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
     * Resolves all 115 Bannerlord troops strictly 1-to-1 across every culture, tier, weapon class,
     * and role to their own dedicated hand-painted HD unit sprite.
     */
    private fun resolveBattleUnitSprite(u: BattleUnit): Hd2DTextureBank.PropSprite {
        val id = u.troopId.lowercase()
        // Player hero rides gilded royal warhorse
        if (u.isHero && u.isMounted) return Hd2DTextureBank.PropSprite.UNIT_HERO_LORD

        // 1. Exact strictly 1-to-1 troop-ID mapping for all 115 Bannerlord units
        when (id) {
            // Empire (20/20 unique)
            "emp_recruit" -> return Hd2DTextureBank.PropSprite.UNIT_EMP_RECRUIT
            "emp_vigla_recruit" -> return Hd2DTextureBank.PropSprite.UNIT_EMP_VIGLA
            "emp_equite" -> return Hd2DTextureBank.PropSprite.UNIT_EMP_EQUITE
            "emp_heavy_horseman" -> return Hd2DTextureBank.PropSprite.UNIT_EMP_HEAVY_HORSEMAN
            "emp_cataphract" -> return Hd2DTextureBank.PropSprite.UNIT_EMP_CATAPHRACT
            "emp_elite_cataphract" -> return Hd2DTextureBank.PropSprite.UNIT_EMP_ELITE_CATAPHRACT
            "emp_infantry" -> return Hd2DTextureBank.PropSprite.UNIT_EMP_INFANTRY
            "emp_trained_inf" -> return Hd2DTextureBank.PropSprite.UNIT_EMP_TRAINED_INF
            "emp_vet_infantry" -> return Hd2DTextureBank.PropSprite.UNIT_EMP_VET_INFANTRY
            "emp_legionary" -> return Hd2DTextureBank.PropSprite.UNIT_EMP_LEGIONARY
            "emp_menavliaton" -> return Hd2DTextureBank.PropSprite.UNIT_EMP_MENAVLIATON
            "emp_elite_menavliaton" -> return Hd2DTextureBank.PropSprite.UNIT_EMP_ELITE_MENAVLIATON
            "emp_archer" -> return Hd2DTextureBank.PropSprite.UNIT_EMP_ARCHER
            "emp_trained_archer" -> return Hd2DTextureBank.PropSprite.UNIT_EMP_TRAINED_ARCHER
            "emp_vet_archer" -> return Hd2DTextureBank.PropSprite.UNIT_EMP_VET_ARCHER
            "emp_palatine" -> return Hd2DTextureBank.PropSprite.UNIT_EMP_PALATINE
            "emp_crossbowman" -> return Hd2DTextureBank.PropSprite.UNIT_EMP_CROSSBOWMAN
            "emp_vet_crossbow" -> return Hd2DTextureBank.PropSprite.UNIT_EMP_VET_CROSSBOW
            "emp_sergeant_crossbow" -> return Hd2DTextureBank.PropSprite.UNIT_EMP_CROSSBOW
            "emp_bucellarii" -> return Hd2DTextureBank.PropSprite.UNIT_EMP_BUCELLARII
            // Vlandia (19/19 unique)
            "vla_levy" -> return Hd2DTextureBank.PropSprite.UNIT_VLA_LEVY
            "vla_footman" -> return Hd2DTextureBank.PropSprite.UNIT_VLA_FOOTMAN
            "vla_spearman" -> return Hd2DTextureBank.PropSprite.UNIT_SPEARMAN
            "vla_pikeman" -> return Hd2DTextureBank.PropSprite.UNIT_VLA_PIKEMAN
            "vla_billman" -> return Hd2DTextureBank.PropSprite.UNIT_VLA_BILLMAN
            "vla_voulgier" -> return Hd2DTextureBank.PropSprite.UNIT_VLA_VOULGIER
            "vla_infantry" -> return Hd2DTextureBank.PropSprite.UNIT_INFANTRY
            "vla_swordsman" -> return Hd2DTextureBank.PropSprite.UNIT_VLA_SWORDSMAN
            "vla_sergeant" -> return Hd2DTextureBank.PropSprite.UNIT_VLA_SERGEANT
            "vla_levy_crossbow" -> return Hd2DTextureBank.PropSprite.UNIT_VLA_LEVY_CROSSBOW
            "vla_crossbowman" -> return Hd2DTextureBank.PropSprite.UNIT_VLA_CROSSBOWMAN
            "vla_hardened_crossbow" -> return Hd2DTextureBank.PropSprite.UNIT_VLA_HARDENED_CROSSBOW
            "vla_crossbow" -> return Hd2DTextureBank.PropSprite.UNIT_CROSSBOW
            "vla_squire" -> return Hd2DTextureBank.PropSprite.UNIT_VLA_SQUIRE
            "vla_gallant" -> return Hd2DTextureBank.PropSprite.UNIT_VLA_GALLANT
            "vla_light_cav" -> return Hd2DTextureBank.PropSprite.UNIT_VLA_VANGUARD
            "vla_knight" -> return Hd2DTextureBank.PropSprite.UNIT_CAVALRY
            "vla_champion" -> return Hd2DTextureBank.PropSprite.UNIT_VLA_CHAMPION
            "vla_banner_knight" -> return Hd2DTextureBank.PropSprite.UNIT_VLA_BANNER_KNIGHT
            // Sturgia (17/17 unique)
            "sty_woodsman" -> return Hd2DTextureBank.PropSprite.UNIT_STY_WOODSMAN
            "sty_warrior" -> return Hd2DTextureBank.PropSprite.UNIT_STY_WARRIOR
            "sty_soldier" -> return Hd2DTextureBank.PropSprite.UNIT_STY_SOLDIER
            "sty_varyag_youth" -> return Hd2DTextureBank.PropSprite.UNIT_STY_VARYAG_YOUTH
            "sty_varyag_vet" -> return Hd2DTextureBank.PropSprite.UNIT_STY_VARYAG
            "sty_axeman" -> return Hd2DTextureBank.PropSprite.UNIT_STY_AXEMAN
            "sty_huscarl" -> return Hd2DTextureBank.PropSprite.UNIT_STY_HUSCARL
            "sty_spearman" -> return Hd2DTextureBank.PropSprite.UNIT_STY_SPEARMAN_T4
            "sty_heavy_spearman" -> return Hd2DTextureBank.PropSprite.UNIT_STY_SPEARMAN
            "sty_brigand" -> return Hd2DTextureBank.PropSprite.UNIT_STY_BRIGAND
            "sty_ulfhednar" -> return Hd2DTextureBank.PropSprite.UNIT_STY_ULFHEDNAR
            "sty_berserker" -> return Hd2DTextureBank.PropSprite.UNIT_STY_BERSERKER
            "sty_skirmisher" -> return Hd2DTextureBank.PropSprite.UNIT_STY_SKIRMISHER
            "sty_archer" -> return Hd2DTextureBank.PropSprite.UNIT_STY_ARCHER
            "sty_hunter_archer" -> return Hd2DTextureBank.PropSprite.UNIT_STY_HUNTER_ARCHER
            "sty_druzhinnik" -> return Hd2DTextureBank.PropSprite.UNIT_STY_DRUZHINNIK
            "sty_raider_cav" -> return Hd2DTextureBank.PropSprite.UNIT_STY_DRUZHINNIK_CHAMP
            // Khuzait (17/17 unique)
            "khu_nomad" -> return Hd2DTextureBank.PropSprite.UNIT_KHU_NOMAD
            "khu_tribal_warrior" -> return Hd2DTextureBank.PropSprite.UNIT_KHU_TRIBAL_WARRIOR
            "khu_tribesman" -> return Hd2DTextureBank.PropSprite.UNIT_KHU_TRIBESMAN
            "khu_spearman" -> return Hd2DTextureBank.PropSprite.UNIT_KHU_SPEARMAN
            "khu_darkhan" -> return Hd2DTextureBank.PropSprite.UNIT_KHU_DARKHAN
            "khu_raider" -> return Hd2DTextureBank.PropSprite.UNIT_KHU_RAIDER
            "khu_horseman" -> return Hd2DTextureBank.PropSprite.UNIT_KHU_HORSEMAN
            "khu_heavy_lancer" -> return Hd2DTextureBank.PropSprite.UNIT_KHU_LANCER
            "khu_hunter" -> return Hd2DTextureBank.PropSprite.UNIT_KHU_HUNTER
            "khu_marksman" -> return Hd2DTextureBank.PropSprite.UNIT_KHU_MARKSMAN
            "khu_raider_ha" -> return Hd2DTextureBank.PropSprite.UNIT_KHU_HORSE_ARCHER
            "khu_heavy_ha" -> return Hd2DTextureBank.PropSprite.UNIT_HORSE_ARCHER
            "khu_noble_son" -> return Hd2DTextureBank.PropSprite.UNIT_KHU_NOBLE_SON
            "khu_qangli" -> return Hd2DTextureBank.PropSprite.UNIT_KHU_QANGLI
            "khu_torguud" -> return Hd2DTextureBank.PropSprite.UNIT_KHU_TORGUUD
            "khu_kheshig" -> return Hd2DTextureBank.PropSprite.UNIT_KHU_KHESHIG
            "khu_khan_guard" -> return Hd2DTextureBank.PropSprite.UNIT_KHU_KHAN_GUARD
            // Aserai (20/20 unique)
            "asa_tribesman" -> return Hd2DTextureBank.PropSprite.UNIT_ASA_TRIBESMAN
            "asa_footman" -> return Hd2DTextureBank.PropSprite.UNIT_ASA_FOOTMAN
            "asa_infantry" -> return Hd2DTextureBank.PropSprite.UNIT_ASA_INFANTRY
            "asa_vet_infantry" -> return Hd2DTextureBank.PropSprite.UNIT_ASA_VET_INFANTRY
            "asa_mamluke_soldier" -> return Hd2DTextureBank.PropSprite.UNIT_ASA_MAMLUKE_SOLDIER
            "asa_skirmisher" -> return Hd2DTextureBank.PropSprite.UNIT_ASA_SKIRMISHER
            "asa_veteran_skirmisher" -> return Hd2DTextureBank.PropSprite.UNIT_ASA_VETERAN_SKIRMISHER
            "asa_archer_t3" -> return Hd2DTextureBank.PropSprite.UNIT_ASA_ARCHER_T3
            "asa_archer_t4" -> return Hd2DTextureBank.PropSprite.UNIT_ASA_ARCHER_T4
            "asa_archer" -> return Hd2DTextureBank.PropSprite.UNIT_ASA_ARCHER
            "asa_mamluke_axeman" -> return Hd2DTextureBank.PropSprite.UNIT_ASA_MAMLUKE_AXEMAN
            "asa_mamluke_guard" -> return Hd2DTextureBank.PropSprite.UNIT_ASA_MAMLUKE_GUARD
            "asa_palace_guard" -> return Hd2DTextureBank.PropSprite.UNIT_ASA_PALACE_GUARD
            "asa_mamluke_regular" -> return Hd2DTextureBank.PropSprite.UNIT_ASA_MAMLUKE_REGULAR
            "asa_mamluke" -> return Hd2DTextureBank.PropSprite.UNIT_ASA_MAMLUKE_CAV
            "asa_youth" -> return Hd2DTextureBank.PropSprite.UNIT_ASA_YOUTH
            "asa_tribal_horse" -> return Hd2DTextureBank.PropSprite.UNIT_ASA_TRIBAL_HORSE
            "asa_faris" -> return Hd2DTextureBank.PropSprite.UNIT_ASA_FARIS
            "asa_vet_faris" -> return Hd2DTextureBank.PropSprite.UNIT_ASA_VET_FARIS
            "asa_vanguard_faris" -> return Hd2DTextureBank.PropSprite.UNIT_ASA_VANGUARD_FARIS
            // Battania (18/18 unique)
            "bat_volunteer" -> return Hd2DTextureBank.PropSprite.UNIT_BAT_VOLUNTEER
            "bat_clanwarrior" -> return Hd2DTextureBank.PropSprite.UNIT_BAT_CLANWARRIOR
            "bat_trained_warrior" -> return Hd2DTextureBank.PropSprite.UNIT_BAT_TRAINED_WARRIOR
            "bat_picked_warrior" -> return Hd2DTextureBank.PropSprite.UNIT_BAT_PICKED_WARRIOR
            "bat_oathsworn" -> return Hd2DTextureBank.PropSprite.UNIT_BAT_OATHSWORN
            "bat_skirmisher" -> return Hd2DTextureBank.PropSprite.UNIT_BAT_SKIRMISHER
            "bat_woodrunner" -> return Hd2DTextureBank.PropSprite.UNIT_BAT_WOODRUNNER
            "bat_wildling" -> return Hd2DTextureBank.PropSprite.UNIT_BAT_WILDLING
            "bat_falx" -> return Hd2DTextureBank.PropSprite.UNIT_BAT_FALX
            "bat_vet_falx" -> return Hd2DTextureBank.PropSprite.UNIT_BAT_FALXMAN
            "bat_scout" -> return Hd2DTextureBank.PropSprite.UNIT_BAT_SCOUT
            "bat_highborn_youth" -> return Hd2DTextureBank.PropSprite.UNIT_BAT_HIGHBORN_YOUTH
            "bat_highborn_warrior" -> return Hd2DTextureBank.PropSprite.UNIT_BAT_HIGHBORN_WARRIOR
            "bat_hero" -> return Hd2DTextureBank.PropSprite.UNIT_BAT_HERO
            "bat_fiann" -> return Hd2DTextureBank.PropSprite.UNIT_BAT_FIANN
            "bat_fiann_champion" -> return Hd2DTextureBank.PropSprite.UNIT_BAT_FIANN_CHAMPION
            "bat_raider" -> return Hd2DTextureBank.PropSprite.UNIT_BAT_RAIDER_CAV
            "bat_horseman" -> return Hd2DTextureBank.PropSprite.UNIT_BAT_HORSEMAN
            // Mercenaries & Bandits (22/22 unique)
            "merc_watchman_foot" -> return Hd2DTextureBank.PropSprite.UNIT_MERC_WATCHMAN_FOOT
            "merc_sellsword" -> return Hd2DTextureBank.PropSprite.UNIT_MERC_SELLSWORD
            "merc_watchman" -> return Hd2DTextureBank.PropSprite.UNIT_MERC_WATCHMAN
            "merc_hired_blade" -> return Hd2DTextureBank.PropSprite.UNIT_MERC_HIRED_BLADE
            "merc_crossbow" -> return Hd2DTextureBank.PropSprite.UNIT_MERC_CROSSBOW
            "merc_hired_crossbow" -> return Hd2DTextureBank.PropSprite.UNIT_MERC_HIRED_CROSSBOW
            "merc_maceman" -> return Hd2DTextureBank.PropSprite.UNIT_MERC_MACEMAN
            "merc_hired_pike" -> return Hd2DTextureBank.PropSprite.UNIT_MERC_HIRED_PIKE
            "merc_scout" -> return Hd2DTextureBank.PropSprite.UNIT_MERC_SCOUT
            "merc_armed_trader" -> return Hd2DTextureBank.PropSprite.UNIT_MERC_ARMED_TRADER
            "bandit_looter" -> return Hd2DTextureBank.PropSprite.UNIT_PEASANT_RECRUIT
            "bandit_raider" -> return Hd2DTextureBank.PropSprite.UNIT_BANDIT_RAIDER
            "bandit_forest_bushwhacker" -> return Hd2DTextureBank.PropSprite.UNIT_BANDIT_FOREST_BUSHWHACKER
            "bandit_forest_freebooter" -> return Hd2DTextureBank.PropSprite.UNIT_BANDIT_FOREST_FREEBOOTER
            "bandit_sea_raider" -> return Hd2DTextureBank.PropSprite.UNIT_BANDIT_SEA_RAIDER
            "bandit_sea_warrior" -> return Hd2DTextureBank.PropSprite.UNIT_BANDIT_SEA_WARRIOR
            "bandit_mountain_brigand" -> return Hd2DTextureBank.PropSprite.UNIT_BANDIT_MOUNTAIN_BRIGAND
            "bandit_mountain_highwayman" -> return Hd2DTextureBank.PropSprite.UNIT_BANDIT_MOUNTAIN_HIGHWAYMAN
            "bandit_steppe_raider" -> return Hd2DTextureBank.PropSprite.UNIT_BANDIT_STEPPE_RAIDER
            "bandit_steppe_marauder" -> return Hd2DTextureBank.PropSprite.UNIT_BANDIT_STEPPE_MARAUDER
            "bandit_desert_bedouin" -> return Hd2DTextureBank.PropSprite.UNIT_BANDIT_DESERT_BEDOUIN
            "bandit_desert_harami" -> return Hd2DTextureBank.PropSprite.UNIT_BANDIT_DESERT_HARAMI
            // Settlement Militia (4/4 unique)
            "militia_spearman" -> return Hd2DTextureBank.PropSprite.UNIT_MILITIA_SPEARMAN
            "militia_vet_spearman" -> return Hd2DTextureBank.PropSprite.UNIT_MILITIA_VET_SPEARMAN
            "militia_archer" -> return Hd2DTextureBank.PropSprite.UNIT_MILITIA_ARCHER
            "militia_vet_archer" -> return Hd2DTextureBank.PropSprite.UNIT_MILITIA_VET_ARCHER
            // Minor Clans (10/10 unique)
            "minor_skolder_broda" -> return Hd2DTextureBank.PropSprite.UNIT_MINOR_SKOLDER_BRODA
            "minor_wolfskin" -> return Hd2DTextureBank.PropSprite.UNIT_MINOR_WOLFSKIN
            "minor_ghilman" -> return Hd2DTextureBank.PropSprite.UNIT_MINOR_GHILMAN
            "minor_jawwal_camelry" -> return Hd2DTextureBank.PropSprite.UNIT_MINOR_JAWWAL_CAMELRY
            "minor_karakhergit" -> return Hd2DTextureBank.PropSprite.UNIT_MINOR_KARAKHERGIT
            "minor_lakepike" -> return Hd2DTextureBank.PropSprite.UNIT_MINOR_LAKEPIKE
            "minor_hidden_hand" -> return Hd2DTextureBank.PropSprite.UNIT_MINOR_HIDDEN_HAND
            "minor_triarii" -> return Hd2DTextureBank.PropSprite.UNIT_MINOR_TRIARII
            "minor_forest_outlaw" -> return Hd2DTextureBank.PropSprite.UNIT_MINOR_FOREST_OUTLAW
            "minor_beni_zilal" -> return Hd2DTextureBank.PropSprite.UNIT_MINOR_BENI_ZILAL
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
