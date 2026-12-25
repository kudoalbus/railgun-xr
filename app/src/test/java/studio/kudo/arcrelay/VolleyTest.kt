package studio.kudo.arcrelay

import org.junit.Assert.*
import org.junit.Test
import studio.kudo.arcrelay.domain.model.*

class VolleyTest {
    private val l = V(-.24f,-.1f,-.45f)
    private val r = V(.24f,-.1f,-.45f)
    private fun aim(from: V,target: V,power: Float = 1f) = Release(from,(target-from).unit(),power)

    @Test fun separateOriginsAndTargetsSameFrame() {
        val game = inRange()
        val a = game.targets[0].pos
        val b = game.targets[2].pos
        val volley = game.volley(aim(l,a),aim(r,b),testMenu)
        assertEquals(2,game.hits)
        assertEquals(2,game.shots)
        assertEquals(1,game.live)
        assertEquals(listOf(0,1),volley.map { it.hand })
        assertEquals(listOf(l,r),volley.map { it.arc.start })
        assertEquals(listOf(a,b),volley.map { it.arc.end })
        assertEquals(volley[0].arc.born,volley[1].arc.born,0f)
    }

    @Test fun flickTimingAndChargeAreIndependent() {
        val hands=List(2){ Pilot() }
        val g=inRange()
        var result=emptyList<Launch>()
        for (i in 0..155) {
            val time=i/100f
            val up=i>=150
            for (j in 0..1) {
                val p=if(j==0) l else r
                val closed=(j==0 || i>95) && !up
                hands[j].hand(time,Grip(p,V.ahead,V.up,closed,up,if(up) .8f else .3f))
            }
            fun fire(j: Int)=hands[j].run { fired?.let { Release(origin,aim,it) } }
            val volley=g.volley(fire(0),fire(1),testMenu)
            if (volley.isNotEmpty()) result=volley
        }
        assertEquals(2,result.size)
        assertTrue(result[0].arc.charged)
        assertFalse(result[1].arc.charged)
    }

    @Test fun waveClearPreservesBothArcsWithoutDuplicateKill() {
        for (delay in listOf(0f,.018f,.08f)) {
            val g=inRange()
            g.shoot(V.zero,g.targets[1].pos.unit(),0f)
            val target=g.targets.single { it.hp>0 }.pos
            val left=aim(l,target)
            val right=aim(r,target)
            val single=inRange()
            single.shoot(V.zero,single.targets[1].pos.unit(),0f)
            single.volley(left,null,testMenu)
            if (delay==0f) g.volley(left,right,testMenu)
            else {
                g.volley(null,right,testMenu)
                g.step(delay,true)
                g.volley(left,null,testMenu)
            }
            assertEquals(Phase.BREAK,g.phase)
            assertEquals(single.score,g.score)
            assertEquals(3,g.arcs.size)
            assertEquals(setOf(l,r),g.arcs.takeLast(2).map { it.start }.toSet())
            g.step(.2f,true)
            assertTrue(g.volley(left,right,testMenu).isEmpty())
        }
    }

    @Test fun pairedRestartResetsOnlyOnce() {
        val g=inRange()
        g.volley(Release(l,V.up,1f),null,testMenu)
        repeat(960) { g.step(.1f,true) }
        assertEquals(Phase.LOST,g.phase)
        assertTrue(g.volley(aim(l,testMenu.center),aim(r,testMenu.center),testMenu).single().menu)
        assertEquals(Phase.READY,g.phase)
        assertEquals(0,g.shots)
    }

    @Test fun brightCyanFalloffAtRequestedWidth() {
        assertEquals(1.2f,ArcLight.WIDTH_SCALE,0f)
        for (x in listOf(144,163,190,220)) {
            val argb=ArcLight.pixel(x,15,false)
            val g=(argb ushr 8) and 255
            assertTrue(g>150)
            assertTrue(g>((argb ushr 16) and 255))
            assertTrue((argb and 255)>=g)
        }
        assertTrue(ArcLight.pixel(127,15,true) ushr 24 > 155)
    }
}
