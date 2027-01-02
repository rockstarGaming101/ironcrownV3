package com.example.ui.render2d

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Shader
import com.example.R
import com.example.model.BannerSigil
import com.example.ui.screens.HdAssetRegistry
import java.util.concurrent.ConcurrentHashMap

/**
 * Decodes and caches all seamless HD painted 2D terrain/material textures,
 * raw ARGB pixel tiles for fast multi-biome pixel blending, hand-painted
 * unit/prop cutout sprites (with cached faction heraldic cloth recoloring),
 * and crisp HD faction crest / sigil icons.
 */
object Hd2DTextureBank {

    enum class SurfaceTex(val resId: Int) {
        MEADOW(R.drawable.img_tex_meadow_grass),
        DIRT(R.drawable.img_tex_dirt_earth),
        ROCK(R.drawable.img_tex_cliff_rock),
        STONE(R.drawable.img_tex_castle_stone),
        ROOF(R.drawable.img_tex_roof_shingles),
        DESERT(R.drawable.img_tex_desert_sand),
        SNOW(R.drawable.img_tex_snow_tundra),
        STEPPE(R.drawable.img_tex_steppe_grass),
        WATER(R.drawable.img_tex_ocean_water),
        ARENA(R.drawable.img_tex_arena_sand)
    }

    enum class PropSprite(val resId: Int, val maxDim: Int) {
        TOWN_CITADEL(R.drawable.img_prop_town_citadel, 640),
        CASTLE_KEEP(R.drawable.img_prop_castle_keep, 580),
        VILLAGE_HAMLET(R.drawable.img_prop_village_hamlet, 560),
        OAK_TREE(R.drawable.img_prop_oak_tree, 520),
        PINE_TREE(R.drawable.img_prop_pine_tree, 520),
        MOUNTAIN_RANGE(R.drawable.img_prop_mountain_range, 640),
        BOULDER_CLUSTER(R.drawable.img_prop_boulder_cluster, 512),
        SIEGE_RAM(R.drawable.img_siege_ram, 480),
        SIEGE_TOWER(R.drawable.img_siege_tower, 480),
        // Core / Vlandian & universal unit sprites
        UNIT_CAVALRY(R.drawable.img_unit_cavalry, 500),
        UNIT_INFANTRY(R.drawable.img_unit_infantry, 440),
        UNIT_ARCHER(R.drawable.img_unit_archer, 440),
        UNIT_SPEARMAN(R.drawable.img_unit_spearman, 460),
        UNIT_TWO_HANDED(R.drawable.img_unit_twohanded, 440),
        UNIT_CROSSBOW(R.drawable.img_unit_crossbow, 440),
        UNIT_HORSE_ARCHER(R.drawable.img_unit_horse_archer, 490),
        UNIT_HERO_LORD(R.drawable.img_unit_hero_lord, 520),
        UNIT_VLA_PIKEMAN(R.drawable.img_unit_vla_pikeman, 460),
        UNIT_VLA_SERGEANT(R.drawable.img_unit_vla_sergeant, 430),
        UNIT_VLA_VOULGIER(R.drawable.img_unit_vla_voulgier, 440),
        UNIT_VLA_BILLMAN(R.drawable.img_unit_vla_billman, 440),
        UNIT_VLA_VANGUARD(R.drawable.img_unit_vla_vanguard, 480),
        UNIT_VLA_BANNER_KNIGHT(R.drawable.img_unit_vla_banner_knight, 510),
        UNIT_PEASANT_RECRUIT(R.drawable.img_unit_peasant_recruit, 420),
        UNIT_MERC_SELLSWORD(R.drawable.img_unit_merc_sellsword, 430),
        UNIT_BANDIT_RAIDER(R.drawable.img_unit_bandit_raider, 430),
        // Calradian Empire
        UNIT_EMP_RECRUIT(R.drawable.img_unit_emp_recruit, 420),
        UNIT_EMP_VIGLA(R.drawable.img_unit_emp_vigla, 430),
        UNIT_EMP_EQUITE(R.drawable.img_unit_emp_equite, 480),
        UNIT_EMP_CATAPHRACT(R.drawable.img_unit_emp_cataphract, 510),
        UNIT_EMP_LEGIONARY(R.drawable.img_unit_emp_legionary, 440),
        UNIT_EMP_MENAVLIATON(R.drawable.img_unit_emp_menavliaton, 460),
        UNIT_EMP_PALATINE(R.drawable.img_unit_emp_palatine, 440),
        UNIT_EMP_CROSSBOW(R.drawable.img_unit_emp_crossbow, 430),
        UNIT_EMP_BUCELLARII(R.drawable.img_unit_emp_bucellarii, 490),
        // Sturgia
        UNIT_STY_DRUZHINNIK(R.drawable.img_unit_sty_druzhinnik, 500),
        UNIT_STY_HUSCARL(R.drawable.img_unit_sty_huscarl, 440),
        UNIT_STY_VARYAG(R.drawable.img_unit_sty_varyag, 430),
        UNIT_STY_SPEARMAN(R.drawable.img_unit_sty_spearman, 460),
        UNIT_STY_BERSERKER(R.drawable.img_unit_sty_berserker, 440),
        UNIT_STY_SKIRMISHER(R.drawable.img_unit_sty_skirmisher, 430),
        UNIT_STY_ARCHER(R.drawable.img_unit_sty_archer, 430),
        // Khuzait Khanate
        UNIT_KHU_NOMAD(R.drawable.img_unit_khu_nomad, 420),
        UNIT_KHU_LANCER(R.drawable.img_unit_khu_lancer, 500),
        UNIT_KHU_DARKHAN(R.drawable.img_unit_khu_darkhan, 460),
        UNIT_KHU_MARKSMAN(R.drawable.img_unit_khu_marksman, 430),
        UNIT_KHU_KHAN_GUARD(R.drawable.img_unit_khu_khan_guard, 500),
        // Aserai Sultanate
        UNIT_ASA_TRIBESMAN(R.drawable.img_unit_asa_tribesman, 420),
        UNIT_ASA_FARIS(R.drawable.img_unit_asa_faris, 500),
        UNIT_ASA_MAMLUKE_CAV(R.drawable.img_unit_asa_mamluke_cav, 500),
        UNIT_ASA_INFANTRY(R.drawable.img_unit_asa_infantry, 440),
        UNIT_ASA_SKIRMISHER(R.drawable.img_unit_asa_skirmisher, 430),
        UNIT_ASA_PALACE_GUARD(R.drawable.img_unit_asa_palace_guard, 460),
        UNIT_ASA_ARCHER(R.drawable.img_unit_asa_archer, 440),
        // Battanian Highlands
        UNIT_BAT_FIANN(R.drawable.img_unit_bat_fiann, 440),
        UNIT_BAT_FALXMAN(R.drawable.img_unit_bat_falxman, 440),
        UNIT_BAT_OATHSWORN(R.drawable.img_unit_bat_oathsworn, 460),
        UNIT_BAT_WILDLING(R.drawable.img_unit_bat_wildling, 430),
        UNIT_BAT_RAIDER_CAV(R.drawable.img_unit_bat_raider_cav, 490),
        // Additional tier-specific cultural sprites (roster expanded to 74)
        UNIT_BAT_VOLUNTEER(R.drawable.img_unit_bat_volunteer, 420),
        UNIT_BAT_SCOUT(R.drawable.img_unit_bat_scout, 430),
        UNIT_BAT_CLANWARRIOR(R.drawable.img_unit_bat_clanwarrior, 430),
        UNIT_BAT_HORSEMAN(R.drawable.img_unit_bat_horseman, 490),
        UNIT_MERC_WATCHMAN(R.drawable.img_unit_merc_watchman, 490),
        UNIT_VLA_LEVY(R.drawable.img_unit_vla_levy, 420),
        UNIT_VLA_LEVY_CROSSBOW(R.drawable.img_unit_vla_levy_crossbow, 430),
        UNIT_VLA_SQUIRE(R.drawable.img_unit_vla_squire, 485),
        UNIT_VLA_CHAMPION(R.drawable.img_unit_vla_champion, 505),
        UNIT_EMP_INFANTRY(R.drawable.img_unit_emp_infantry, 430),
        UNIT_EMP_TRAINED_INF(R.drawable.img_unit_emp_trained_inf, 440),
        UNIT_EMP_ELITE_MENAVLIATON(R.drawable.img_unit_emp_elite_menavliaton, 460),
        UNIT_EMP_ARCHER(R.drawable.img_unit_emp_archer, 430),
        UNIT_EMP_HEAVY_HORSEMAN(R.drawable.img_unit_emp_heavy_horseman, 490),
        UNIT_EMP_ELITE_CATAPHRACT(R.drawable.img_unit_emp_elite_cataphract, 510),
        UNIT_STY_WOODSMAN(R.drawable.img_unit_sty_woodsman, 420),
        UNIT_STY_ULFHEDNAR(R.drawable.img_unit_sty_ulfhednar, 445),
        UNIT_STY_DRUZHINNIK_CHAMP(R.drawable.img_unit_sty_druzhinnik_champ, 510),
        UNIT_KHU_RAIDER(R.drawable.img_unit_khu_raider, 490),
        UNIT_KHU_SPEARMAN(R.drawable.img_unit_khu_spearman, 455),
        UNIT_KHU_HORSE_ARCHER(R.drawable.img_unit_khu_horse_archer, 495),
        UNIT_ASA_MAMLUKE_REGULAR(R.drawable.img_unit_asa_mamluke_regular, 495),
        UNIT_ASA_MAMLUKE_AXEMAN(R.drawable.img_unit_asa_mamluke_axeman, 445),
        UNIT_ASA_VANGUARD_FARIS(R.drawable.img_unit_asa_vanguard_faris, 510),
        // Final 44 unique troop sprites — completing 115/115 strictly 1-to-1 Bannerlord roster
        UNIT_BAT_HIGHBORN_YOUTH(R.drawable.img_unit_bat_highborn_youth, 420),
        UNIT_BAT_HIGHBORN_WARRIOR(R.drawable.img_unit_bat_highborn_warrior, 430),
        UNIT_BAT_HERO(R.drawable.img_unit_bat_hero, 440),
        UNIT_BAT_FIANN_CHAMPION(R.drawable.img_unit_bat_fiann_champion, 455),
        UNIT_BAT_TRAINED_WARRIOR(R.drawable.img_unit_bat_trained_warrior, 430),
        UNIT_BAT_PICKED_WARRIOR(R.drawable.img_unit_bat_picked_warrior, 445),
        UNIT_BAT_SKIRMISHER(R.drawable.img_unit_bat_skirmisher, 425),
        UNIT_BAT_WOODRUNNER(R.drawable.img_unit_bat_woodrunner, 435),
        UNIT_BAT_FALX(R.drawable.img_unit_bat_falx, 440),
        UNIT_ASA_YOUTH(R.drawable.img_unit_asa_youth, 480),
        UNIT_ASA_TRIBAL_HORSE(R.drawable.img_unit_asa_tribal_horse, 485),
        UNIT_ASA_VET_FARIS(R.drawable.img_unit_asa_vet_faris, 505),
        UNIT_ASA_ARCHER_T3(R.drawable.img_unit_asa_archer_t3, 430),
        UNIT_ASA_ARCHER_T4(R.drawable.img_unit_asa_archer_t4, 435),
        UNIT_ASA_MAMLUKE_SOLDIER(R.drawable.img_unit_asa_mamluke_soldier, 425),
        UNIT_ASA_FOOTMAN(R.drawable.img_unit_asa_footman, 425),
        UNIT_ASA_VET_INFANTRY(R.drawable.img_unit_asa_vet_infantry, 445),
        UNIT_ASA_VETERAN_SKIRMISHER(R.drawable.img_unit_asa_veteran_skirmisher, 435),
        UNIT_ASA_MAMLUKE_GUARD(R.drawable.img_unit_asa_mamluke_guard, 445),
        UNIT_STY_WARRIOR(R.drawable.img_unit_sty_warrior, 425),
        UNIT_STY_SOLDIER(R.drawable.img_unit_sty_soldier, 435),
        UNIT_STY_VARYAG_YOUTH(R.drawable.img_unit_sty_varyag_youth, 435),
        UNIT_STY_HUNTER_ARCHER(R.drawable.img_unit_sty_hunter_archer, 435),
        UNIT_STY_AXEMAN(R.drawable.img_unit_sty_axeman, 445),
        UNIT_STY_SPEARMAN_T4(R.drawable.img_unit_sty_spearman_t4, 450),
        UNIT_STY_BRIGAND(R.drawable.img_unit_sty_brigand, 440),
        UNIT_VLA_CROSSBOWMAN(R.drawable.img_unit_vla_crossbowman, 430),
        UNIT_VLA_HARDENED_CROSSBOW(R.drawable.img_unit_vla_hardened_crossbow, 440),
        UNIT_VLA_FOOTMAN(R.drawable.img_unit_vla_footman, 430),
        UNIT_VLA_SWORDSMAN(R.drawable.img_unit_vla_swordsman, 440),
        UNIT_VLA_GALLANT(R.drawable.img_unit_vla_gallant, 490),
        UNIT_EMP_CROSSBOWMAN(R.drawable.img_unit_emp_crossbowman, 430),
        UNIT_EMP_VET_CROSSBOW(R.drawable.img_unit_emp_vet_crossbow, 440),
        UNIT_EMP_TRAINED_ARCHER(R.drawable.img_unit_emp_trained_archer, 435),
        UNIT_EMP_VET_INFANTRY(R.drawable.img_unit_emp_vet_infantry, 440),
        UNIT_EMP_VET_ARCHER(R.drawable.img_unit_emp_vet_archer, 440),
        UNIT_KHU_NOBLE_SON(R.drawable.img_unit_khu_noble_son, 480),
        UNIT_KHU_QANGLI(R.drawable.img_unit_khu_qangli, 490),
        UNIT_KHU_TRIBAL_WARRIOR(R.drawable.img_unit_khu_tribal_warrior, 425),
        UNIT_KHU_TRIBESMAN(R.drawable.img_unit_khu_tribesman, 425),
        UNIT_KHU_HUNTER(R.drawable.img_unit_khu_hunter, 425),
        UNIT_KHU_TORGUUD(R.drawable.img_unit_khu_torguud, 495),
        UNIT_KHU_HORSEMAN(R.drawable.img_unit_khu_horseman, 495),
        UNIT_KHU_KHESHIG(R.drawable.img_unit_khu_kheshig, 505),
        // Regional Bandits (10)
        UNIT_BANDIT_FOREST_BUSHWHACKER(R.drawable.img_unit_bandit_forest_bushwhacker, 435),
        UNIT_BANDIT_FOREST_FREEBOOTER(R.drawable.img_unit_bandit_forest_freebooter, 445),
        UNIT_BANDIT_SEA_RAIDER(R.drawable.img_unit_bandit_sea_raider, 440),
        UNIT_BANDIT_SEA_WARRIOR(R.drawable.img_unit_bandit_sea_warrior, 450),
        UNIT_BANDIT_MOUNTAIN_BRIGAND(R.drawable.img_unit_bandit_mountain_brigand, 435),
        UNIT_BANDIT_MOUNTAIN_HIGHWAYMAN(R.drawable.img_unit_bandit_mountain_highwayman, 490),
        UNIT_BANDIT_STEPPE_RAIDER(R.drawable.img_unit_bandit_steppe_raider, 485),
        UNIT_BANDIT_STEPPE_MARAUDER(R.drawable.img_unit_bandit_steppe_marauder, 495),
        UNIT_BANDIT_DESERT_BEDOUIN(R.drawable.img_unit_bandit_desert_bedouin, 485),
        UNIT_BANDIT_DESERT_HARAMI(R.drawable.img_unit_bandit_desert_harami, 505),
        // Expanded Tavern Mercenaries (8)
        UNIT_MERC_WATCHMAN_FOOT(R.drawable.img_unit_merc_watchman_foot, 435),
        UNIT_MERC_HIRED_BLADE(R.drawable.img_unit_merc_hired_blade, 455),
        UNIT_MERC_CROSSBOW(R.drawable.img_unit_merc_crossbow, 440),
        UNIT_MERC_HIRED_CROSSBOW(R.drawable.img_unit_merc_hired_crossbow, 450),
        UNIT_MERC_MACEMAN(R.drawable.img_unit_merc_maceman, 445),
        UNIT_MERC_HIRED_PIKE(R.drawable.img_unit_merc_hired_pike, 455),
        UNIT_MERC_SCOUT(R.drawable.img_unit_merc_scout, 490),
        UNIT_MERC_ARMED_TRADER(R.drawable.img_unit_merc_armed_trader, 490),
        // Settlement Militia (4)
        UNIT_MILITIA_SPEARMAN(R.drawable.img_unit_militia_spearman, 435),
        UNIT_MILITIA_VET_SPEARMAN(R.drawable.img_unit_militia_vet_spearman, 445),
        UNIT_MILITIA_ARCHER(R.drawable.img_unit_militia_archer, 435),
        UNIT_MILITIA_VET_ARCHER(R.drawable.img_unit_militia_vet_archer, 445),
        // Minor Clans (10)
        UNIT_MINOR_SKOLDER_BRODA(R.drawable.img_unit_minor_skolder_broda, 450),
        UNIT_MINOR_WOLFSKIN(R.drawable.img_unit_minor_wolfskin, 450),
        UNIT_MINOR_GHILMAN(R.drawable.img_unit_minor_ghilman, 505),
        UNIT_MINOR_JAWWAL_CAMELRY(R.drawable.img_unit_minor_jawwal_camelry, 500),
        UNIT_MINOR_KARAKHERGIT(R.drawable.img_unit_minor_karakhergit, 495),
        UNIT_MINOR_LAKEPIKE(R.drawable.img_unit_minor_lakepike, 445),
        UNIT_MINOR_HIDDEN_HAND(R.drawable.img_unit_minor_hidden_hand, 440),
        UNIT_MINOR_TRIARII(R.drawable.img_unit_minor_triarii, 455),
        UNIT_MINOR_FOREST_OUTLAW(R.drawable.img_unit_minor_forest_outlaw, 450),
        UNIT_MINOR_BENI_ZILAL(R.drawable.img_unit_minor_beni_zilal, 505)
    }

    const val TILE_SIZE = 512

    private val lock = Any()
    private val bitmapCache = ConcurrentHashMap<SurfaceTex, Bitmap>()
    private val pixelCache = ConcurrentHashMap<SurfaceTex, IntArray>()
    private val shaderCache = ConcurrentHashMap<SurfaceTex, BitmapShader>()
    private val propSpriteCache = ConcurrentHashMap<PropSprite, Bitmap>()
    private val recoloredUnitCache = ConcurrentHashMap<Long, Bitmap>()
    private val crestCache = ConcurrentHashMap<String, Bitmap>()
    private val sigilCache = ConcurrentHashMap<BannerSigil, Bitmap>()

    @Volatile
    private var prewarmed = false

    fun prewarm(context: Context) {
        if (prewarmed) return
        val appCtx = context.applicationContext
        synchronized(lock) {
            if (prewarmed) return
            SurfaceTex.entries.forEach { tex ->
                decodeAndCacheLocked(appCtx, tex)
            }
            // Prewarm world/siege props only; cultural unit sprites decode lazily on demand
            PropSprite.entries.filterNot { it.name.startsWith("UNIT_") }.forEach { prop ->
                decodePropSpriteLocked(appCtx, prop)
            }
            prewarmed = true
        }
    }

    private fun decodePropSpriteLocked(context: Context, prop: PropSprite): Bitmap? {
        propSpriteCache[prop]?.let { if (!it.isRecycled) return it }
        val opts = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inScaled = false
        }
        val raw = BitmapFactory.decodeResource(context.resources, prop.resId, opts) ?: return null
        val maxSide = maxOf(raw.width, raw.height).coerceAtLeast(1)
        val bmp = if (maxSide > prop.maxDim) {
            val scale = prop.maxDim.toFloat() / maxSide
            val nw = (raw.width * scale).toInt().coerceAtLeast(1)
            val nh = (raw.height * scale).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(raw, nw, nh, true).also {
                if (it !== raw) raw.recycle()
            }
        } else {
            raw
        }
        propSpriteCache[prop] = bmp
        return bmp
    }

    fun getPropSprite(context: Context, prop: PropSprite): Bitmap? {
        propSpriteCache[prop]?.let { if (!it.isRecycled) return it }
        synchronized(lock) {
            return decodePropSpriteLocked(context.applicationContext, prop)
        }
    }

    /**
     * Returns a cached hand-painted unit sprite whose neutral ivory-cream cloth
     * (caparison barding, surcoat tabard, hood) is softly multiplied by the
     * faction's heraldic banner color while leaving brushed steel, bay horse coat,
     * leather, gold trim, skin, and crisp ink outlines 100% intact.
     */
    fun getFactionUnitSprite(context: Context, prop: PropSprite, factionRgb: Int): Bitmap? {
        val cleanRgb = factionRgb and 0xFFFFFF
        val key = (prop.ordinal.toLong() shl 24) or cleanRgb.toLong()
        recoloredUnitCache[key]?.let { if (!it.isRecycled) return it }
        val base = getPropSprite(context, prop) ?: return null
        synchronized(lock) {
            recoloredUnitCache[key]?.let { if (!it.isRecycled) return it }
            // Keep cache bounded comfortably on low-memory devices
            if (recoloredUnitCache.size > 280) {
                recoloredUnitCache.clear()
            }
            val w = base.width
            val h = base.height
            val pixels = IntArray(w * h)
            base.getPixels(pixels, 0, w, 0, 0, w, h)

            val fr = ((cleanRgb ushr 16) and 0xFF) / 255f
            val fg = ((cleanRgb ushr 8) and 0xFF) / 255f
            val fb = (cleanRgb and 0xFF) / 255f
            // Slightly lift dark faction colors so cloth folds remain rich & readable
            val liftR = (fr * 0.86f + 0.14f).coerceIn(0f, 1f)
            val liftG = (fg * 0.86f + 0.14f).coerceIn(0f, 1f)
            val liftB = (fb * 0.86f + 0.14f).coerceIn(0f, 1f)

            val isMountedSprite = prop == PropSprite.UNIT_CAVALRY ||
                prop == PropSprite.UNIT_HERO_LORD ||
                prop == PropSprite.UNIT_HORSE_ARCHER ||
                prop == PropSprite.UNIT_EMP_EQUITE ||
                prop == PropSprite.UNIT_EMP_HEAVY_HORSEMAN ||
                prop == PropSprite.UNIT_EMP_CATAPHRACT ||
                prop == PropSprite.UNIT_EMP_ELITE_CATAPHRACT ||
                prop == PropSprite.UNIT_EMP_BUCELLARII ||
                prop == PropSprite.UNIT_VLA_SQUIRE ||
                prop == PropSprite.UNIT_VLA_GALLANT ||
                prop == PropSprite.UNIT_VLA_VANGUARD ||
                prop == PropSprite.UNIT_VLA_CHAMPION ||
                prop == PropSprite.UNIT_VLA_BANNER_KNIGHT ||
                prop == PropSprite.UNIT_STY_DRUZHINNIK ||
                prop == PropSprite.UNIT_STY_DRUZHINNIK_CHAMP ||
                prop == PropSprite.UNIT_KHU_RAIDER ||
                prop == PropSprite.UNIT_KHU_HORSEMAN ||
                prop == PropSprite.UNIT_KHU_LANCER ||
                prop == PropSprite.UNIT_KHU_NOBLE_SON ||
                prop == PropSprite.UNIT_KHU_QANGLI ||
                prop == PropSprite.UNIT_KHU_TORGUUD ||
                prop == PropSprite.UNIT_KHU_KHESHIG ||
                prop == PropSprite.UNIT_KHU_HORSE_ARCHER ||
                prop == PropSprite.UNIT_KHU_KHAN_GUARD ||
                prop == PropSprite.UNIT_ASA_YOUTH ||
                prop == PropSprite.UNIT_ASA_TRIBAL_HORSE ||
                prop == PropSprite.UNIT_ASA_MAMLUKE_REGULAR ||
                prop == PropSprite.UNIT_ASA_FARIS ||
                prop == PropSprite.UNIT_ASA_VET_FARIS ||
                prop == PropSprite.UNIT_ASA_VANGUARD_FARIS ||
                prop == PropSprite.UNIT_ASA_MAMLUKE_CAV ||
                prop == PropSprite.UNIT_BAT_RAIDER_CAV ||
                prop == PropSprite.UNIT_BAT_HORSEMAN ||
                prop == PropSprite.UNIT_MERC_WATCHMAN ||
                prop == PropSprite.UNIT_BANDIT_MOUNTAIN_HIGHWAYMAN ||
                prop == PropSprite.UNIT_BANDIT_STEPPE_RAIDER ||
                prop == PropSprite.UNIT_BANDIT_STEPPE_MARAUDER ||
                prop == PropSprite.UNIT_BANDIT_DESERT_BEDOUIN ||
                prop == PropSprite.UNIT_BANDIT_DESERT_HARAMI ||
                prop == PropSprite.UNIT_MERC_SCOUT ||
                prop == PropSprite.UNIT_MERC_ARMED_TRADER ||
                prop == PropSprite.UNIT_MINOR_GHILMAN ||
                prop == PropSprite.UNIT_MINOR_JAWWAL_CAMELRY ||
                prop == PropSprite.UNIT_MINOR_KARAKHERGIT ||
                prop == PropSprite.UNIT_MINOR_BENI_ZILAL
            val isUnitSprite = prop.name.startsWith("UNIT_")

            for (i in pixels.indices) {
                val p = pixels[i]
                val a = (p ushr 24) and 0xFF
                if (a < 24) continue
                val r = (p ushr 16) and 0xFF
                val g = (p ushr 8) and 0xFF
                val b = p and 0xFF
                val lum = (r * 3 + g * 6 + b) / 10
                val rb = r - b
                val gb = g - b
                val rg = r - g

                // Match neutral warm ivory-cream linen cloth folds only (excludes cool steel, bay horse, leather, skin, gold)
                val isCreamCloth = if (!isUnitSprite) {
                    false
                } else if (isMountedSprite) {
                    lum in 126..244 && rb in 14..74 && gb in 9..62 && rg in -3..26
                } else {
                    lum in 120..242 && rb in 10..68 && gb in 6..56 && rg in -3..24
                }
                if (isCreamCloth) {
                    // Smooth blend strength strongest on mid-ivory cloth
                    val satWeight = (1f - kotlin.math.abs(rb - 30f) / 42f).coerceIn(0.35f, 1f)
                    val strength = 0.78f * satWeight
                    val nr = (r * (1f - strength) + (r * liftR * 1.12f) * strength).toInt().coerceIn(0, 255)
                    val ng = (g * (1f - strength) + (g * liftG * 1.12f) * strength).toInt().coerceIn(0, 255)
                    val nb = (b * (1f - strength) + (b * liftB * 1.12f) * strength).toInt().coerceIn(0, 255)
                    pixels[i] = (a shl 24) or (nr shl 16) or (ng shl 8) or nb
                }
            }
            val tinted = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
            recoloredUnitCache[key] = tinted
            return tinted
        }
    }

    private fun decodeAndCacheLocked(context: Context, tex: SurfaceTex): Bitmap {
        bitmapCache[tex]?.let { return it }
        val opts = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inSampleSize = 2
            inScaled = false
        }
        val raw = BitmapFactory.decodeResource(context.resources, tex.resId, opts)
        val scaled = if (raw != null) {
            val out = if (raw.width != TILE_SIZE || raw.height != TILE_SIZE) {
                Bitmap.createScaledBitmap(raw, TILE_SIZE, TILE_SIZE, true).also {
                    if (it !== raw) raw.recycle()
                }
            } else {
                raw
            }
            out
        } else {
            Bitmap.createBitmap(TILE_SIZE, TILE_SIZE, Bitmap.Config.ARGB_8888)
        }
        bitmapCache[tex] = scaled
        shaderCache[tex] = BitmapShader(scaled, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        val pixels = IntArray(TILE_SIZE * TILE_SIZE)
        scaled.getPixels(pixels, 0, TILE_SIZE, 0, 0, TILE_SIZE, TILE_SIZE)
        pixelCache[tex] = pixels
        return scaled
    }

    fun getBitmap(context: Context, tex: SurfaceTex): Bitmap {
        bitmapCache[tex]?.let { return it }
        synchronized(lock) {
            return decodeAndCacheLocked(context.applicationContext, tex)
        }
    }

    fun getPixels(context: Context, tex: SurfaceTex): IntArray {
        pixelCache[tex]?.let { return it }
        synchronized(lock) {
            decodeAndCacheLocked(context.applicationContext, tex)
            return pixelCache[tex]!!
        }
    }

    fun getShader(context: Context, tex: SurfaceTex): BitmapShader {
        shaderCache[tex]?.let { return it }
        synchronized(lock) {
            decodeAndCacheLocked(context.applicationContext, tex)
            return shaderCache[tex]!!
        }
    }

    fun getFactionCrestBitmap(context: Context, factionId: String?): Bitmap? {
        val key = factionId ?: return null
        crestCache[key]?.let { return it }
        val resId = HdAssetRegistry.factionShieldResOrNull(factionId) ?: return null
        synchronized(lock) {
            crestCache[key]?.let { return it }
            val opts = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inScaled = false
            }
            val raw = BitmapFactory.decodeResource(context.resources, resId, opts) ?: return null
            val target = 192
            val bmp = if (raw.width > target || raw.height > target) {
                Bitmap.createScaledBitmap(raw, target, target, true).also {
                    if (it !== raw) raw.recycle()
                }
            } else {
                raw
            }
            crestCache[key] = bmp
            return bmp
        }
    }

    fun getSigilBitmap(context: Context, sigil: BannerSigil): Bitmap? {
        sigilCache[sigil]?.let { return it }
        val resId = HdAssetRegistry.sigilRes(sigil)
        synchronized(lock) {
            sigilCache[sigil]?.let { return it }
            val opts = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inScaled = false
            }
            val raw = BitmapFactory.decodeResource(context.resources, resId, opts) ?: return null
            val target = 160
            val bmp = if (raw.width > target || raw.height > target) {
                Bitmap.createScaledBitmap(raw, target, target, true).also {
                    if (it !== raw) raw.recycle()
                }
            } else {
                raw
            }
            sigilCache[sigil] = bmp
            return bmp
        }
    }
}
