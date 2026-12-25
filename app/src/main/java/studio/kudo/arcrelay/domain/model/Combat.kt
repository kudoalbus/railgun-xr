package studio.kudo.arcrelay.domain.model

import kotlin.math.*

data class V(val x: Float, val y: Float, val z: Float) {
    operator fun plus(o: V) = V(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: V) = V(x - o.x, y - o.y, z - o.z)
    operator fun times(f: Float) = V(x * f, y * f, z * f)
    infix fun dot(o: V) = x * o.x + y * o.y + z * o.z
    infix fun cross(o: V) = V(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    fun length() = sqrt(this dot this)
    fun unit() = this * (1f / max(length(), 1e-7f))
    companion object {
        val up = V(0f, 1f, 0f)
        val ahead = V(0f, 0f, -1f)
        val zero = V(0f, 0f, 0f)
    }
}

// All thresholds are in seconds or fractions of wrist-to-middle-MCP length.
class Flick {
    var armed = false
        private set
    private var since = -1f
    private var raised = -1f
    private var loaded = 0f
    private var last = -1f
    private var ready = 0f
    fun reset() {
        armed = false
        since = -1f
        raised = -1f
        last = -1f
    }
    fun charge(t: Float) = if (armed) ((t - since) / .95f).coerceIn(0f, 1f) else 0f
    fun sample(t: Float, folded: Boolean, up: Boolean, radial: Float): Float? {
        if (t - last > .15f || t < last) reset()
        last = t
        if (t < ready) return null
        if (!armed) {
            if (!folded || up) since = -1f
            else if (since < 0f) since = t
            else if (t - since >= .18f) {
                armed = true
                since = t
                loaded = radial
            }
        } else if (up && radial - loaded > .18f) {
            if (raised < 0) raised = t
            if (t - raised >= .045f) {
                val power = charge(raised)
                reset()
                ready = t + .6f
                return power
            }
        } else raised = -1f
        return null
    }
}

enum class Type(val capacity: Int) { RELAY(3), ARMOR(3), LOCK(4), CORE(1) }
data class Target(val type: Type, val home: V, var hp: Int = 1) {
    var pos = home
    val radius get() = when (type) {
        Type.CORE -> .72f
        Type.ARMOR -> .43f
        else -> .34f
    }
}
data class Arc(val start: V, val end: V, val charged: Boolean, val impact: Boolean,
               val born: Float, val chain: V? = null)
data class Release(val origin: V, val direction: V, val power: Float)
data class Launch(val hand: Int, val arc: Arc, val menu: Boolean = false)
enum class Phase { IDLE, READY, REST, PLAY, BREAK, WON, LOST }
class Combat {
    var phase = Phase.IDLE
        private set
    var clock = 0f
    var rangeClock = 0f
        private set
    var time = 90f
    var wave = 1
    var combo = 0
    var score = 0
    var shots = 0
    var hits = 0
    var banner = ""
    private var bannerUntil = 0f
    private var next = 0f
    private var lastHit = -10f
    private var previousHand = -1
    private var previousTime = -1f
    val targets = mutableListOf<Target>()
    val arcs = mutableListOf<Arc>()
    val shield get() = targets.any { it.type == Type.LOCK && it.hp > 0 }
    val finished get() = phase == Phase.WON || phase == Phase.LOST
    val live get() = targets.count { it.hp > 0 }

    val freePlay get() = phase == Phase.IDLE || phase == Phase.REST || finished
    private var bothUpSince = -1f
    private var resumePhase = Phase.READY
    private var pausedAt = 0f
    private var ignoreUntil = -1f

    private fun pause() {
        pausedAt = clock
        resumePhase = phase
        phase = Phase.REST
        bothUpSince = -1f
        previousHand = -1
        banner = ""
        arcs.clear()
    }

    private fun switchRange() {
        when (phase) {
            Phase.IDLE -> phase = Phase.READY
            Phase.REST -> {
                phase = resumePhase
                next += clock-pausedAt
                lastHit += clock-pausedAt
            }
            Phase.WON, Phase.LOST -> {
                phase = Phase.READY
                wave = 1; time = 90f; score = 0; combo = 0; shots = 0; hits = 0
                rangeClock = 0f
                lastHit = -10f
                spawn()
            }
            else -> pause()
        }
        banner = ""
        previousHand = -1
        arcs.clear()
        ignoreUntil = clock+.35f
    }

    fun restGesture(bothUp: Boolean, loaded: Boolean) {
        if (phase != Phase.PLAY || !bothUp || loaded) {
            bothUpSince = -1f
        } else if (bothUpSince < 0f) {
            bothUpSince = clock
        } else if (clock - bothUpSince >= .75f) {
            pause()
        }
    }

    init { spawn() }

    private fun spawn() {
        targets.clear()
        when (wave) {
            1 -> for (i in -1..1) targets += Target(Type.RELAY, V(i * 1.32f, if (i == 0) .2f else -.22f, -4.5f))
            2 -> for (i in -1..1) {
                targets += Target(Type.ARMOR, V(i * 1.55f, -.12f, -4.15f), 2)
                targets += Target(Type.RELAY, V(i * 2.1f, .06f, -5.8f))
            }
            3 -> {
                targets += Target(Type.CORE, V(0f, .08f, -6f), 6)
                for (i in 0..3) targets += Target(Type.LOCK, V.zero)
            }
        }
        animate()
    }

    private fun animate() {
        targets.forEachIndexed { i, a ->
            a.pos = when (wave) {
                1 -> a.home + V(0f, sin(rangeClock * 1.4f + i) * .09f, 0f)
                2 -> a.home + V(sin(rangeClock * 1.3f) * -a.home.z * .12f,
                    sin(rangeClock * 1.6f + i / 2) * .21f, 0f)
                else -> if (i == 0) a.home else {
                    val angle = rangeClock * .44f + (i - 1) * 1.5707963f
                    V(cos(angle) * 1.7f, sin(angle) * .98f + .1f, -4.85f)
                }
            }
        }
    }

    fun step(dt: Float, input: Boolean) {
        clock += dt
        if (!freePlay && (input || phase != Phase.PLAY)) rangeClock += dt
        arcs.removeAll { clock - it.born >= 2.5f }
        if (clock >= bannerUntil) banner = ""
        if (phase == Phase.BREAK && clock >= next) {
            wave++
            spawn()
            phase = Phase.PLAY
        }
        if (phase == Phase.PLAY && input) {
            time = max(0f, time - dt)
            if (time == 0f) { phase = Phase.LOST; next = clock + 1f }
            if (clock - lastHit > 3.5f) combo = 0
        }
        if (phase == Phase.READY || phase == Phase.PLAY && input) animate()
    }

    // Sphere vs ray in metres, with an extra two degrees of aim assistance.
    private fun along(a: Target, origin: V, dir: V): Float {
        val v = a.pos - origin
        val d = v dot dir
        if (d !in .1f..10f) return Float.POSITIVE_INFINITY
        return if ((v - dir * d).length() <= a.radius + .035f * d) d else Float.POSITIVE_INFINITY
    }
    fun aim(origin: V, dir: V) = targets.filter { it.hp > 0 }
        .minByOrNull { along(it, origin, dir) }?.takeIf { along(it, origin, dir).isFinite() }

    // Sample both hands before resolving either shot. A second release may be
    // reported a few tracking frames later, even when the player fires together.
    fun volley(left: Release?, right: Release?, menu: RangeMenu): List<Launch> {
        if (left == null && right == null || clock < ignoreUntil) return emptyList()
        // Resolve the menu before either damage ray. Never turn the second
        // hand into a stray shot or let a simultaneous volley toggle twice.
        val lHit = left?.let(menu::hit)
        val rHit = right?.let(menu::hit)
        if (lHit != null || rHit != null) {
            if (finished && clock < next) return emptyList()
            switchRange()
            val hand = if (lHit != null) 0 else 1
            val ray = if (hand == 0) left!! else right!!
            val arc = Arc(ray.origin,lHit ?: rHit!!,false,true,clock)
            append(arc)
            return listOf(Launch(hand,arc,menu=true))
        }
        val launches = ArrayList<Launch>(2)
        if (phase == Phase.IDLE || phase == Phase.REST) {
            fun practice(hand: Int, ray: Release) {
                val arc = Arc(ray.origin,ray.origin+ray.direction*9.5f,ray.power>=1f,false,clock)
                append(arc)
                launches += Launch(hand,arc)
            }
            if (left != null) practice(0,left)
            if (right != null) practice(1,right)
            return launches
        }
        val rightTarget = right?.let { aim(it.origin,it.direction) }
        fun release(hand: Int, r: Release, target: Target?) {
            val paired = previousHand == 1-hand && clock-previousTime <= .12f
            if (finished || phase == Phase.BREAK || paired && target?.hp == 0) {
                if (!paired) return
                // The other hand already cleared this target or ended the wave.
                // Preserve the trajectory without awarding the same kill twice.
                val end = target?.pos ?: (r.origin+r.direction*9.5f)
                append(Arc(r.origin,end,r.power>=1f,target!=null,clock))
                shots++
            } else {
                shoot(r.origin,r.direction,r.power)
            }
            launches += Launch(hand,arcs.last())
            previousHand = hand
            previousTime = clock
        }
        if (left != null) release(0,left,null)
        if (right != null) release(1,right,rightTarget)
        return launches
    }

    private fun append(arc: Arc) {
        if (arcs.size == 10) arcs.removeAt(0)
        arcs += arc
    }

    fun shoot(origin: V, dir: V, power: Float) {
        if (phase != Phase.READY && phase != Phase.PLAY) return
        phase = Phase.PLAY
        shots++
        val full = power >= 1f
        val line = targets.filter { it.hp > 0 && along(it, origin, dir).isFinite() }
            .sortedBy { along(it, origin, dir) }
        val first = line.firstOrNull()
        var end = origin + dir * 9.5f
        var chain: V? = null
        var count = 0
        bannerUntil = clock + .85f
        fun strike(a: Target, damage: Int) {
            a.hp = max(0, a.hp - damage)
            count++
            score += (if (a.hp == 0) 150 else 60) * (10 + min(combo, 10)) / 10
        }
        val locked = shield
        if (first == null) {
            banner = "脱靶"
            combo = 0
        } else {
            end = first.pos
            if (locked && first.type == Type.CORE) {
                banner = "护盾生效  ·  先击破四枚卫星"
                combo = 0
            } else {
                for (a in line) {
                    if (locked && a.type == Type.CORE) break
                    strike(a, if (full) 2 else 1)
                    end = a.pos
                    if (!full) break
                }
                if (!full && first.type == Type.RELAY) {
                    val other = targets.filter { it.hp > 0 && it.type == Type.RELAY }
                        .minByOrNull { (it.pos - end).length() }
                    if (other != null && (other.pos - end).length() < 2.45f) {
                        chain = other.pos
                        strike(other, 1)
                    }
                }
                lastHit = clock
                combo += count
                hits++
                banner = when {
                    locked && !shield -> "护盾解除  ·  攻击红色核心"
                    chain != null -> "连锁放电  ×2"
                    count > 1 -> "贯穿  ×$count"
                    full -> "满载命中"
                    else -> "命中"
                }
            }
        }
        append(Arc(origin, end, full, count > 0, clock, chain))
        if (live == 0) {
            phase = if (wave == 3) Phase.WON else Phase.BREAK
            next = clock + 1.35f
            if (phase == Phase.WON) score += time.toInt() * 10
        }
    }
}
