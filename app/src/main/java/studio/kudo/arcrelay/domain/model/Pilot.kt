package studio.kudo.arcrelay.domain.model

import kotlin.math.*

// Pure pose logic. Joint positions are already in the calibrated stage frame.
data class Grip(val center: V, val direction: V, val side: V, val close: Boolean,
                val raised: Boolean, val radial: Float, val curled: Boolean = close) {
    fun normal(left: Boolean) = (side cross direction) * if (left) -1f else 1f

    // Thumb side up, little finger down. A smaller hold threshold absorbs
    // wrist tremor, but turning the back of the hand up always cancels aim.
    fun uprightFist(armed: Boolean): Boolean {
        val vertical = if (armed) .62f else .76f
        val tilt = if (armed) .58f else .48f
        return curled && side.y >= vertical && abs((side cross direction).y) < tilt
    }
}
fun grip(wrist: V, thumb: V, base: V, distal: V, knuckle: V, index: V,
         middle: V, little: V, tips: List<V>): Grip? {
    val scale = (middle - wrist).length()
    if (scale !in .025f.. .17f) return null
    val forward = (middle - wrist).unit()
    val side = (forward cross ((index-little) cross forward)).unit()
    if ((side dot side) < .9f) return null
    val radial = ((thumb-wrist) dot side) / scale
    val distance = (thumb-knuckle).length()/scale
    val curved = tips.count { (it-wrist).length() < scale*1.9f } >= 2
    val raised = ((distal-base).unit() dot (thumb-distal).unit()) > .7f &&
        ((thumb-base).unit() dot side) > .35f && distance > .725f
    val curled = tips.count { (it-wrist).length() < scale*1.65f } >= 2
    return Grip(thumb + side*.020f,forward,side,curved && distance < .72f && !raised,raised,radial,curled)
}

class Pilot {
    private val flick = Flick()
    private var held = -1f
    private var lastTrigger = -1f
    var origin = V.zero
    var aim = V.ahead
    var up = V.up
    var power = 0f
    var coin = false
    var valid = false
    var fired: Float? = null
    fun reset() {
        valid = false; coin = false; power = 0f; fired = null
        held = -1f
        flick.reset()
    }
    fun relax() {
        reset()
        valid = true
    }
    fun hand(t: Float, input: Grip, standby: Boolean = false) {
        if (standby && !input.uprightFist(flick.armed)) {
            relax()
            return
        }
        held = -1f
        // Keep the last displayed ray through the thumb flick. The tip can
        // move several centimetres while the shot gesture is being confirmed.
        if (!flick.armed || !input.raised) {
            aim = if (valid) (aim * .63f + input.direction * .37f).unit() else input.direction
            origin = input.center
        }
        up = input.side
        fired = flick.sample(t,input.close,input.raised,input.radial)
        power = flick.charge(t)
        coin = flick.armed
        valid = true
    }
    fun pad(t: Float, p: V, dir: V, trigger: Boolean) {
        flick.reset()
        origin = p; aim = dir; up = V.up
        valid = true; coin = true; fired = null
        if (trigger && held < 0 && t-lastTrigger >= .6f) held = t
        power = if (held >= 0) min(1f,(t-held)/.95f) else 0f
        if (!trigger && held >= 0) {
            fired = power
            lastTrigger = t
            held = -1f
        }
    }
}
