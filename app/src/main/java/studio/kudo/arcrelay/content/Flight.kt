package studio.kudo.arcrelay.content

import studio.kudo.arcrelay.domain.model.*

import studio.kudo.arcrelay.ui.HudUiState
import android.os.SystemClock
import android.util.Log
import com.pico.spatial.core.ecs.Component
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.EntityQueryCondition
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.SceneUpdateContext
import com.pico.spatial.core.ecs.System
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.tracking.DataProvider
import com.pico.spatial.tracking.controller.ControllerActionData
import com.pico.spatial.tracking.controller.ControllerPose
import com.pico.spatial.tracking.controller.ControllerTrackingData
import com.pico.spatial.tracking.controller.ControllerTrackingProvider
import com.pico.spatial.tracking.hand.HandJoint
import com.pico.spatial.tracking.hand.HandPose
import com.pico.spatial.tracking.hand.HandTrackingData
import com.pico.spatial.tracking.hand.HandTrackingProvider
import com.pico.spatial.tracking.hand.HandJoint.Index.WRIST
import com.pico.spatial.tracking.hand.HandJoint.Index.THUMB_PROXIMAL
import com.pico.spatial.tracking.hand.HandJoint.Index.THUMB_DISTAL
import com.pico.spatial.tracking.hand.HandJoint.Index.THUMB_TIP
import com.pico.spatial.tracking.hand.HandJoint.Index.INDEX_PROXIMAL
import com.pico.spatial.tracking.hand.HandJoint.Index.INDEX_INTERMEDIATE
import com.pico.spatial.tracking.hand.HandJoint.Index.INDEX_TIP
import com.pico.spatial.tracking.hand.HandJoint.Index.MIDDLE_PROXIMAL
import com.pico.spatial.tracking.hand.HandJoint.Index.MIDDLE_INTERMEDIATE
import com.pico.spatial.tracking.hand.HandJoint.Index.MIDDLE_TIP
import com.pico.spatial.tracking.hand.HandJoint.Index.RING_PROXIMAL
import com.pico.spatial.tracking.hand.HandJoint.Index.RING_INTERMEDIATE
import com.pico.spatial.tracking.hand.HandJoint.Index.RING_TIP
import com.pico.spatial.tracking.hand.HandJoint.Index.LITTLE_PROXIMAL
import com.pico.spatial.tracking.hand.HandJoint.Index.LITTLE_INTERMEDIATE
import com.pico.spatial.tracking.hand.HandJoint.Index.LITTLE_TIP
import com.pico.spatial.tracking.hmd.HMDTrackingProvider
import kotlin.math.*

internal class Sensors {
    val head = HMDTrackingProvider()
    val hands = HandTrackingProvider()
    val pads = ControllerTrackingProvider()
    @Volatile var actions: ControllerActionData? = null
    @Volatile var lastHand = -1000L
    @Volatile var lastPad = -1000L
    private val triggers = ControllerTrackingProvider.ControllerActionListener { actions = it }
    private val handPulse = DataProvider.DataListener<HandTrackingData> { lastHand = SystemClock.elapsedRealtime() }
    private val padPulse = DataProvider.DataListener<ControllerTrackingData> { lastPad = SystemClock.elapsedRealtime() }
    var active = false
    var permission = false
    fun start(allowed: Boolean) {
        if (active) return
        permission = allowed
        active = true
        head.start()
        if (allowed) { hands.addListener(handPulse); hands.start() }
        pads.addListener(padPulse)
        pads.addControllerActionListener(triggers)
        pads.start()
        Log.i("ArcRelay","sensors started, permission=$allowed")
    }
    fun stop() {
        if (!active) return
        active = false
        pads.removeControllerActionListener(triggers)
        pads.removeListener(padPulse)
        pads.stop()
        if (permission) { hands.removeListener(handPulse); hands.stop() }
        head.stop()
        lastHand = -1000L; lastPad = -1000L; actions = null
    }
}

class FlightSystem : System() {
    override fun update(context: SceneUpdateContext) {
        context.scene.queryEntity(EntityQueryCondition.hasComponent(Flight::class.java)).forEach {
            it.components[Flight::class.java]?.runFrame(context.deltaTime)
        }
    }
}

internal class Flight(
    val root: Entity, val stage: Entity, private val sensors: Sensors, art: Artwork, private val menu: RangeMenu,
    record: Int, private val save: (Int) -> Unit, private val publish: (HudUiState) -> Unit,
    private val sound: (Int) -> Unit
) : Component() {
    private val game = Combat()
    private val ink = palette()
    private val arcs = Discharge(stage)
    private val pilots = List(2) { Pilot() }
    private val magic = SharedCoin()
    private var padOwner = 1
    private var concealed = false
    private val upturned = BooleanArray(2)
    private var menuLocked = false
    private val tricks = arrayOfNulls<Trick>(2)
    // Removing the last ModelEntity can close its native mesh. Keep every
    // instance attached for the life of the stage, including across replays.
    private val pool = Type.entries.associateWith { type ->
        val mesh = drone(type)
        List(type.capacity) {
            ModelEntity(mesh,ink).also { stage.addChild(it); it.enabled = false }
        }
    }
    private val models = mutableListOf<ModelEntity>()
    private var shown = 0
    private var high = record
    private var calibrated = false
    private var frames = 0
    private var lastBoard = -1f
    private var eye = V.zero
    private val flying = arrayOfNulls<Arc>(2)
    private val tokens: List<ModelEntity>
    private val shieldRing: ModelEntity

    init {
        val metal = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
            setBaseColor(Color4(.81f,.81f,.81f,1f))
            setOpacity(1f)
            setCullingMode(MaterialCullingMode.NONE)
            setDepthTest(true)
            setDepthWrite(true)
            setRoughness(.35f); setMetallic(.67f)
            setEmissiveColor(Color4(.074f,.074f,.074f,1f))
        }
        val coin = MeshResource.createWithMeshModel(art.token, null, "arc-token")
        tokens = List(2) { ModelEntity(coin,metal).also { stage.addChild(it); it.enabled = false } }
        shieldRing = ModelEntity(Geometry().apply {
            repeat(12) {
                band(.97f,1.01f,0f,0f,15,it*TAU/12,.44f,6)
                band(1.05f,1.09f,0f,0f,10,it*TAU/12,.14f,2)
            }
        }.mesh("magnetic-lock"),ink).also {
            it.pose.setPosition(Vector3(0f,.08f,-5.92f))
            stage.addChild(it); it.enabled = false
        }
        Log.i("ArcRelay","passthrough only, menu=${menu.center} button=${2*menu.halfWidth}x${2*menu.halfHeight}")
    }

    private fun syncDrones() {
        if (shown != game.wave || models.size != game.targets.size) {
            models.forEach { it.enabled = false }
            val used = IntArray(Type.entries.size)
            models.clear()
            for (a in game.targets) {
                val m = pool.getValue(a.type)[used[a.type.ordinal]++]
                m.pose.setScaleVector(Vector3(a.radius))
                models.add(m)
            }
            shown = game.wave
        }
        val visible = !game.freePlay
        game.targets.forEachIndexed { i,a ->
            val m = models[i]
            m.enabled = visible && a.hp > 0
            if (visible && a.hp > 0) {
                m.pose.setPosition(a.pos.vec())
                m.pose.setEulerAngles(EulerAngles(0f, -a.pos.x * 10f,
                    game.rangeClock * (if (i%2==0) 28f else -35f) + 32f*i))
            }
        }
        shieldRing.enabled = visible && game.shield
        if (visible && game.shield) shieldRing.pose.setEulerAngles(EulerAngles(0f,0f,-game.rangeClock*40f))
    }

    private fun hand(i: Int, h: HandPose): HandFrame? {
        val joints = arrayOfNulls<V>(HandJoint.Index.values().size)
        fun p(j: HandJoint.Index): V = joints[j.ordinal] ?: stage.convertPositionFrom(h[j].position,null)
            .point().also { joints[j.ordinal] = it }
        val data = grip(p(WRIST),p(THUMB_TIP),p(THUMB_PROXIMAL),p(THUMB_DISTAL),
            p(INDEX_INTERMEDIATE),p(INDEX_PROXIMAL),p(MIDDLE_PROXIMAL),p(LITTLE_PROXIMAL),
            listOf(p(MIDDLE_TIP),p(RING_TIP),p(LITTLE_TIP)))
        if (data == null) return null
        val open = if (!game.freePlay && (data.close || game.phase == Phase.BREAK)) null else
            palm(i==0,p(WRIST),data,
                listOf(p(INDEX_PROXIMAL),p(MIDDLE_PROXIMAL),p(RING_PROXIMAL),p(LITTLE_PROXIMAL)),
                listOf(p(INDEX_INTERMEDIATE),p(MIDDLE_INTERMEDIATE),p(RING_INTERMEDIATE),p(LITTLE_INTERMEDIATE)),
                listOf(p(INDEX_TIP),p(MIDDLE_TIP),p(RING_TIP),p(LITTLE_TIP)))
        val anchor = p(WRIST)*.45f+p(MIDDLE_PROXIMAL)*.55f
        return HandFrame(data,open,anchor)
    }

    private fun playCoin(i: Int, pose: CoinPose) {
        val token = tokens[i]
        val n = pose.face
        // Align the original GLB's +Z face to the hand before rotating about a world-space axle.
        val align = Quat(-n.y,n.x,0f,1f+n.z).normalize()
        val spin = Quat(pose.axis.vec(),pose.angle)
        token.enabled = true
        val face = if (pose.reverse) align*Quat(1f,0f,0f,0f) else align
        token.pose.setPosition(pose.center.vec()).setQuaternion(spin*face)
        if (tricks[i] != pose.trick) {
            Log.i("ArcRelay","hand=$i coin=${pose.trick} reverse=${pose.reverse}")
            if (pose.trick == Trick.TOSS || pose.trick == Trick.PASS ||
                (tricks[i] == Trick.TOSS && pose.trick == Trick.PALM)) sound(0)
        }
        tricks[i] = pose.trick
    }

    private fun input(i: Int, h: HandFrame?, ctl: ControllerPose?, down: Boolean, idle: CoinPose?) {
        val pilot = pilots[i]
        upturned[i] = (h?.surface?.normal?.y ?: 0f) > .65f
        if (game.freePlay && magic.owner == i && idle != null) {
            pilot.relax()
            playCoin(i,idle)
            return
        }
        if (h != null) {
            val loaded = pilot.coin
            if ((game.freePlay && (i != magic.owner || h.surface?.concealed == true)) || upturned[i]) pilot.relax()
            else pilot.hand(game.clock,h.grip,standby=game.freePlay)
            if (!loaded && pilot.coin) sound(0)
        } else {
            if (ctl != null && ctl.position != Vector3.ZERO && (!game.freePlay || idle==null && i==padOwner)) {
                val p = stage.convertPositionFrom(ctl.position,null).point()
                val rot = stage.convertRotationFrom(ctl.rotation,null)
                val dir = rot.rotateVector(V.ahead.vec()).point().unit()
                pilot.pad(game.clock,p+dir*.095f,dir,down)
            } else pilot.reset()
        }
        tricks[i] = null

        val token = tokens[i]
        token.enabled = pilot.coin
        if (!pilot.valid) return
        val a = pilot.origin
        val d = pilot.aim
        if (pilot.coin) {
            val yaw = atan2(-d.x,-d.z)
            val pitch = asin(d.y.coerceIn(-1f,1f))
            val rot = Quat(Vector3(0f,1f,0f),yaw)*Quat(Vector3(1f,0f,0f),pitch)
            val side = rot.conjugate().rotateVector(pilot.up.vec())
            token.pose.setPosition(a.vec()).setQuaternion(rot*Quat(Vector3(0f,0f,1f),atan2(-side.x,side.y)))
            arcs.charge(a,pilot.power,game.clock)
            val onPanel = menu.project(a,d)
            if (onPanel != null) {
                val locked = menu.onButton(onPanel)
                menuLocked = menuLocked || locked
                // Bias toward the eyes to keep the reticle in front of the panel.
                arcs.sight(onPanel+(eye-onPanel).unit()*.024f,
                    min(.041f,menu.halfHeight*.52f),pilot.power,locked,game.clock)
            } else if (d.z < -.12f) {
                val target = if (game.freePlay) null else game.aim(a,d)
                val dist = when {
                    game.freePlay -> ((RangeMenu.POSITION.z-a.z)/d.z).coerceIn(.4f,4f)
                    target == null -> 3.25f
                    else -> ((target.pos-a) dot d) - target.radius*.5f
                }
                arcs.sight(a+d*dist,.025f*dist,pilot.power,target!=null,game.clock)
            }
        }
    }

    private fun fireBoth(pad: Boolean) {
        fun release(i: Int): Release? = pilots[i].run {
            fired?.let { Release(origin,aim,it) }
        }
        val left = release(0)
        val right = release(1)
        if (left == null && right == null) return
        val oldPhase = game.phase
        val launches = game.volley(left,right,menu)
        for ((hand,arc,button) in launches) {
            if (button) {
                pilots.forEach { it.reset() }
                magic.reset()
                tokens.forEach { it.enabled = false }
                tricks.fill(null)
                flying.fill(null)
                menuLocked = false
                Log.i("ArcRelay","menu hit side=$hand $oldPhase -> ${game.phase} wave=${game.wave} remaining=${game.time}")
            }
            flying[hand] = arc
            sound(if (arc.impact) 2 else 1)
            if (!button) Log.i("ArcRelay","shot input=${if (pad) "controller" else "hand"} side=$hand simultaneous=${launches.size==2} phase=${game.phase} wave=${game.wave} hits=${game.hits} score=${game.score}")
        }
    }

    private fun hud(hasInput: Boolean, pad: Boolean) {
        val loaded = pilots.any { it.coin }
        val power = (pilots.maxOf { it.power }*10).toInt()
        val core = game.targets.firstOrNull { it.type==Type.CORE }
        val hint = when {
            !hasInput && !sensors.permission -> "请允许手部追踪，或连接手柄"
            !hasInput -> "将手抬至视野内    ·    也可使用手柄"
            menuLocked -> if (pad) "已瞄准按钮    ·    按下并松开扳机" else "已瞄准按钮    ·    竖起拇指发射"
            game.finished -> "命中 ${game.hits} / ${game.shots}    ·    射击右侧按钮再来一局"
            game.freePlay && pad -> "瞄准右侧按钮，按下并松开扳机"
            game.freePlay && loaded -> "瞄准右侧按钮，竖起拇指发射"
            game.freePlay && Trick.TOSS in tricks -> "保持掌心朝上接币    ·    竖握拳瞄准"
            game.freePlay && concealed -> "已藏币    ·    翻掌摊开，看看是哪一面"
            game.freePlay && Trick.PASS in tricks -> "摊开另一只手接币"
            game.freePlay && Trick.ROLL in tricks -> "手背朝上握紧藏币    ·    朝另一手快划传币"
            game.freePlay && Trick.PALM in tricks -> "轻抬抛币    ·    朝另一手快划传币    ·    竖握拳瞄准"
            game.freePlay -> "摊掌亮币    ·    手背朝上滚币    ·    竖握拳瞄准"
            game.phase == Phase.BREAK -> "区域清空   /   下一波即将接入"
            game.banner.isNotEmpty() -> game.banner
            game.phase == Phase.READY && pad -> "扳机按住蓄力，松开发射"
            game.phase == Phase.READY -> "双手可齐射    ·    第一发开始计时"
            game.wave == 2 -> "蓄力 0.95 秒，贯穿橙色装甲和后排"
            game.shield -> "先击破四枚紫色卫星，解除护盾"
            core != null -> "红色核心   HP ${core.hp} / 6    ·    满蓄双倍伤害"
            else -> "蓝靶可连锁    ·    射击右侧按钮暂停"
        }
        publish(HudUiState(game.phase,game.wave,game.live,game.score,game.combo,ceil(game.time).toInt(),
            hint,power,high,loaded,menuLocked))
    }

    fun runFrame(dt: Float) {
        if (!sensors.active) { pilots.forEach { it.reset() }; magic.reset(); return }
        val hmd = sensors.head.latestData.hmdPose
        if (!calibrated && sensors.head.state == DataProvider.State.STARTED && hmd.position != Vector3.ZERO) {
            val front = root.convertRotationFrom(hmd.rotation,null).rotateVector(V.ahead.vec())
            val yaw = atan2(-front.x,-front.z)
            stage.pose.setPosition(root.convertPositionFrom(hmd.position,null))
                .setQuaternion(Quat(Vector3(0f,1f,0f),yaw))
            calibrated = true
            Log.i("ArcRelay","stage aligned")
        }
        eye = if (calibrated) stage.convertPositionFrom(hmd.position,null).point() else V.zero
        val now = SystemClock.elapsedRealtime()
        val hands = if (now-sensors.lastHand < 150) sensors.hands.latestData else null
        val pads = if (now-sensors.lastPad < 200) sensors.pads.latestData else null
        val keys = sensors.actions
        val previous = pilots.any { it.valid }
        val oldPhase = game.phase
        val wasLocked = menuLocked
        menuLocked = false
        game.step(dt.coerceIn(0f,.1f),previous)
        arcs.start(eye)
        // A resting controller must not equip a weapon on the other hand.
        val padsOnly = if (hands?.left == null && hands?.right == null) pads else null
        val left = hands?.left?.let { hand(0,it) }
        val right = hands?.right?.let { hand(1,it) }
        val before = magic.owner
        val idle = if (game.freePlay) {
            val front = stage.convertRotationFrom(hmd.rotation,null).rotateVector(V.ahead.vec()).point()
            val side = (front cross V.up).unit()
            magic.sample(game.clock,left,right,if (side.length()>.9f) side else V(1f,0f,0f))
        } else {
            if (before>=0) magic.reset()
            null
        }
        if (before>=0 && magic.owner==1-before && tricks[before]==Trick.PASS) {
            sound(0)
            Log.i("ArcRelay","pass caught hand=${magic.owner}")
        }
        val holder = when(magic.owner) { 0 -> left; 1 -> right; else -> null }
        val hidden = game.freePlay && holder?.surface?.concealed==true && idle==null
        if (hidden && !concealed) Log.i("ArcRelay","hand=${magic.owner} coin=HIDDEN")
        concealed = hidden
        val downL = keys?.left?.triggerPressed==true
        val downR = keys?.right?.triggerPressed==true
        if (game.freePlay && padsOnly!=null) {
            if (padsOnly.right==null || downL && !downR) padOwner=0
            else if (padsOnly.left==null || downR && !downL) padOwner=1
        }
        input(0,left,padsOnly?.left,downL,idle)
        input(1,right,padsOnly?.right,downR,idle)
        game.restGesture(upturned.all { it },pilots.any { it.coin })
        fireBoth(padsOnly!=null)
        val active = pilots.any { it.valid }
        if (game.finished && game.score > high) { high=game.score; save(high) }
        flying.forEachIndexed { index, shot ->
            if (shot != null) {
                val progress = (game.clock-shot.born)/.085f
                if (progress >= 1f) flying[index] = null
                else {
                    val token = tokens[index]
                    if (game.freePlay) tokens[1-index].enabled = false
                    token.enabled = true
                    token.pose.setPosition((shot.start+(shot.end-shot.start)*progress).vec())
                        .setEulerAngles(EulerAngles(720f*progress,25f,0f))
                }
            }
        }
        syncDrones()
        arcs.draw(game)
        if (game.clock-lastBoard >= .07f || active != previous || oldPhase!=game.phase || wasLocked!=menuLocked) {
            hud(active,hands?.left==null && hands?.right==null)
            lastBoard = game.clock
        }
        if (++frames==1 || frames%600==0) Log.i("ArcRelay","frames=$frames active=$active head=${sensors.head.state} hands=${sensors.hands.state} phase=${game.phase} wave=${game.wave}")
    }
}
