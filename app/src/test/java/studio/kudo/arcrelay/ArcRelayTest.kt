package studio.kudo.arcrelay

import org.junit.Assert.*
import org.junit.Test
import studio.kudo.arcrelay.domain.model.*

class ArcRelayTest {
    @Test fun bothHandsAndHandSizes() {
        for (sign in listOf(-1f,1f)) for (s in listOf(.06f,.105f)) {
            fun joint(x: Float,z: Float)=V(sign*x*s,0f,z*s)
            fun sample(up: Boolean)=grip(V.zero,joint(if(up)1.35f else .36f,-1f),
                joint(.08f,-.94f),joint(.55f,-.98f),joint(.37f,-1.15f),
                joint(.34f,-1f),joint(0f,-1f),joint(-.37f,-1f),List(3){joint(0f,-.9f)})!!
            assertTrue(sample(false).close)
            assertTrue(sample(true).raised)
            assertTrue(sample(true).radial - sample(false).radial > .18f)
            assertEquals(-1f,sample(true).direction.z,.001f)
        }
    }

    @Test fun gestureAtSeveralRefreshRates() {
        for (hz in listOf(60,72,90,120)) {
            val f = Flick()
            var shots = 0
            for (i in 0 until 3*hz) {
                val t=i.toFloat()/hz
                val up=t>1.3f
                val p=f.sample(t,!up,up,if(up) .8f else .3f)
                if(p!=null){ shots++; assertEquals(1f,p,0f) }
            }
            assertEquals(1,shots)
        }
    }

    @Test fun staleFrameCannotFire() {
        val f=Flick()
        for (i in 0..25) f.sample(i*.01f,true,false,.3f)
        assertTrue(f.armed)
        assertNull(f.sample(.27f,false,true,.9f))
        assertNull(f.sample(.29f,false,false,.9f))
        assertNull(f.sample(.31f,false,true,.9f))
        assertNull(f.sample(.54f,false,true,.9f))
        assertFalse(f.armed)
    }

    @Test fun deadbandAndCooldown() {
        val f=Flick()
        for (i in 0..24) f.sample(i*.01f,true,false,.45f)
        for (i in 25..33) assertNull(f.sample(i*.01f,false,true,.5f))
        f.sample(.35f,false,true,.75f)
        assertNotNull(f.sample(.41f,false,true,.75f))
        for (i in 42..99) f.sample(i*.01f,true,false,.45f)
        assertFalse(f.armed)
    }

    @Test fun controllerReleaseAndLoss() {
        val p=Pilot()
        p.pad(0f,V.zero,V.ahead,true)
        p.pad(1f,V.zero,V.ahead,false)
        assertEquals(1f,p.fired!!,.001f)
        p.pad(1.1f,V.zero,V.ahead,false)
        assertNull(p.fired)
        p.pad(2f,V.zero,V.ahead,true)
        p.reset()
        p.pad(3f,V.zero,V.ahead,false)
        assertNull(p.fired)
    }

    @Test fun noTimerUntilFirstShotAndNoTrackingPauses() {
        val g=inRange()
        repeat(1000){g.step(.1f,true)}
        assertEquals(90f,g.time,0f)
        g.shoot(V.zero,V.up,0f)
        assertEquals(0,g.hits)
        repeat(1000){g.step(.1f,false)}
        assertEquals(90f,g.time,0f)
        repeat(920){g.step(.1f,true)}
        assertEquals(Phase.LOST,g.phase)
        g.hitMenu()
        assertEquals(Phase.READY,g.phase)
        assertEquals(0,g.shots)
    }

    @Test fun threeWavesAndReplay() {
        val g=inRange()
        fun fire(index: Int,power: Float) = g.shoot(V.zero,g.targets[index].pos.unit(),power)
        fun waitWave() { repeat(15) { g.step(.1f,true) } }
        fire(1,0f)
        assertNotNull(g.arcs.single().chain)
        assertEquals(1,g.live)
        fire(g.targets.indexOfFirst{it.hp>0},0f)
        assertEquals(Phase.BREAK,g.phase)
        waitWave()
        assertEquals(2,g.wave)
        for (i in listOf(0,2,4)) fire(i,1f)
        assertEquals(0,g.live)
        waitWave()
        assertTrue(g.shield)
        fire(0,1f)
        assertEquals(6,g.targets[0].hp)
        for (i in 1..4) fire(i,0f)
        assertFalse(g.shield)
        repeat(3){fire(0,1f)}
        assertEquals(Phase.WON,g.phase)
        assertTrue(g.score>2000)
        waitWave()
        g.hitMenu()
        assertEquals(Phase.READY,g.phase)
        assertEquals(0,g.shots)
        assertEquals(1,g.arcs.size)
    }

    @Test fun boundedTrails() {
        val g=inRange()
        repeat(40){g.shoot(V.zero,V.up,0f)}
        assertEquals(10,g.arcs.size)
        g.step(2.49f,true)
        assertEquals(10,g.arcs.size)
        g.step(.02f,true)
        assertTrue(g.arcs.isEmpty())
    }
}
