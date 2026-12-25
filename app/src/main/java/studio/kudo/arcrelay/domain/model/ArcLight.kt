package studio.kudo.arcrelay.domain.model

import kotlin.math.*

// The centre of the profile stays white. The outer light is bright
// cyan with low red to preserve colour over bright passthrough.
object ArcLight {
    const val WIDTH_SCALE = 1.2f
    private val at = floatArrayOf(0f,.068f,.14f,.27f,.49f,.72f,1f)
    private val colors = intArrayOf(0xffffffff.toInt(),0xfffbffff.toInt(),0xfcd9ffff.toInt(),
        0xeb70f5ff.toInt(),0xa324d6ff.toInt(),0x57009efb,0x00007fe9)
    fun pixel(x: Int, y: Int, bloom: Boolean): Int {
        val r = abs(x-127.5f)/127.5f
        val gain = min(y,31-y)/15f
        if (bloom) {
            val a = (192f*(1f-r).pow(3f)*gain).roundToInt()
            return (a shl 24) or 0x15c5ff
        }
        var k = 1
        while (r>at[k]) k++
        val u = (r-at[k-1])/(at[k]-at[k-1])
        fun channel(shift: Int, scale: Float = 1f): Int {
            val a = (colors[k-1] ushr shift) and 255
            val b = (colors[k] ushr shift) and 255
            return ((a+(b-a)*u)*scale).roundToInt() shl shift
        }
        return channel(24,gain) or channel(16) or channel(8) or channel(0)
    }
}
