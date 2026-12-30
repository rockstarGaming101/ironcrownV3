package com.example.audio

import com.example.audio.MedievalDsp.Biquad
import com.example.audio.MedievalDsp.BrownNoise
import com.example.audio.MedievalDsp.PinkNoise
import kotlin.math.sin
import kotlin.random.Random

/**
 * Real-time lightweight stereo ambient atmosphere bed mixed seamlessly inside the AudioTrack loop:
 * - Campaign: gentle open-countryside wind sweeping across the map.
 * - Settlement: warm quiet interior air + subtle tavern hearth crackle.
 * - Battle: rolling wind + distant steel/crowd bed that swells naturally with live combat intensity.
 * Zero extra threads and zero allocations per chunk.
 */
internal class AmbientAudioBed {
    private val pinkL = PinkNoise(Random(44001))
    private val pinkR = PinkNoise(Random(44009))
    private val brown = BrownNoise(Random(44017))
    private val lpWindL = Biquad().apply { setLowPass(380f, 0.7f) }
    private val lpWindR = Biquad().apply { setLowPass(410f, 0.7f) }
    private val bpBattle = Biquad().apply { setBandPass(540f, 0.75f) }
    private val hpCrackle = Biquad().apply { setHighPass(2800f, 0.9f) }

    private var phase = 0.0
    private var curWindGain = 0f
    private var curBattleGain = 0f
    private var curHearthGain = 0f
    private var crackleEnv = 0f
    private val crackleRng = Random(44099)

    fun clear() {
        curWindGain = 0f
        curBattleGain = 0f
        curHearthGain = 0f
        crackleEnv = 0f
        lpWindL.reset()
        lpWindR.reset()
        bpBattle.reset()
        hpCrackle.reset()
    }

    fun renderAdditive(
        mixL: FloatArray,
        mixR: FloatArray,
        frames: Int,
        mode: MusicMode,
        battleIntensity: Float
    ) {
        val targetWind = when (mode) {
            MusicMode.TITLE -> 0.045f
            MusicMode.CAMPAIGN -> 0.058f
            MusicMode.BATTLE -> 0.072f
            MusicMode.SETTLEMENT -> 0.015f
            MusicMode.NONE -> 0f
        }
        val targetBattle = if (mode == MusicMode.BATTLE) (0.015f + battleIntensity.coerceIn(0f, 1f) * 0.095f) else 0f
        val targetHearth = if (mode == MusicMode.SETTLEMENT) 0.040f else 0f

        val smooth = 0.00045f
        for (i in 0 until frames) {
            curWindGain += (targetWind - curWindGain) * smooth
            curBattleGain += (targetBattle - curBattleGain) * smooth
            curHearthGain += (targetHearth - curHearthGain) * smooth
            if (curWindGain < 0.0005f && curBattleGain < 0.0005f && curHearthGain < 0.0005f) continue

            phase += MedievalDsp.INV_SR
            val gust = 0.65f + 0.35f * sin(phase * 0.42 + 0.3 * sin(phase * 0.13)).toFloat()

            val nL = pinkL.next()
            val nR = pinkR.next()
            var outL = lpWindL.process(nL) * curWindGain * gust
            var outR = lpWindR.process(nR) * curWindGain * (0.95f + 0.05f * sin(phase * 0.71).toFloat()) * gust

            if (curBattleGain > 0.001f) {
                val rumble = brown.next() * 0.75f
                val murmur = bpBattle.process((nL + nR) * 0.5f) * 0.55f
                val bed = (rumble + murmur) * curBattleGain
                outL += bed * 1.04f
                outR += bed * 0.96f
            }

            if (curHearthGain > 0.001f) {
                val warmHum = brown.next() * 0.45f
                if (crackleRng.nextFloat() < 0.00045f) {
                    crackleEnv = 0.55f + crackleRng.nextFloat() * 0.45f
                }
                crackleEnv *= 0.992f
                val pop = hpCrackle.process(pinkL.white()) * crackleEnv * 0.55f
                outL += (warmHum + pop) * curHearthGain
                outR += (warmHum + pop * 0.7f) * curHearthGain
            }

            mixL[i] += outL
            mixR[i] += outR
        }
    }
}
