package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import com.example.R
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

enum class MusicMode {
    NONE,
    TITLE,
    CAMPAIGN,
    SETTLEMENT,
    BATTLE
}

/**
 * Overhauled 44.1 kHz stereo medieval audio engine:
 * - Dual-deck equal-power crossfading between orchestral OGG tracks (zero hard cuts/pops).
 * - Smooth dynamic music ducking during war horns, fanfares, siege slams, and ceremonies.
 * - 24-voice stereo pitch-jittered mixer with distance attenuation & gentle high-frequency roll-off.
 * - Shared stereo ambience reverb tank + real-time outdoor wind / hearth / distant battle bed.
 * - Soft-knee master bus compressor, DC blocker, warm analog shelf, and peak-safe limiter.
 * - Sleeps cleanly when muted or backgrounded so mobile battery stays protected.
 */
object SoundManager {

    private const val SAMPLE_RATE = MedievalDsp.SAMPLE_RATE
    private const val MAX_VOICES = 24
    private const val MIX_CHUNK_FRAMES = 512

    private val sfxExecutor = Executors.newFixedThreadPool(2) { r ->
        Thread(r, "ironcrown-sfx-prep").apply {
            isDaemon = true
            priority = (Thread.NORM_PRIORITY - 1).coerceAtLeast(Thread.MIN_PRIORITY)
        }
    }
    private val musicExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "ironcrown-music").apply { isDaemon = true }
    }
    private val musicFadeExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "ironcrown-music-fade").apply { isDaemon = true }
    }
    private val duckExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "ironcrown-music-duck").apply { isDaemon = true }
    }

    private val musicLock = Any()
    private var appContext: Context? = null
    private var activePlayer: MediaPlayer? = null
    private var outgoingPlayer: MediaPlayer? = null
    private var activeResId: Int = 0
    @Volatile private var activeTrackBaseVol = 0f
    private val duckPumpActive = AtomicBoolean(false)
    @Volatile private var musicFadeGen = 0L
    @Volatile private var duckTarget = 1f
    @Volatile private var duckCurrent = 1f
    @Volatile private var duckReleaseAtMs = 0L

    private class ActiveVoice(
        var clip: StereoClip? = null,
        var pos: Float = 0f,
        var rate: Float = 1f,
        var gainL: Float = 1f,
        var gainR: Float = 1f,
        var reverbSend: Float = 0.2f,
        var distanceLpAlpha: Float = 1f,
        var lpStateL: Float = 0f,
        var lpStateR: Float = 0f,
        var priority: Int = 0,
        var active: Boolean = false
    )

    private val voiceLock = Object()
    private val voices = Array(MAX_VOICES) { ActiveVoice() }
    private val reverbTank = MedievalDsp.StereoReverbTank()
    private val ambientBed = AmbientAudioBed()
    private val masterBus = MedievalDsp.MasterBus()

    @Volatile private var mixerRunning = false
    @Volatile private var hasPendingAudio = false
    @Volatile private var battleIntensity = 0f
    private var mixerThread: Thread? = null
    private var lastAudioInitFailMs = 0L

    private val pcmCache = ConcurrentHashMap<String, Array<StereoClip>>()

    // Per-event smart throttles prevent muddy machine-gun stacking while keeping hero strikes crisp
    private val lastClashMs = AtomicLong(0L)
    private val lastMeleeHitMs = AtomicLong(0L)
    private val lastArrowLooseMs = AtomicLong(0L)
    private val lastArrowHitMs = AtomicLong(0L)
    private val lastBlockMs = AtomicLong(0L)
    private val lastSwingMs = AtomicLong(0L)
    private val lastBashMs = AtomicLong(0L)
    private val lastDeathMs = AtomicLong(0L)
    private val lastChargeMs = AtomicLong(0L)
    private val lastHornMs = AtomicLong(0L)
    private val lastDrumMs = AtomicLong(0L)
    private val lastUiMs = AtomicLong(0L)
    private val lastGateMs = AtomicLong(0L)
    private val lastOilMs = AtomicLong(0L)

    @Volatile
    var isPlayerMarching: Boolean = false

    @Volatile
    var isInsideSettlement: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            if (value && desiredMode == MusicMode.CAMPAIGN) {
                desiredMode = MusicMode.SETTLEMENT
                reconfigureReverbForMode(MusicMode.SETTLEMENT)
                if (!isMuted && !isAppBackgrounded) ensureMusicRunning()
            } else if (!value && desiredMode == MusicMode.SETTLEMENT) {
                desiredMode = MusicMode.CAMPAIGN
                reconfigureReverbForMode(MusicMode.CAMPAIGN)
                if (!isMuted && !isAppBackgrounded) ensureMusicRunning()
            } else {
                updateMusicVolume()
            }
        }

    @Volatile
    var isMuted: Boolean = false
        set(value) {
            field = value
            if (value) {
                stopAllMusicAsync()
                clearAllVoices()
            } else {
                wakeMixer()
                if (desiredMode != MusicMode.NONE && !isAppBackgrounded) {
                    ensureMusicRunning()
                }
            }
        }

    @Volatile
    var desiredMode: MusicMode = MusicMode.NONE
        private set

    @Volatile
    private var isAppBackgrounded: Boolean = false

    fun init(context: Context) {
        val ctx = context.applicationContext ?: context
        val needsStart = appContext == null
        appContext = ctx
        if (needsStart) {
            reconfigureReverbForMode(desiredMode)
            sfxExecutor.execute { prewarmCoreSfx() }
        }
        if (needsStart && !isMuted && !isAppBackgrounded && desiredMode != MusicMode.NONE) {
            wakeMixer()
            ensureMusicRunning()
        }
    }

    private fun prewarmCoreSfx() {
        try {
            getOrBuild("ui_click", 4) { MedievalSfxSynth.uiClick(it) }
            getOrBuild("tab_switch", 3) { MedievalSfxSynth.tabSwitch(it) }
            getOrBuild("map_march", 3) { MedievalSfxSynth.mapMarch(it) }
            getOrBuild("sword_swing", 4) { MedievalSfxSynth.swordSwing(it, false) }
            getOrBuild("heavy_swing", 3) { MedievalSfxSynth.swordSwing(it, true) }
            getOrBuild("sword_clash", 6) { MedievalSfxSynth.swordClash(it) }
            getOrBuild("melee_hit", 5) { MedievalSfxSynth.meleeHit(it, false) }
            getOrBuild("melee_hit_heavy", 4) { MedievalSfxSynth.meleeHit(it, true) }
            getOrBuild("shield_block", 5) { MedievalSfxSynth.shieldBlock(it) }
            getOrBuild("bow_shoot", 5) { MedievalSfxSynth.bowShoot(it) }
            getOrBuild("crossbow_shoot", 3) { MedievalSfxSynth.crossbowShoot(it) }
            getOrBuild("javelin_throw", 3) { MedievalSfxSynth.javelinThrow(it) }
            getOrBuild("arrow_shield", 4) { MedievalSfxSynth.arrowShieldImpact(it) }
            getOrBuild("arrow_body", 4) { MedievalSfxSynth.arrowBodyImpact(it) }
            getOrBuild("heavy_bash", 4) { MedievalSfxSynth.heavyBash(it) }
            getOrBuild("gate_slam", 3) { MedievalSfxSynth.gateSlam(it) }
            getOrBuild("oil_sizzle", 2) { MedievalSfxSynth.oilSizzle(it) }
            getOrBuild("order_drum", 4) { MedievalSfxSynth.orderDrum(it) }
            getOrBuild("war_horn", 3) { MedievalSfxSynth.warHorn(it) }
            getOrBuild("cavalry_charge", 3) { MedievalSfxSynth.cavalryCharge(it) }
            getOrBuild("death_fall", 4) { MedievalSfxSynth.deathFall(it) }
        } catch (_: Throwable) {
        }
    }

    fun setMusicMode(mode: MusicMode) {
        val resolvedMode = if (mode == MusicMode.CAMPAIGN && isInsideSettlement) {
            MusicMode.SETTLEMENT
        } else {
            mode
        }
        desiredMode = resolvedMode
        if (resolvedMode != MusicMode.BATTLE) {
            battleIntensity = 0f
        }
        reconfigureReverbForMode(resolvedMode)
        if (resolvedMode == MusicMode.NONE || isMuted || isAppBackgrounded) {
            stopAllMusicAsync()
        } else {
            wakeMixer()
            ensureMusicRunning()
        }
    }

    fun setBattleAmbience(intensity: Float, isActiveCombat: Boolean) {
        battleIntensity = if (isActiveCombat) intensity.coerceIn(0f, 1f) else 0.08f
    }

    private fun reconfigureReverbForMode(mode: MusicMode) {
        when (mode) {
            MusicMode.SETTLEMENT -> reverbTank.configure(roomFeedback = 0.62f, hfDamping = 0.52f) // Warm tavern/stone hall
            MusicMode.BATTLE -> reverbTank.configure(roomFeedback = 0.72f, hfDamping = 0.44f)     // Wide open valley field
            MusicMode.TITLE -> reverbTank.configure(roomFeedback = 0.74f, hfDamping = 0.40f)      // Regal castle hall
            else -> reverbTank.configure(roomFeedback = 0.68f, hfDamping = 0.48f)                 // Balanced countryside
        }
    }

    fun onAppPaused() {
        isAppBackgrounded = true
        isPlayerMarching = false
        battleIntensity = 0f
        clearAllVoices()
        musicExecutor.execute {
            synchronized(musicLock) {
                try {
                    outgoingPlayer?.let { releaseQuietly(it) }
                    outgoingPlayer = null
                    if (activePlayer?.isPlaying == true) {
                        activePlayer?.pause()
                    }
                } catch (_: Throwable) {
                }
            }
        }
    }

    fun onAppResumed() {
        isAppBackgrounded = false
        wakeMixer()
        if (!isMuted && desiredMode != MusicMode.NONE) {
            ensureMusicRunning()
        }
    }

    // ---- Dual-Deck Crossfading Music & Dynamic Ducking ----

    private fun resIdForMode(mode: MusicMode): Int = when (mode) {
        MusicMode.TITLE -> R.raw.music_title
        MusicMode.CAMPAIGN -> R.raw.music_campaign
        MusicMode.SETTLEMENT -> R.raw.music_settlement
        MusicMode.BATTLE -> R.raw.music_battle
        MusicMode.NONE -> 0
    }

    /** Tuned lower than SFX peak so orchestral music beds warmly underneath crisp combat & UI. */
    private fun targetMusicVolume(): Float = when (desiredMode) {
        MusicMode.TITLE -> 0.56f
        MusicMode.CAMPAIGN -> 0.50f
        MusicMode.SETTLEMENT -> 0.46f
        MusicMode.BATTLE -> 0.42f
        MusicMode.NONE -> 0f
    }

    private fun triggerMusicDuck(duckGain: Float, holdMs: Long) {
        val now = System.currentTimeMillis()
        duckTarget = min(duckTarget, duckGain.coerceIn(0.32f, 1f))
        duckReleaseAtMs = maxOf(duckReleaseAtMs, now + holdMs)
        scheduleDuckPump()
    }

    private fun scheduleDuckPump() {
        if (!duckPumpActive.compareAndSet(false, true)) return
        duckExecutor.execute {
            try {
                while (!isMuted && !isAppBackgrounded) {
                    val now = System.currentTimeMillis()
                    if (now >= duckReleaseAtMs) duckTarget = 1f
                    val prev = duckCurrent
                    val speed = if (duckTarget < duckCurrent) 0.34f else 0.08f
                    duckCurrent += (duckTarget - duckCurrent) * speed
                    if (kotlin.math.abs(duckCurrent - duckTarget) < 0.01f) {
                        duckCurrent = duckTarget
                    }
                    if (kotlin.math.abs(duckCurrent - prev) > 0.002f) {
                        synchronized(musicLock) {
                            val v = activeTrackBaseVol * duckCurrent
                            try {
                                activePlayer?.setVolume(v, v)
                            } catch (_: Throwable) {
                            }
                        }
                    }
                    if (duckCurrent == 1f && duckTarget == 1f) break
                    try {
                        Thread.sleep(45L)
                    } catch (_: InterruptedException) {
                        break
                    }
                }
            } finally {
                duckPumpActive.set(false)
                // Re-arm if a new duck arrived right as we were exiting
                if (!isMuted && !isAppBackgrounded &&
                    (duckCurrent != 1f || duckTarget != 1f || System.currentTimeMillis() < duckReleaseAtMs)
                ) {
                    scheduleDuckPump()
                }
            }
        }
    }

    private fun updateMusicVolume() {
        musicExecutor.execute {
            synchronized(musicLock) {
                activeTrackBaseVol = targetMusicVolume()
                val v = activeTrackBaseVol * duckCurrent
                try {
                    activePlayer?.setVolume(v, v)
                } catch (_: Throwable) {
                }
            }
        }
    }

    private fun ensureMusicRunning() {
        musicExecutor.execute {
            val ctx = appContext ?: return@execute
            synchronized(musicLock) {
                if (isMuted || isAppBackgrounded || desiredMode == MusicMode.NONE) {
                    stopAllMusicLocked()
                    return@execute
                }
                val targetRes = resIdForMode(desiredMode)
                if (targetRes == 0) {
                    stopAllMusicLocked()
                    return@execute
                }
                try {
                    if (activePlayer != null && activeResId == targetRes) {
                        if (activePlayer?.isPlaying != true) {
                            activePlayer?.start()
                        }
                        val v = targetMusicVolume() * duckCurrent
                        activePlayer?.setVolume(v, v)
                        return@execute
                    }

                    // Move current track to outgoing deck for seamless 1.8s equal-power crossfade
                    outgoingPlayer?.let { releaseQuietly(it) }
                    val prev = activePlayer
                    outgoingPlayer = prev
                    activePlayer = null

                    val next = MediaPlayer.create(ctx, targetRes)
                    if (next == null) {
                        prev?.let { releaseQuietly(it) }
                        outgoingPlayer = null
                        activeResId = 0
                        return@execute
                    }
                    if (isMuted || isAppBackgrounded || resIdForMode(desiredMode) != targetRes) {
                        releaseQuietly(next)
                        prev?.let { releaseQuietly(it) }
                        outgoingPlayer = null
                        return@execute
                    }

                    next.isLooping = true
                    next.setVolume(0.01f, 0.01f)
                    next.start()
                    val outStartBaseVol = activeTrackBaseVol
                    activePlayer = next
                    activeResId = targetRes
                    activeTrackBaseVol = targetMusicVolume()
                    val gen = ++musicFadeGen

                    musicFadeExecutor.execute {
                        val steps = 18
                        for (s in 1..steps) {
                            try {
                                Thread.sleep(100L)
                            } catch (_: InterruptedException) {
                                return@execute
                            }
                            if (musicFadeGen != gen || isMuted || isAppBackgrounded) return@execute
                            val frac = s.toFloat() / steps
                            val angle = frac * (PI.toFloat() * 0.5f)
                            val duckNow = duckCurrent
                            val inGain = sin(angle) * activeTrackBaseVol * duckNow
                            val outGain = cos(angle) * outStartBaseVol * duckNow
                            synchronized(musicLock) {
                                if (musicFadeGen != gen) return@execute
                                if (activePlayer === next) {
                                    try { next.setVolume(inGain, inGain) } catch (_: Throwable) {}
                                }
                                if (outgoingPlayer === prev && prev != null) {
                                    try { prev.setVolume(outGain, outGain) } catch (_: Throwable) {}
                                }
                            }
                        }
                        synchronized(musicLock) {
                            if (musicFadeGen == gen && outgoingPlayer === prev && prev != null) {
                                releaseQuietly(prev)
                                outgoingPlayer = null
                            }
                        }
                    }
                } catch (_: Throwable) {
                    activeResId = 0
                    activePlayer = null
                    activeTrackBaseVol = 0f
                }
            }
        }
    }

    private fun releaseQuietly(p: MediaPlayer) {
        try {
            if (p.isPlaying) p.stop()
        } catch (_: Throwable) {
        }
        try {
            p.release()
        } catch (_: Throwable) {
        }
    }

    private fun stopAllMusicLocked() {
        musicFadeGen++
        activePlayer?.let { releaseQuietly(it) }
        outgoingPlayer?.let { releaseQuietly(it) }
        activePlayer = null
        outgoingPlayer = null
        activeResId = 0
        activeTrackBaseVol = 0f
    }

    private fun stopAllMusicAsync() {
        musicExecutor.execute {
            synchronized(musicLock) { stopAllMusicLocked() }
        }
    }

    // ---- UI & Map Sound Calls ----

    fun playUiClick() {
        if (isMuted || !canPlayThrottled(lastUiMs, 48L)) return
        playCached("ui_click", 4, volume = 0.24f, pan = 0f, panSpread = 0.06f, pitchJitter = 0.06f, priority = 1) {
            MedievalSfxSynth.uiClick(it)
        }
    }

    fun playTabSwitch() {
        if (isMuted || !canPlayThrottled(lastUiMs, 58L)) return
        playCached("tab_switch", 3, volume = 0.26f, pan = 0f, panSpread = 0.12f, pitchJitter = 0.05f, priority = 1) {
            MedievalSfxSynth.tabSwitch(it)
        }
    }

    fun playMapMarch() {
        if (isMuted || !canPlayThrottled(lastUiMs, 145L)) return
        playCached("map_march", 3, volume = 0.30f, pan = 0f, panSpread = 0.20f, pitchJitter = 0.07f, priority = 1) {
            MedievalSfxSynth.mapMarch(it)
        }
    }

    fun playCoins() {
        if (isMuted || !canPlayThrottled(lastUiMs, 75L)) return
        playCached("coins", 3, volume = 0.32f, pan = 0f, panSpread = 0.16f, pitchJitter = 0.05f, priority = 2) {
            MedievalSfxSynth.coins(it)
        }
    }

    fun playLevelUp() {
        if (isMuted) return
        triggerMusicDuck(0.55f, 1200L)
        playCached("level_up", 1, volume = 0.50f, pan = 0f, panSpread = 0f, pitchJitter = 0f, priority = 5) {
            MedievalSfxSynth.levelUp()
        }
    }

    fun playForgeHammer() {
        if (isMuted || !canPlayThrottled(lastUiMs, 130L)) return
        playCached("forge_hammer", 3, volume = 0.44f, pan = 0f, panSpread = 0.15f, pitchJitter = 0.04f, priority = 2) {
            MedievalSfxSynth.forgeHammer(it)
        }
    }

    fun playAlePour() {
        if (isMuted || !canPlayThrottled(lastUiMs, 120L)) return
        playCached("ale_pour", 2, volume = 0.32f, pan = 0f, panSpread = 0.12f, pitchJitter = 0.05f, priority = 1) {
            MedievalSfxSynth.alePour(it)
        }
    }

    fun playHarvest() {
        if (isMuted || !canPlayThrottled(lastUiMs, 95L)) return
        playCached("harvest", 2, volume = 0.34f, pan = 0f, panSpread = 0.20f, pitchJitter = 0.06f, priority = 1) {
            MedievalSfxSynth.harvest(it)
        }
    }

    fun playMarriageBells() {
        if (isMuted) return
        triggerMusicDuck(0.45f, 1900L)
        playCached("marriage_bells", 1, volume = 0.48f, pan = 0f, panSpread = 0f, pitchJitter = 0f, priority = 5) {
            MedievalSfxSynth.marriageBells()
        }
    }

    fun playVictoryFanfare() {
        if (isMuted) return
        triggerMusicDuck(0.42f, 2000L)
        playCached("victory_fanfare", 1, volume = 0.58f, pan = 0f, panSpread = 0f, pitchJitter = 0f, priority = 5) {
            MedievalSfxSynth.brassCadence(major = true)
        }
    }

    fun playDefeatToll() {
        if (isMuted) return
        triggerMusicDuck(0.44f, 2200L)
        playCached("defeat_toll", 1, volume = 0.54f, pan = 0f, panSpread = 0f, pitchJitter = 0f, priority = 5) {
            MedievalSfxSynth.brassCadence(major = false)
        }
    }

    // ---- Spatial & Material-Aware Combat Sound API ----

    fun playSwordSwing() = playSwordSwingAt(intensity = 0.85f, pan = 0f, isHeavy = false)
    fun playSwordSwingAt(intensity: Float, pan: Float, isHeavy: Boolean = false) {
        val throttle = if (intensity >= 0.9f) 90L else 145L
        if (isMuted || !canPlayThrottled(lastSwingMs, throttle)) return
        val key = if (isHeavy) "heavy_swing" else "sword_swing"
        val cnt = if (isHeavy) 3 else 4
        playCached(
            key, cnt,
            volume = (0.34f + if (isHeavy) 0.06f else 0f) * intensity.coerceIn(0.18f, 1.0f),
            pan = pan, panSpread = 0.14f, pitchJitter = 0.08f,
            distanceLp = lpAlphaForIntensity(intensity),
            priority = if (intensity >= 0.9f) 3 else 1
        ) { MedievalSfxSynth.swordSwing(it, isHeavy) }
    }

    fun playSwordClash() = playSwordClashAt(intensity = 0.80f, pan = 0f)
    fun playSwordClashAt(intensity: Float, pan: Float) {
        val throttle = if (intensity >= 0.9f) 75L else 115L
        if (isMuted || !canPlayThrottled(lastClashMs, throttle)) return
        playCached(
            "sword_clash", 6,
            volume = 0.46f * intensity.coerceIn(0.20f, 1.0f),
            pan = pan, panSpread = 0.18f, pitchJitter = 0.09f,
            distanceLp = lpAlphaForIntensity(intensity),
            priority = if (intensity >= 0.9f) 4 else 2
        ) { MedievalSfxSynth.swordClash(it) }
    }

    fun playMeleeHit(intensity: Float = 0.85f, pan: Float = 0f, isHeavy: Boolean = false) {
        val throttle = if (intensity >= 0.9f) 75L else 120L
        if (isMuted || !canPlayThrottled(lastMeleeHitMs, throttle)) return
        val key = if (isHeavy) "melee_hit_heavy" else "melee_hit"
        val cnt = if (isHeavy) 4 else 5
        playCached(
            key, cnt,
            volume = (if (isHeavy) 0.50f else 0.42f) * intensity.coerceIn(0.20f, 1.0f),
            pan = pan, panSpread = 0.16f, pitchJitter = 0.08f,
            distanceLp = lpAlphaForIntensity(intensity),
            priority = if (intensity >= 0.9f) 4 else 2
        ) { MedievalSfxSynth.meleeHit(it, isHeavy) }
    }

    fun playShieldBlock() = playShieldBlockAt(intensity = 0.82f, pan = 0f)
    fun playShieldBlockAt(intensity: Float, pan: Float) {
        val throttle = if (intensity >= 0.9f) 80L else 120L
        if (isMuted || !canPlayThrottled(lastBlockMs, throttle)) return
        playCached(
            "shield_block", 5,
            volume = 0.46f * intensity.coerceIn(0.20f, 1.0f),
            pan = pan, panSpread = 0.16f, pitchJitter = 0.08f,
            distanceLp = lpAlphaForIntensity(intensity),
            priority = if (intensity >= 0.9f) 4 else 2
        ) { MedievalSfxSynth.shieldBlock(it) }
    }

    fun playArrowShoot() = playArrowLooseAt(isCrossbow = false, isJavelin = false, intensity = 0.80f, pan = 0f)
    fun playArrowLooseAt(isCrossbow: Boolean = false, isJavelin: Boolean = false, intensity: Float = 0.80f, pan: Float = 0f) {
        val throttle = if (intensity >= 0.9f) 85L else 130L
        if (isMuted || !canPlayThrottled(lastArrowLooseMs, throttle)) return
        val key = when {
            isCrossbow -> "crossbow_shoot"
            isJavelin -> "javelin_throw"
            else -> "bow_shoot"
        }
        val cnt = if (!isCrossbow && !isJavelin) 5 else 3
        playCached(
            key, cnt,
            volume = 0.42f * intensity.coerceIn(0.20f, 1.0f),
            pan = pan, panSpread = 0.22f, pitchJitter = 0.08f,
            distanceLp = lpAlphaForIntensity(intensity),
            priority = if (intensity >= 0.9f) 4 else 2
        ) {
            when {
                isCrossbow -> MedievalSfxSynth.crossbowShoot(it)
                isJavelin -> MedievalSfxSynth.javelinThrow(it)
                else -> MedievalSfxSynth.bowShoot(it)
            }
        }
    }

    fun playArrowImpactAt(blocked: Boolean, isJavelin: Boolean = false, intensity: Float = 0.78f, pan: Float = 0f) {
        val throttle = if (intensity >= 0.9f) 75L else 115L
        if (isMuted || !canPlayThrottled(lastArrowHitMs, throttle)) return
        val key = if (blocked) "arrow_shield" else "arrow_body"
        playCached(
            key, 4,
            volume = (if (isJavelin) 0.46f else 0.38f) * intensity.coerceIn(0.20f, 1.0f),
            pan = pan, panSpread = 0.18f, pitchJitter = 0.09f,
            distanceLp = lpAlphaForIntensity(intensity),
            priority = if (intensity >= 0.9f) 3 else 1
        ) {
            if (blocked) MedievalSfxSynth.arrowShieldImpact(it) else MedievalSfxSynth.arrowBodyImpact(it)
        }
    }

    fun playHeavyBash() = playHeavyBashAt(intensity = 0.88f, pan = 0f)
    fun playHeavyBashAt(intensity: Float, pan: Float) {
        if (isMuted || !canPlayThrottled(lastBashMs, 145L)) return
        playCached(
            "heavy_bash", 4,
            volume = 0.52f * intensity.coerceIn(0.24f, 1.0f),
            pan = pan, panSpread = 0.15f, pitchJitter = 0.07f,
            distanceLp = lpAlphaForIntensity(intensity),
            priority = if (intensity >= 0.9f) 4 else 3
        ) { MedievalSfxSynth.heavyBash(it) }
    }

    fun playGateSlam() {
        if (isMuted || !canPlayThrottled(lastGateMs, 450L)) return
        triggerMusicDuck(0.62f, 950L)
        playCached("gate_slam", 3, volume = 0.64f, pan = 0f, panSpread = 0.08f, pitchJitter = 0.05f, priority = 5) {
            MedievalSfxSynth.gateSlam(it)
        }
    }

    fun playOilSizzle() {
        if (isMuted || !canPlayThrottled(lastOilMs, 500L)) return
        playCached("oil_sizzle", 2, volume = 0.44f, pan = 0f, panSpread = 0.25f, pitchJitter = 0.06f, priority = 3) {
            MedievalSfxSynth.oilSizzle(it)
        }
    }

    fun playCavalryCharge() = playCavalryChargeAt(intensity = 0.85f, pan = 0f)
    fun playCavalryChargeAt(intensity: Float, pan: Float) {
        if (isMuted || !canPlayThrottled(lastChargeMs, 480L)) return
        playCached(
            "cavalry_charge", 3,
            volume = 0.48f * intensity.coerceIn(0.26f, 1.0f),
            pan = pan, panSpread = 0.20f, pitchJitter = 0.06f,
            distanceLp = lpAlphaForIntensity(intensity),
            priority = 3
        ) { MedievalSfxSynth.cavalryCharge(it) }
    }

    fun playDeathToll() = playDeathFallAt(intensity = 0.72f, pan = 0f)
    fun playDeathFallAt(intensity: Float, pan: Float) {
        if (isMuted || !canPlayThrottled(lastDeathMs, 220L)) return
        playCached(
            "death_fall", 4,
            volume = 0.34f * intensity.coerceIn(0.18f, 1.0f),
            pan = pan, panSpread = 0.20f, pitchJitter = 0.08f,
            distanceLp = lpAlphaForIntensity(intensity),
            priority = 1
        ) { MedievalSfxSynth.deathFall(it) }
    }

    fun playOrderDrum() {
        if (isMuted || !canPlayThrottled(lastDrumMs, 175L)) return
        playCached("order_drum", 4, volume = 0.48f, pan = 0f, panSpread = 0.12f, pitchJitter = 0.05f, priority = 4) {
            MedievalSfxSynth.orderDrum(it)
        }
    }

    fun playWarHorn() {
        if (isMuted || !canPlayThrottled(lastHornMs, 460L)) return
        triggerMusicDuck(0.56f, 1500L)
        playCached("war_horn", 3, volume = 0.56f, pan = 0f, panSpread = 0.10f, pitchJitter = 0.03f, priority = 5) {
            MedievalSfxSynth.warHorn(it)
        }
    }

    private fun lpAlphaForIntensity(intensity: Float): Float {
        // Distant clashes (low intensity) gently lose harsh treble so they blend smoothly into the horizon
        val d = intensity.coerceIn(0.15f, 1.0f)
        return (0.28f + 0.72f * d * d).coerceIn(0.28f, 1.0f)
    }

    // ---- 44.1 kHz Stereo Voice Mixer + Shared Reverb + Ambient Bed + Master Bus ----

    private fun canPlayThrottled(stamp: AtomicLong, minIntervalMs: Long): Boolean {
        val now = System.currentTimeMillis()
        val prev = stamp.get()
        if (now - prev < minIntervalMs) return false
        return stamp.compareAndSet(prev, now)
    }

    private fun getOrBuild(key: String, count: Int, builder: (Int) -> StereoClip): Array<StereoClip> {
        pcmCache[key]?.let { return it }
        val arr = Array(count) { builder(it) }
        return pcmCache.putIfAbsent(key, arr) ?: arr
    }

    private fun wakeMixer() {
        ensureMixerStarted()
        synchronized(voiceLock) { voiceLock.notifyAll() }
    }

    private fun clearAllVoices() {
        synchronized(voiceLock) {
            for (v in voices) {
                v.active = false
                v.clip = null
                v.pos = 0f
            }
            reverbTank.clear()
            ambientBed.clear()
            hasPendingAudio = false
            voiceLock.notifyAll()
        }
    }

    private fun ensureMixerStarted() {
        if (mixerRunning) return
        synchronized(voiceLock) {
            if (mixerRunning) return
            val now = System.currentTimeMillis()
            if (now - lastAudioInitFailMs < 4000L) return
            mixerRunning = true
            mixerThread = Thread({ runMixerLoop() }, "ironcrown-sfx-mixer").apply {
                isDaemon = true
                priority = Thread.NORM_PRIORITY + 2
                start()
            }
        }
    }

    private fun runMixerLoop() {
        var track: AudioTrack? = null
        val dryL = FloatArray(MIX_CHUNK_FRAMES)
        val dryR = FloatArray(MIX_CHUNK_FRAMES)
        val revInL = FloatArray(MIX_CHUNK_FRAMES)
        val revInR = FloatArray(MIX_CHUNK_FRAMES)
        val outStereo = ShortArray(MIX_CHUNK_FRAMES * 2)

        try {
            val minBufBytes = AudioTrack.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_STEREO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBufBytes <= 0) {
                lastAudioInitFailMs = System.currentTimeMillis()
                return
            }
            val bufBytes = maxOf(minBufBytes, MIX_CHUNK_FRAMES * 4 * 4)
            val built = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .build()
                )
                .setBufferSizeInBytes(bufBytes)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            if (built.state != AudioTrack.STATE_INITIALIZED) {
                try { built.release() } catch (_: Throwable) {}
                lastAudioInitFailMs = System.currentTimeMillis()
                return
            }
            track = built
            var isPlaying = false
            var idleChunks = 0

            while (mixerRunning) {
                val modeNow = desiredMode
                val shouldSleep = isMuted || isAppBackgrounded || (modeNow == MusicMode.NONE && !hasPendingAudio)
                if (shouldSleep) {
                    if (isPlaying) {
                        try {
                            track.pause()
                            track.flush()
                        } catch (_: Throwable) {}
                        isPlaying = false
                    }
                    synchronized(voiceLock) {
                        if (mixerRunning && (isMuted || isAppBackgrounded || (desiredMode == MusicMode.NONE && !hasPendingAudio))) {
                            try {
                                voiceLock.wait()
                            } catch (_: InterruptedException) {
                                return
                            }
                        }
                    }
                    continue
                }

                dryL.fill(0f)
                dryR.fill(0f)
                revInL.fill(0f)
                revInR.fill(0f)

                var anyVoice = false
                synchronized(voiceLock) {
                    for (v in voices) {
                        if (!v.active) continue
                        val clip = v.clip
                        if (clip == null) {
                            v.active = false
                            continue
                        }
                        val len = clip.frames
                        val startIdx = v.pos.toInt()
                        if (startIdx >= len - 1) {
                            v.active = false
                            v.clip = null
                            continue
                        }
                        anyVoice = true
                        val left = clip.left
                        val right = clip.right
                        var p = v.pos
                        val rate = v.rate
                        val gL = v.gainL
                        val gR = v.gainR
                        val send = v.reverbSend
                        val alpha = v.distanceLpAlpha
                        var lpL = v.lpStateL
                        var lpR = v.lpStateR

                        for (i in 0 until MIX_CHUNK_FRAMES) {
                            val idx = p.toInt()
                            if (idx >= len - 1) {
                                v.active = false
                                v.clip = null
                                break
                            }
                            val frac = p - idx
                            val slRaw = (left[idx] + (left[idx + 1] - left[idx]) * frac) / 32767f
                            val srRaw = (right[idx] + (right[idx + 1] - right[idx]) * frac) / 32767f
                            if (alpha < 0.99f) {
                                lpL += (slRaw - lpL) * alpha
                                lpR += (srRaw - lpR) * alpha
                            } else {
                                lpL = slRaw
                                lpR = srRaw
                            }
                            val outL = lpL * gL
                            val outR = lpR * gR
                            dryL[i] += outL
                            dryR[i] += outR
                            revInL[i] += outL * send
                            revInR[i] += outR * send
                            p += rate
                        }
                        v.pos = p
                        v.lpStateL = lpL
                        v.lpStateR = lpR
                    }
                    hasPendingAudio = anyVoice
                }

                // Render continuous subtle medieval ambience bed (wind / hearth / distant battle rumble)
                val ambientActive = modeNow != MusicMode.NONE
                if (anyVoice || ambientActive) {
                    idleChunks = 0
                    reverbTank.processBlock(revInL, revInR, dryL, dryR, MIX_CHUNK_FRAMES, wetGain = 0.85f)
                    if (ambientActive) {
                        ambientBed.renderAdditive(dryL, dryR, MIX_CHUNK_FRAMES, modeNow, battleIntensity)
                    }
                    masterBus.process(dryL, dryR, outStereo, MIX_CHUNK_FRAMES)
                    if (!isPlaying) {
                        track.play()
                        isPlaying = true
                    }
                    val written = track.write(outStereo, 0, outStereo.size)
                    if (written < 0) {
                        lastAudioInitFailMs = System.currentTimeMillis()
                        break
                    }
                } else {
                    idleChunks++
                    if (isPlaying && idleChunks >= 8) {
                        try {
                            track.pause()
                            track.flush()
                        } catch (_: Throwable) {}
                        isPlaying = false
                    }
                    synchronized(voiceLock) {
                        if (mixerRunning && !hasPendingAudio) {
                            try {
                                voiceLock.wait(25L)
                            } catch (_: InterruptedException) {
                                return
                            }
                        }
                    }
                }
            }
        } catch (_: Throwable) {
            lastAudioInitFailMs = System.currentTimeMillis()
        } finally {
            mixerRunning = false
            try {
                track?.stop()
                track?.release()
            } catch (_: Throwable) {
            }
        }
    }

    private fun enqueueVoice(
        clip: StereoClip,
        volume: Float,
        panHint: Float,
        panSpread: Float,
        pitchJitter: Float,
        distanceLp: Float,
        priority: Int
    ) {
        if (isMuted || isAppBackgrounded || clip.frames < 4) return
        ensureMixerStarted()
        val gain = volume.coerceIn(0f, 1.0f)
        val pan = (panHint + (Random.nextFloat() * 2f - 1f) * panSpread).coerceIn(-0.85f, 0.85f)
        val angle = (pan + 1f) * (PI.toFloat() * 0.25f)
        val gL = gain * cos(angle) * 1.18f
        val gR = gain * sin(angle) * 1.18f
        val rate = if (pitchJitter > 0f) {
            (1f + (Random.nextFloat() * 2f - 1f) * pitchJitter).coerceIn(0.86f, 1.16f)
        } else {
            1f
        }

        synchronized(voiceLock) {
            var chosen: ActiveVoice? = null
            var bestScore = Float.NEGATIVE_INFINITY
            for (v in voices) {
                if (!v.active) {
                    chosen = v
                    break
                }
                val c = v.clip
                val progress = if (c != null && c.frames > 0) v.pos / c.frames else 1f
                // Prefer replacing lowest-priority, furthest-along voices so hero cues & horns never cut off!
                val score = progress + (5 - v.priority) * 0.45f
                if (score > bestScore && v.priority <= priority + 1) {
                    bestScore = score
                    chosen = v
                }
            }
            if (chosen == null) return
            chosen.clip = clip
            chosen.pos = 0f
            chosen.rate = rate
            chosen.gainL = gL
            chosen.gainR = gR
            chosen.reverbSend = clip.reverbSend
            chosen.distanceLpAlpha = distanceLp.coerceIn(0.25f, 1f)
            chosen.lpStateL = 0f
            chosen.lpStateR = 0f
            chosen.priority = priority
            chosen.active = true
            hasPendingAudio = true
            voiceLock.notifyAll()
        }
    }

    private fun playCached(
        key: String,
        variants: Int,
        volume: Float,
        pan: Float = 0f,
        panSpread: Float = 0.16f,
        pitchJitter: Float = 0.06f,
        distanceLp: Float = 1f,
        priority: Int = 2,
        builder: (Int) -> StereoClip
    ) {
        if (isMuted || isAppBackgrounded) return
        val cached = pcmCache[key]
        if (cached != null) {
            enqueueVoice(cached[Random.nextInt(cached.size)], volume, pan, panSpread, pitchJitter, distanceLp, priority)
            return
        }
        sfxExecutor.execute {
            if (isMuted || isAppBackgrounded) return@execute
            try {
                val pool = getOrBuild(key, variants, builder)
                enqueueVoice(pool[Random.nextInt(pool.size)], volume, pan, panSpread, pitchJitter, distanceLp, priority)
            } catch (_: Throwable) {
            }
        }
    }
}
