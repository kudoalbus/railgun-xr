package studio.kudo.arcrelay.domain.model

import kotlin.math.abs

/** The panel and its shot test share the same layout, in calibrated stage space. */
class RangeMenu(physicalWidth: Float) {
    companion object {
        const val WIDTH = 1080
        const val HEIGHT = 176
        const val INSET = 16
        const val BUTTON_WIDTH = 248
        const val BUTTON_HEIGHT = HEIGHT - 2*INSET
        const val SCALE = 1.55f
        val POSITION = V(0f,-.70f,-2.12f)
    }
    private val unit = physicalWidth / WIDTH
    val center = POSITION + V((WIDTH/2 - INSET - BUTTON_WIDTH/2)*unit,0f,0f)
    val halfWidth = BUTTON_WIDTH * .5f * unit
    val halfHeight = BUTTON_HEIGHT * .5f * unit

    fun project(origin: V, direction: V): V? {
        if (direction.z >= -.12f) return null
        val t = (POSITION.z-origin.z)/direction.z
        if (t <= .03f) return null
        val point = origin + direction*t
        val local = point-POSITION
        return point.takeIf { abs(local.x)<=WIDTH*.5f*unit && abs(local.y)<=HEIGHT*.5f*unit }
    }

    fun onButton(point: V): Boolean {
        val local = point-center
        // Allow the existing crosshair to graze the edge without enlarging the whole panel.
        val tolerance = INSET * unit * .65f
        return abs(local.x) <= halfWidth+tolerance && abs(local.y) <= halfHeight+tolerance
    }

    fun hit(release: Release) = project(release.origin,release.direction)?.takeIf(::onButton)
}
