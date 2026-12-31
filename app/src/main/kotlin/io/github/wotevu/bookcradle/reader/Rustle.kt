package io.github.wotevu.bookcradle.reader

import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

/**
 * Synthesizes a paper rustle sample by sample at [rate] Hz: a brushing noise that gets brighter and
 * denser the faster the page moves, plus small crackles and a breath of air.
 */
class Rustle(private val rate: Int, seed: Long = 11) {
    private val r = Random(seed)
    private var level = 0f
    private var flutter = 0f
    private var drift = 0f
    private var low = 0f
    private var band = 0f
    private var grain = 0f
    private var grainFade = 0f
    private var grainPitch = .5f
    private var gLow = 0f
    private var gBand = 0f
    private var air = 0f
    private var deep = 0f
    private var lay = 0f
    private var warm = 0f

    val quiet
        get() = level < .002f && grain < .002f && lay < .002f

    /** The page has landed. */
    fun land() {
        lay = 1f
    }

    /**
     * Fills [out] for a page moving at [speed] pages per second; loudness is about 1 for a quick
     * turn.
     */
    fun fill(out: FloatArray, speed: Float) {
        val goal = (abs(speed) / 3.2f).coerceIn(0f, 1f).pow(.75f)
        val rise = 1 - exp(-1f / (.012f * rate))
        val fall = 1 - exp(-1f / (.07f * rate))
        val slow = 1 - exp(-2 * PI.toFloat() * 11 / rate)
        val layFade = exp(-1f / (.055f * rate))
        val airK = 1 - exp(-2 * PI.toFloat() * 520 / rate)
        val deepK = 1 - exp(-2 * PI.toFloat() * 170 / rate)
        for (i in out.indices) {
            level += (goal - level) * if (goal > level) rise else fall
            val n = r.nextFloat() * 2 - 1
            // Slight random volume variation, like an unsteady hand.
            drift += ((r.nextFloat() * 2 - 1) - drift) * slow
            flutter += (drift - flutter) * slow
            val hand = (.62f + flutter * 9f).coerceIn(.25f, 1f)
            // Brushing: wideband noise whose center frequency rises with speed.
            val f = 2 * sin(PI.toFloat() * (1500f + 2300f * level) / rate)
            low += f * band
            band += f * (n - low - 1.25f * band)
            // Crackles: short random bursts, each with its own pitch.
            if (r.nextFloat() < (4f + 85f * level) * level / rate) {
                grain = .25f + .75f * r.nextFloat().pow(3)
                grainFade = exp(-1f / ((.0009f + .0035f * r.nextFloat()) * rate))
                grainPitch = 2 * sin(PI.toFloat() * (2300f + 3600f * r.nextFloat()) / rate)
            }
            gLow += grainPitch * gBand
            gBand += grainPitch * (n * grain - gLow - .55f * gBand)
            grain *= grainFade
            air += (n - air) * airK
            deep += (n - deep) * deepK
            lay *= layFade
            val raw =
                band * .30f * hand * level +
                    gBand * .34f +
                    air * .22f * level * level +
                    (deep * 1.5f + band * .07f) * lay * .55f
            // Low-pass against hiss, stronger for slower pages.
            warm += (raw - warm) * (.24f + .22f * level)
            out[i] = warm * 1.5f
        }
    }
}
