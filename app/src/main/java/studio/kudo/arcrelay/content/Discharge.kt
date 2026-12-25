package studio.kudo.arcrelay.content

import android.graphics.Bitmap
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import studio.kudo.arcrelay.domain.model.*
import kotlin.math.*

private fun gradient(bloom: Boolean): TextureResource {
    val pixels = IntArray(256*32) { ArcLight.pixel(it%256,it/256,bloom) }
    return TextureResource.create(Bitmap.createBitmap(pixels,256,32,Bitmap.Config.ARGB_8888))
}

private class Ribbons(private val owner: Entity, private val name: String,
                      blend: BlendingMode, color: Color4 = Color4.WHITE,
                      texture: TextureResource? = null) {
    val geo = Geometry()
    private val ink = UnlitMaterial.create(blend).apply {
        setBaseColor(color)
        setCullingMode(MaterialCullingMode.NONE)
        if (texture != null) setBaseColorTexture(texture)
        if (blend != BlendingMode.OPAQUE) setDepthWrite(false)
    }
    private var mesh: MeshResource? = null
    private var model: ModelEntity? = null
    fun publish() {
        if (geo.points.isEmpty()) { model?.enabled = false; return }
        val m = mesh
        if (m == null) {
            val created = geo.mesh(name)
            mesh = created
            model = ModelEntity(created,ink).also { owner.addChild(it) }
        } else {
            m.replaceWithMeshModel(geo.model(),null)
            model?.enabled = true
        }
        geo.clear()
    }
}

internal class Discharge(parent: Entity) {
    private val core = Ribbons(parent,"arc-plasma",BlendingMode.TRANSPARENT,texture=gradient(false))
    private val glow = Ribbons(parent,"arc-scatter",BlendingMode.ADD,texture=gradient(true))
    private val sight = Ribbons(parent,"aim",BlendingMode.OPAQUE,Color4(.68f,.94f,1f,1f))
    private val lock = Ribbons(parent,"lock",BlendingMode.OPAQUE,Color4(1f,.56f,.14f,1f))
    private var eye = V.zero
    fun start(view: V) { eye = view }

    // Camera-facing connected cross-sections avoid bright overlaps or open
    // seams at the elbows. Half-width includes the transparent blue fringe.
    private fun stroke(path: List<V>, width: Float, gain: Float, taper: Float = 1f,
                       flare: Boolean = true) {
        if (gain < .03f || path.size<2) return
        var last = V.zero
        for (i in path.indices) {
            val u = i.toFloat()/path.lastIndex
            val p = path[i]
            val tangent = path[min(i+1,path.lastIndex)]-path[max(0,i-1)]
            var side = (tangent cross (eye-p)).unit()
            if ((side dot last)<0f) side = side * -1f
            if ((side dot side)<.5f) side = last
            last = side
            val offset = side*(width*ArcLight.WIDTH_SCALE*(1f+(taper-1f)*u))
            core.geo.ribbon(p,offset,gain,i==0)
            if (flare) glow.geo.ribbon(p,offset*2.9f,gain,i==0)
        }
    }

    private fun basis(z: V) = ((if (abs(z.y)<.94f) V.up else V.ahead) cross z).unit()

    fun sight(center: V, r: Float, charge: Float, locked: Boolean, time: Float) {
        val z = (eye-center).unit()
        val x = basis(z)
        val y = z cross x
        fun at(i: Int): V {
            val a = i * TAU/32 + time*.32f
            return center + (x*cos(a)+y*sin(a))*r
        }
        for (i in 0..31) if (i%8 < 5 || i < 32*charge) {
            val hot = i < charge*32
            val geo = if (hot) lock.geo else sight.geo
            geo.strip(at(i),at(i+1),if (hot) .012f else .007f,eye)
        }
        if (locked) {
            for (i in 0..3) {
                val v = at(i*8)-center
                sight.geo.strip(center+v*1.18f,center+v*1.42f,.011f,eye,.4f)
            }
        }
    }

    // Short crawling filaments confined to the edge of the loaded token.
    fun charge(center: V, power: Float, time: Float) {
        val z = (eye-center).unit()
        val x = basis(z)
        val y = z cross x
        val seed = floor(time*18f)
        repeat(if (power>.7f) 3 else 2) { i ->
            val path = List(8) { j ->
                val u = j/7f
                val theta = i*2.4f+time*3f+u*(.62f+power*.48f)
                val radius = .017f+sin(u*TAU*.5f)*(.004f+.004f*power+.002f*sin(j*4f+seed+i))
                center + (x*cos(theta)+y*sin(theta))*radius
            }
            stroke(path,.0028f+.002f*power,.76f+.24f*power,.2f)
        }
    }

    // An open curl blooms sideways from the release point, then breaks into
    // hairlines. Its radius stays independent of target distance.
    private fun snap(origin: V, age: Float, full: Boolean, seed: Float) {
        val u = age/.265f
        if (u >= 1f) return
        val z = (eye-origin).unit()
        val x = basis(z)
        val y = z cross x
        val phase = floor(age*32f)
        val size = (.062f+.12f*sqrt(u)) * if (full) 1.22f else 1f
        repeat(if (full) 5 else 4) { i ->
            val a = seed + i*2.4f
            val path = List(15) { j ->
                val t = j/14f
                val angle = a+(if (i%2==0) 1f else -1f)*t*(1.25f+.7f*sin(a))+.24f*sin(t*8f)
                val r = .008f+size*t*(.84f+.12f*sin(a*2f)+.08f*sin(j*2.57f+phase))
                origin+(x*cos(angle)+y*sin(angle))*r-z*(.049f*t)
            }
            stroke(path,.012f*(1f-.55f*u),1f-u*u,.045f)
            val p = path[7]
            val branch = (x*cos(a-.9f)+y*sin(a-.9f))*size*.44f
            stroke(listOf(p,p+branch*.45f+y*.006f,p+branch*.68f,p+branch),.004f,1f-u,.06f,false)
        }
    }

    private fun bolt(a: V, b: V, age: Float, full: Boolean, seed: Float) {
        val d = b-a
        val length = d.length()
        if (length<.012f) return
        val axis = d.unit()
        val x = basis(axis)
        val y = axis cross x
        val tick = floor(age * 24f)
        val phase = seed+tick*1.31f
        val life = (1f-age/2.5f).coerceIn(0f,1f)
        val flash = exp(-age*6.2f)
        val gain = min(1f,1.5f*flash+.42f*life*life)
        if (gain < .03f) return
        val w = (if (full) .071f else .049f)*(.26f*life+.94f*flash)
        val amp = min(.155f,length*.048f)*(.4f+.6f*flash)
        val steps = if (age<.42f) 36 else 17
        val path = List(steps+1) { i ->
            val t = i.toFloat()/steps
            val angle = t*12f+phase
            val side = sin(angle)+.36f*sin(2.7f*angle)+.16f*sin(i*8.1f+phase)
            val bend = cos(angle*1.23f)+.22f*sin(i*4f+phase)
            a + d*t + (x*side+y*bend)*(amp*sin(t*TAU*.5f))
        }
        stroke(path,w*.47f,gain,2.65f,age<.54f)
        if (age>.37f) return
        // A second faster streamer separates from the curved main arc.
        val spiral = List(23) { i ->
            val t = i/22f
            val angle = t*17f-phase
            a+d*t+(x*sin(angle)+y*cos(angle))*(amp*.63f*sin(t*TAU*.5f))
        }
        stroke(spiral,w*.38f,1f-age/.37f,.24f)
        for (i in 3 until steps step 6) {
            val start = path[i]
            val angle = i*2.39f+phase
            val out = x*cos(angle)+y*sin(angle)
            val across = axis cross out
            val twig = List(8) { j ->
                val u = j/7f
                start + (out*(u*2.25f)+axis*(u*2f)+across*(sin(u*7f)*.38f+.13f*sin(j*4f)))*amp
            }
            stroke(twig,w*.36f,1f-age/.37f,.04f)
            val fork = twig[3]
            stroke(listOf(fork,fork+(across+axis)*amp*.54f,fork+(across+out*.47f)*amp),
                w*.19f,1f-age/.37f,.05f,false)
        }
    }

    fun draw(game: Combat) {
        for (arc in game.arcs) {
            val age = game.clock-arc.born
            val t = min(1f,age/.085f)
            val p = arc.start+(arc.end-arc.start)*t
            snap(arc.start,age,arc.charged,arc.born*99f)
            bolt(arc.start,p,age,arc.charged,arc.born*99f)
            if (t==1f) arc.chain?.let { bolt(arc.end,it,age-.085f,false,arc.born*77f) }
            if (arc.impact && age in .085f.. .43f) {
                val k=(age-.085f)/.345f
                for (i in 0..11) {
                    val a=i*2.39996f+arc.born
                    val dir=V(cos(a),sin(a),sin(3*a)*.6f)
                    val edge=p+dir*(.09f+k*(.42f+.09f*(i%5)))-V.up*(k*k*.4f)
                    stroke(listOf(edge,edge+dir*(.27f*(1f-k))),.048f*(1f-k),1f-k*k,.02f)
                }
            }
        }
        core.publish(); glow.publish(); sight.publish(); lock.publish()
    }
}
