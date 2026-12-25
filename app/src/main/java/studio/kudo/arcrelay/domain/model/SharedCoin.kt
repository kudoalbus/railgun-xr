package studio.kudo.arcrelay.domain.model

import kotlin.math.*
import kotlin.random.Random

// Anchor follows wrist and metacarpals, never the moving thumb or the rolling coin.
data class HandFrame(val grip: Grip, val surface: Palm?, val anchor: V) {
    val landing: V get() = when {
        surface == null -> anchor+V.up*.019f
        surface.normal.y > 0f -> surface.seat
        else -> surface.rests.first()
    }
    val face: V get() = surface?.let { if (it.normal.y>0f) it.normal else it.normal * -1f } ?: V.up
}

private data class Mark(val time: Float, val position: V)
private data class Pass(val start: Float, val duration: Float, val from: CoinPose,
                        val destination: V, val axis: V, val endAngle: Float)

// One physical coin for both hands in standby. Ownership changes only at
// catch, or after a missing hand has exceeded the tracking grace period.
class SharedCoin(private val flip: () -> Boolean = { Random.nextBoolean() }) {
    var owner = -1
        private set
    private val held = CoinPlay()
    private val trail = ArrayDeque<Mark>()
    private var pass: Pass? = null
    private var seen = -1f
    private var nextSweep = 0f
    private var reverse = false
    private var palmShown = false
    private var lastPose: CoinPose? = null
    private var caught = -10f

    fun reset() {
        owner = -1
        pass = null
        held.reset()
        trail.clear()
        palmShown = false
        reverse = false
        lastPose = null
        caught = -10f
        nextSweep = 0f
        seen = -1f
    }

    private fun swipe(t: Float, hand: HandFrame, other: HandFrame?, right: V): Float {
        val sign = if (owner==0) 1f else -1f
        if (other == null || t < nextSweep || ((other.anchor-hand.anchor) dot right)*sign < .072f) {
            trail.clear()
            return 0f
        }
        while (trail.isNotEmpty() && t-trail.first().time > .095f) trail.removeFirst()
        val prior = trail.lastOrNull()
        if (prior != null && (hand.anchor-prior.position).length() > .13f) trail.clear()
        trail.addLast(Mark(t,hand.anchor))
        val first = trail.first()
        val dt = t-first.time
        if (dt < .034f) return 0f
        val delta = hand.anchor-first.position
        val travel = (delta dot right)*sign
        if (travel < .038f || travel < .72f*delta.length()) return 0f
        val speed = travel/dt
        return if (speed in .55f..4.5f) speed else 0f
    }

    private fun inAir(t: Float, flight: Pass, receiver: HandFrame?): CoinPose {
        val u = ((t-flight.start)/flight.duration).coerceIn(0f,1f)
        val to = receiver?.landing ?: flight.destination
        // Ballistic flight, then match the moving palm during the final half.
        val lead = ease((u-.42f)/.58f)
        val target = flight.destination + (to-flight.destination)*lead
        val height = 4.905f * flight.duration * flight.duration * u*(1f-u)
        val p = flight.from
        val center = p.center + (target-p.center)*u + V.up*height
        val face = (p.face*(1f-u)+(receiver?.face ?: V.up)*u).unit()
        val axis = (p.axis*(1f-lead) + flight.axis*lead).unit()
        return CoinPose(center,face,axis,p.angle+(flight.endAngle-p.angle)*u,Trick.PASS,reverse)
    }

    fun sample(t: Float, left: HandFrame?, right: HandFrame?, horizontal: V = V(1f,0f,0f)): CoinPose? {
        fun hand(i: Int) = if (i==0) left else right
        pass?.let { flight ->
            val receiver = hand(1-owner)
            if (t-flight.start < flight.duration) return inAir(t,flight,receiver)
            owner = 1-owner
            pass = null
            trail.clear()
            held.reset()
            seen = t
            caught = t
            nextSweep = t+.18f
            palmShown = receiver?.surface?.normal?.y?.let { it>0f } == true
            lastPose = null
        }
        if (owner >= 0 && hand(owner) == null) {
            trail.clear()
            if (t-seen < .20f) return null
            reset()
        }
        if (owner < 0) {
            if (left == null && right == null) return null
            fun priority(h: HandFrame?) = when {
                h==null -> 0
                h.grip.close && h.grip.uprightFist(false) -> 4
                h.surface?.normal?.y?.let { it>0f } == true -> 3
                h.surface!=null && !h.surface.concealed -> 2
                else -> 1
            }
            owner = if (priority(left)>priority(right)) 0 else 1
        }
        val active = hand(owner) ?: return null
        val other = hand(1-owner)
        if (t-seen>.15f || t<seen) { held.reset(); trail.clear(); lastPose=null }
        seen = t
        val surface = active.surface
        if (surface?.concealed == true || active.grip.uprightFist(false)) {
            trail.clear()
            palmShown = false
            held.reset()
            lastPose = null
            return null
        }
        if (surface != null) {
            val open = surface.normal.y>0f
            if (open && !palmShown) reverse = flip()
            palmShown = open
        }
        val speed = swipe(t,active,other,horizontal)
        val previous = lastPose
        val current = held.sample(t,surface,allowToss=speed==0f)?.copy(reverse=reverse)
        lastPose = current
        // A wrist can turn slightly sideways during release. Bridge a single
        // missed palm classification without carrying a stale pose.
        val origin = current ?: previous
        if (speed>0f && origin!=null && origin.trick!=Trick.TOSS && other!=null) {
            val d = other.landing-origin.center
            val duration = (d.length()/(1.12f+.48f*speed)).coerceIn(.20f,.35f)
            val spin = (d.unit() cross V.up).unit()
            val aligned = if ((origin.axis dot spin)<0f) spin * -1f else spin
            val wraps = (origin.angle/(2f*PI.toFloat())).roundToInt()+1
            val flight = Pass(t,duration,origin,other.landing,aligned,wraps*2f*PI.toFloat())
            pass = flight
            held.reset()
            trail.clear()
            return inAir(t,flight,other)
        }
        if (current?.trick==Trick.PALM && t-caught in 0f.. .095f) {
            val bounce = .0035f*sin(PI.toFloat()*(t-caught)/.095f)
            return current.copy(center=current.center+current.face*bounce)
        }
        return current
    }
}
