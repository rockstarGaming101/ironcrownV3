package com.example.ui.render3d

import com.example.model.BattleState
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Maintains persistent battlefield visual state across an entire battle:
 *  - Persistent death start times so fallen soldiers play their death animation
 *    immediately from t=0 and then remain on the battlefield.
 *  - Persistent stuck arrows planted into the ground where volleys land.
 * Ground blood/mud/scorch decals and unit weathering stains are intentionally disabled.
 */
class BattlefieldPersistence {

    companion object {
        const val MAX_STUCK_ARROWS = 300
        const val MAX_PERSISTENT_CORPSES = 144
    }

    class StuckArrow(
        var x: Float = 0f,
        var y: Float = 0f,
        var z: Float = 0f,
        var yawRad: Float = 0f,
        var pitchRad: Float = 0f,
        var kind: Int = 0 // 0 = arrow, 1 = crossbow bolt, 2 = javelin
    )

    private class ActiveProjRecord(
        var x: Float = 0f,
        var y: Float = 0f,
        var zHeight: Float = 0f,
        var vx: Float = 0f,
        var vy: Float = 0f,
        var vz: Float = 0f,
        var life: Float = 0f,
        var kind: Int = 0,
        var seenFrame: Int = 0
    )

    // Kept as 0 so ground blood/mud/scorch decals stay permanently disabled.
    val scarTexId: Int = 0

    private var currentKey = ""
    private var lastElapsedSec = -1f
    private var trackFrame = 0
    private var arenaW = 2400f
    private var arenaH = 1500f

    // Death tracking: preserves exact timeSec when each unit died, plus insertion order for capping
    private val deathStartSecMap = HashMap<String, Float>(160)
    private val deadOrder = ArrayList<String>(160)
    private val corpseRenderSet = HashSet<String>(160)

    // Projectile tracking -> persistent stuck arrows
    private val trackedProjs = HashMap<String, ActiveProjRecord>(128)
    private val staleProjIds = ArrayList<String>(64)
    val stuckArrows = ArrayList<StuckArrow>(MAX_STUCK_ARROWS)
    private var stuckArrowWriteIdx = 0

    fun resetGl() {
        // No GPU scar texture is allocated anymore.
    }

    fun releaseGl() {
        // No GPU scar texture is allocated anymore.
    }

    fun ensureResetForBattle(battle: BattleState) {
        val key = "${battle.battleType.name}_${battle.biome.name}_${battle.terrainSeed}_${battle.enemyName}_${battle.arenaWidth.toInt()}_${battle.arenaHeight.toInt()}"
        val restarted = battle.elapsedSeconds < lastElapsedSec - 0.5f
        if (key != currentKey || restarted) {
            currentKey = key
            arenaW = battle.arenaWidth.coerceAtLeast(100f)
            arenaH = battle.arenaHeight.coerceAtLeast(100f)
            deathStartSecMap.clear()
            deadOrder.clear()
            corpseRenderSet.clear()
            trackedProjs.clear()
            stuckArrows.clear()
            stuckArrowWriteIdx = 0
        }
        lastElapsedSec = battle.elapsedSeconds
    }

    fun update(battle: BattleState, timeSec: Float) {
        ensureResetForBattle(battle)
        trackFrame++

        // 1) Units: record death timestamps so fallen soldiers play their death animation from t=0
        for (i in battle.units.indices) {
            val u = battle.units[i]
            if (!u.alive && !deathStartSecMap.containsKey(u.id)) {
                deathStartSecMap[u.id] = timeSec
                deadOrder.add(u.id)
                rebuildCorpseRenderSet()
            }
        }

        // 2) Track projectiles so fallen arrows, bolts & javelins remain planted accurately in the earth
        for (p in battle.projectiles) {
            val rec = trackedProjs.getOrPut(p.id) { ActiveProjRecord() }
            rec.x = p.x
            rec.y = p.y
            rec.zHeight = p.zHeight
            rec.vx = p.vx
            rec.vy = p.vy
            rec.vz = p.vz
            rec.life = p.lifeRemaining
            rec.kind = when {
                p.isJavelin -> 2
                p.isCrossbowBolt -> 1
                else -> 0
            }
            rec.seenFrame = trackFrame
        }
        staleProjIds.clear()
        for ((id, rec) in trackedProjs) {
            if (rec.seenFrame != trackFrame) staleProjIds.add(id)
        }
        for (id in staleProjIds) {
            val rec = trackedProjs.remove(id) ?: continue
            // Only plant projectiles that finished near the earth/targets (skip out-of-bounds/mid-sky expirations)
            if (rec.zHeight < 52f && rec.x > 25f && rec.x < arenaW - 25f && rec.y > 25f && rec.y < arenaH - 25f) {
                val gy = WorldMath.battleTerrainHeight(battle.battleType, rec.x, rec.y, arenaW, arenaH, battle.biome, battle.terrainSeed)
                val yaw = -atan2(rec.vy, rec.vx)
                val horiz = hypot(rec.vx, rec.vy).coerceAtLeast(1f)
                val pitch = atan2(rec.vz * 0.55f, horiz).coerceIn(-1.05f, -0.32f)
                val sa = if (stuckArrows.size < MAX_STUCK_ARROWS) {
                    StuckArrow().also { stuckArrows.add(it) }
                } else {
                    stuckArrows[stuckArrowWriteIdx].also {
                        stuckArrowWriteIdx = (stuckArrowWriteIdx + 1) % MAX_STUCK_ARROWS
                    }
                }
                val embedLift = when (rec.kind) {
                    2 -> 1.85f // Tall javelin shaft angled cleanly out of turf
                    1 -> 0.95f // Heavy short bolt embedded deep
                    else -> 1.25f // Feathered arrow shaft
                }
                sa.x = rec.x
                sa.y = gy + embedLift
                sa.z = rec.y
                sa.yawRad = yaw
                sa.pitchRad = pitch
                sa.kind = rec.kind
            }
        }
    }

    private fun rebuildCorpseRenderSet() {
        corpseRenderSet.clear()
        val start = (deadOrder.size - MAX_PERSISTENT_CORPSES).coerceAtLeast(0)
        for (i in start until deadOrder.size) {
            corpseRenderSet.add(deadOrder[i])
        }
    }

    fun shouldRenderCorpse(unitId: String): Boolean = corpseRenderSet.contains(unitId)

    fun deathElapsedSec(unitId: String, timeSec: Float): Float {
        val start = deathStartSecMap[unitId] ?: return 1.5f
        return (timeSec - start).coerceIn(0f, 3.0f)
    }

    fun mudOf(unitId: String): Float = 0f

    fun bloodOf(unitId: String): Float = 0f
}
