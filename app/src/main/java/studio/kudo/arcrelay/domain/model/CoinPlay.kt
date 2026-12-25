package studio.kudo.arcrelay.domain.model

import kotlin.math.*

enum class Trick { PALM, TOSS, ROLL, PASS }
data class CoinPose(val center: V, val face: V, val axis: V, val angle: Float, val trick: Trick,
                    val reverse: Boolean = false)
data class Palm(val seat: V, val normal: V, val across: V, val rests: List<V>,
                val concealed: Boolean = false)

// In stage coordinates right is +X and forward is -Z. Opposite hands
// have opposite winding even when both palms face the same way.
fun palm(left: Boolean, wrist: V, grip: Grip, bases: List<V>, hinges: List<V>, tips: List<V>): Palm? {
    val size = (bases[1] - wrist).length()
    val normal = grip.normal(left)
    if (abs(normal.y) < .48f || size !in .035f.. .145f) return null
    // Distinguish a compact fist from a relaxed curl. Measure all four fingers
    // relative to this hand rather than using the thumb-to-index trigger.
    val clenched = normal.y < 0f && tips.indices.all { i ->
        val reach = (tips[i]-bases[i]) dot grip.direction
        (tips[i]-wrist).length() < size*1.38f && reach < size*.13f
    }
    // An upward-facing palm must be open enough to show the coin.
    if (normal.y > 0f && tips.indices.count { i ->
        ((hinges[i] - bases[i]) dot grip.direction) > size * .18f &&
            (tips[i] - wrist).length() > size * 1.68f
    } < 3) return null
    val seat = wrist + ((bases[1] + bases[2]) * .5f - wrist) * .74f + normal * .023f
    val rests = if (normal.y < 0f) bases.indices.map { i ->
        // Use the knuckle ridge when the finger curls beneath the hand.
        // Project the hinge into the palm plane so the coin stays above skin.
        val reach = ((hinges[i]-bases[i]) dot grip.direction).coerceIn(0f,size*.55f)
        bases[i] + grip.direction*(reach*.38f) - normal * .019f
    } else emptyList()
    return Palm(seat, normal, grip.side, rests,clenched)
}

internal fun ease(t: Float): Float {
    val s = t.coerceIn(0f,1f)
    return s*s*(3f - 2f*s)
}

// Local animation of the single held coin. All positions are in metres.
class CoinPlay {
    private var previous: Palm? = null
    private var last = -1f
    private var since = 0f
    private var speed = 0f
    private var launch: Palm? = null
    private var start = 0f
    private var velocity = 0f
    private var landed = -10f
    fun reset() {
        last = -1f
        previous = null
        launch = null
        speed = 0f
        landed = -10f
    }

    fun sample(t: Float, hand: Palm?, allowToss: Boolean = true): CoinPose? {
        if (hand == null || hand.concealed) { reset(); return null }
        val dt = t-last
        val prev = previous
        if (prev == null || dt !in 0f.. .15f || prev.normal.y * hand.normal.y < 0f) {
            reset()
            since = t
        } else if (dt > 0f) {
            val v = ((hand.seat.y - prev.seat.y)/dt).coerceIn(-2f,2f)
            speed += (v-speed) * (1f-exp(-dt/.045f))
        }
        last = t
        previous = hand
        if (hand.normal.y < 0f) {
            // Three half turns, then reverse. Lift at the edge by one coin radius.
            val phase = ((t-since)/.32f) % 6f
            val step = if (phase < 3f) phase else 6f-phase
            val i = step.toInt().coerceIn(0,2)
            val u = ease(step-i)
            val face = hand.normal * -1f
            val axis = (face cross (hand.across * -1f)).unit()
            val a = hand.rests[i]; val b = hand.rests[i+1]
            val center = a + (b-a)*u + face * (.018f * sin(PI.toFloat()*u))
            return CoinPose(center, face, axis, (i+u)*PI.toFloat(), Trick.ROLL)
        }
        if (allowToss && launch == null && t-since > .16f && t-landed > .32f && speed > .32f) {
            launch = hand
            start = t
            velocity = (1.59f + speed*.82f).coerceIn(1.85f,2.65f)
        }
        launch?.let { source ->
            val elapsed = t-start
            val duration = 2f*velocity/9.81f
            val u = elapsed/duration
            if (u < 1f) {
                val catch = ease((u-.58f)/.42f)
                val rise = elapsed*(velocity-4.905f*elapsed)
                val center = source.seat + (hand.seat-source.seat)*catch + V.up*rise
                val face = (source.normal*(1f-catch)+hand.normal*catch).unit()
                return CoinPose(center,face,source.across,4f*PI.toFloat()*u,Trick.TOSS)
            }
            launch = null
            landed = t
        }
        val settle = ((t-landed)/.105f).coerceIn(0f,1f)
        val seat = if (settle>=1f) hand.seat else
            hand.seat + hand.normal * (.005f*sin(PI.toFloat()*settle))
        return CoinPose(seat,hand.normal,hand.across,0f,Trick.PALM)
    }
}
