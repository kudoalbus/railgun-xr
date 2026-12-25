package studio.kudo.arcrelay.content

import studio.kudo.arcrelay.domain.model.*

import android.content.Context
import android.graphics.Bitmap

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

internal fun V.vec() = Vector3(x, y, z)
internal fun Vector3.point() = V(x, y, z)
internal val Entity.pose get() = components[TransformComponent::class.java]!!
internal const val TAU = 6.2831853f

internal class Artwork(val token: MeshModel) {
    companion object {
        fun read(context: Context): Artwork {
            val bytes = context.assets.open("token.bin").use { it.readBytes() }
            val data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val n = data.int
            val count = data.int
            fun vectors() = List(n) { Vector3(data.float, data.float, data.float) }
            val vertices = vectors().toMutableList()
            val normals = vectors().toMutableList()
            val indices = MutableList(count) { data.int }
            // A closed insert sits under the two embossed shells. The shallowest
            // recessed metal is 0.77 mm above the midplane on both sides.
            val sides = 96
            fun add(p: Vector3, normal: Vector3): Int {
                vertices.add(p)
                normals.add(normal)
                return vertices.lastIndex
            }
            val front = add(Vector3(0f,0f,.0006f),Vector3(0f,0f,1f))
            val back = add(Vector3(0f,0f,-.0006f),Vector3(0f,0f,-1f))
            val first = vertices.size
            repeat(sides) {
                val angle = TAU*it/sides
                val x = cos(angle); val y = sin(angle)
                val a = Vector3(x*.01785f,y*.01785f,.0006f)
                val b = Vector3(x*.01785f,y*.01785f,-.0006f)
                add(a,Vector3(0f,0f,1f)); add(b,Vector3(0f,0f,-1f))
                add(a,Vector3(x,y,0f)); add(b,Vector3(x,y,0f))
                val i = first+4*it
                val j = first+4*((it+1)%sides)
                indices.addAll(listOf(front,i,j,back,j+1,i+1,
                    i+2,i+3,j+2,j+2,i+3,j+3))
            }

            return Artwork(MeshModel(vertices, indices, normals))
        }
    }
}

// Flat-painted bevels use per-face palette coordinates. This gives the small
// machines legible graphic shapes without a lighting pass for every facet.
internal class Geometry {
    val points = ArrayList<Vector3>()
    private val tris = ArrayList<Int>()
    private val uv = ArrayList<Vector2>()
    fun clear() { points.clear(); tris.clear(); uv.clear() }
    fun model() = MeshModel(points, tris, uv0 = uv.ifEmpty { null })
    fun mesh(name: String) = MeshResource.createWithMeshModel(model(), null, name)
    fun quad(a: V, b: V, c: V, d: V, shade: Int = -1) {
        val n = points.size
        points.add(a.vec()); points.add(b.vec()); points.add(c.vec()); points.add(d.vec())
        tris.add(n); tris.add(n+1); tris.add(n+2)
        tris.add(n); tris.add(n+2); tris.add(n+3)
        if (shade >= 0) repeat(4) { uv.add(Vector2((shade + .5f) / 16f, .5f)) }
    }
    fun strip(a: V, b: V, width: Float, eye: V, taper: Float = 1f) {
        val offset = ((b - a) cross (eye - a)).unit() * (width * .5f)
        quad(a - offset, b - offset * taper, b + offset * taper, a + offset)
    }
    // Each section shares its two vertices with the next. The U coordinate
    // spans the discharge, V samples the symmetric intensity ramp.
    fun ribbon(p: V, offset: V, intensity: Float, first: Boolean) {
        val n = points.size
        points.add((p-offset).vec()); points.add((p+offset).vec())
        val row = (.5f + 15f*intensity.coerceIn(0f,1f))/32f
        uv.add(Vector2(.002f,row)); uv.add(Vector2(.998f,row))
        if (!first) {
            tris.add(n-2); tris.add(n); tris.add(n+1)
            tris.add(n-2); tris.add(n+1); tris.add(n-1)
        }
    }
    // Concentric frusta, chamfered plating, slotted arcs and radial dials.
    fun band(inner: Float, outer: Float, zi: Float, zo: Float, shade: Int,
             start: Float = 0f, length: Float = TAU, segments: Int = 32) {
        fun p(i: Int, r: Float, z: Float): V {
            val t = start + i * length / segments
            return V(cos(t)*r, sin(t)*r, z)
        }
        for (i in 0 until segments)
            quad(p(i,inner,zi),p(i,outer,zo),p(i+1,outer,zo),p(i+1,inner,zi),shade)
    }
}

internal fun palette(): UnlitMaterial {
    val colors = intArrayOf(0x0A1024,0x18233F,0x304062,0x596D90,
        0xAABDD4,0xFFF0D0,0xF57237,0xFFBE49,
        0x077798,0x19D9ED,0xBDFFFF,0xFFFFFF,
        0x962743,0xFF3750,0xF7B3AC,0x7559D7)
    val bitmap = Bitmap.createBitmap(256,16,Bitmap.Config.ARGB_8888)
    for (x in 0..255) for (y in 0..15) bitmap.setPixel(x,y,colors[x/16] or (255 shl 24))
    return UnlitMaterial.create().apply {
        setBaseColor(Color4.WHITE)
        setCullingMode(MaterialCullingMode.NONE)
        setBaseColorTexture(TextureResource.create(bitmap))
    }
}

internal fun drone(type: Type): MeshResource = Geometry().apply {
    val hot = when (type) {
        Type.RELAY -> 9
        Type.ARMOR -> 7
        Type.LOCK -> 15
        Type.CORE -> 13
    }
    val n = when (type) { Type.RELAY -> 3; Type.ARMOR -> 4; Type.LOCK -> 6; Type.CORE -> 8 }
    val shell = if (type == Type.ARMOR) 6 else if (type == Type.CORE) 2 else 4
    band(0f,.72f,-.28f,-.28f,1)
    band(.72f,.84f,-.28f,-.08f,0)
    band(.84f,.845f,-.08f,.08f,3)
    band(.72f,.84f,.09f,.08f,0)
    band(.55f,.72f,.14f,.09f,2)
    band(.51f,.55f,.15f,.14f,hot)
    band(.43f,.51f,.20f,.15f,0)
    band(.38f,.43f,.19f,.20f,4)
    band(.33f,.38f,.16f,.19f,1)
    band(.25f,.33f,.18f,.16f,hot)
    band(.16f,.25f,.22f,.18f,if (type == Type.CORE) 14 else 10)
    band(0f,.16f,.25f,.22f,11)
    repeat(n) { i ->
        val start = TAU * i / n + .055f
        val arc = TAU / n - .11f
        band(.6f,.70f,.18f,.265f,5,start,arc,5)
        band(.70f,.91f,.265f,.23f,shell,start,arc,5)
        band(.91f,.99f,.23f,.12f,3,start,arc,5)
        band(.99f,1f,.12f,-.08f,1,start,arc,5)
        band(.75f,.87f,.272f,.26f,0,start+.08f,arc*.52f,4)
        band(.77f,.85f,.28f,.27f,hot,start+.10f,arc*.32f,3)
        band(.85f,1.08f,-.09f,-.07f,hot,start-.09f,.08f,1)
        if (type == Type.CORE || type == Type.ARMOR) {
            band(.84f,1.21f,.02f,-.22f,0,start+.04f,arc*.60f,3)
            band(1.09f,1.18f,-.09f,-.12f,hot,start+.06f,arc*.48f,3)
        }
    }
    repeat(24) {
        band(.455f,.495f,.218f,.213f,if (it%3==0) hot else 3,it*TAU/24,.05f,1)
    }
}.mesh("iris-" + type.name)
