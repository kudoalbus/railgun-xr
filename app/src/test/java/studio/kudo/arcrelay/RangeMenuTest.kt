package studio.kudo.arcrelay

import org.junit.Assert.*
import org.junit.Test
import studio.kudo.arcrelay.domain.model.*
import kotlin.math.*

internal val testMenu = RangeMenu(1.30f)
private fun toward(point: V, from: V = V(.20f,-.30f,-.48f)) =
    Release(from,(point-from).unit(),1f)
internal fun Combat.hitMenu() = volley(toward(testMenu.center),null,testMenu).single()
internal fun inRange() = Combat().apply {
    check(hitMenu().menu && phase==Phase.READY)
    step(2.51f,true)
}

class RangeMenuTest {
    @Test fun panelRayUsesBothOriginsAndRejectsTextAndBackwardShots() {
        for (width in listOf(.8f,1.30f,1.9f)) {
            val m=RangeMenu(width)
            for (sign in listOf(1f,-1f)) {
                val origin=V(.24f*sign,-.28f,-.46f)
                val edge=m.center+V(sign*m.halfWidth*.95f,m.halfHeight*.97f,0f)
                assertTrue((m.hit(toward(edge,origin))!!-edge).length()<.0001f)
                assertNull(m.hit(toward(RangeMenu.POSITION,origin)))
                assertNull(m.hit(toward(m.center+V.up*(m.halfHeight*1.2f),origin)))
                assertNull(m.hit(Release(origin,V.up,0f)))
                assertNull(m.hit(Release(origin,V.ahead * -1f,0f)))
            }
        }
    }

    @Test fun bootAndPracticeDoNotStartOrRevealTargets() {
        val g=Combat()
        repeat(120) {
            g.step(.05f,true)
            g.restGesture(false,true)
        }
        assertTrue(g.freePlay)
        val miss=g.volley(toward(g.targets[1].pos),null,testMenu).single()
        assertFalse(miss.menu)
        assertFalse(miss.arc.impact)
        assertEquals(Phase.IDLE,g.phase)
        assertEquals(0,g.shots)
        assertEquals(90f,g.time,0f)
        assertEquals(3,g.live)
        g.hitMenu()
        assertEquals(Phase.READY,g.phase)
        assertFalse(g.freePlay)
        g.step(10f,true)
        assertEquals(90f,g.time,0f)
    }

    @Test fun pauseKeepsComboTimeAndMovingTargetsThroughPractice() {
        val g=inRange()
        g.volley(toward(g.targets[1].pos),null,testMenu)
        g.step(.4f,true)
        val state=listOf(g.time,g.hits,g.shots,g.score,g.combo,g.rangeClock)
        val targets=g.targets.map { it.pos to it.hp }
        val button=toward(testMenu.center)
        val other=toward(g.targets[0].pos)
        assertTrue(g.volley(other,button,testMenu).single().menu)
        assertEquals(Phase.REST,g.phase)
        g.step(.09f,true)
        assertTrue(g.volley(button,null,testMenu).isEmpty())
        repeat(300) {
            g.step(.1f,true)
            g.restGesture(false,true)
        }
        g.volley(other,null,testMenu)
        assertEquals(Phase.REST,g.phase)
        assertEquals(targets,g.targets.map { it.pos to it.hp })
        assertEquals(state,listOf(g.time,g.hits,g.shots,g.score,g.combo,g.rangeClock))
        assertEquals(1,g.volley(button,button,testMenu).size)
        assertEquals(Phase.PLAY,g.phase)
        g.step(.05f,true)
        assertTrue(g.time<state.first().toFloat())
        assertEquals(state[4],g.combo)
    }

    @Test fun pauseDuringReadyOrBreakContinuesFromSamePhase() {
        val g=inRange()
        g.hitMenu()
        g.step(5f,true)
        g.hitMenu()
        assertEquals(Phase.READY,g.phase)
        g.step(.4f,true)
        for (target in g.targets) g.shoot(V.zero,target.pos.unit(),1f)
        assertEquals(Phase.BREAK,g.phase)
        g.step(.5f,true)
        g.hitMenu()
        g.step(10f,true)
        g.hitMenu()
        assertEquals(Phase.BREAK,g.phase)
        g.step(.5f,true)
        assertEquals(1,g.wave)
        g.step(.4f,true)
        assertEquals(2,g.wave)
    }

    @Test fun horizontalClosedFistsConcealAndRotatingCancelsAiming() {
        for (left in listOf(false,true)) {
            val sign=if (left) 1f else -1f
            val across=V(sign,0f,0f)
            val bases=listOf(.023f,0f,-.022f,-.043f).map { V.ahead*.088f+across*it }
            val hinges=bases.map { it - V.up*.035f }
            val tips=bases.map { it - V.ahead*.05f - V.up*.024f }
            val flat=grip(V.zero,hinges[0],bases[0],bases[0]-V.up*.013f,
                hinges[0],bases[0],bases[1],bases[3],tips.drop(1))!!
            assertTrue(flat.close && flat.curled)
            val toy=CoinPlay()
            val p=Pilot()
            repeat(80) {
                val t=it/90f
                val support=palm(left,V.zero,flat,bases,hinges,tips)
                assertTrue(support!!.concealed)
                assertNull(toy.sample(t,support))
                p.hand(t,flat,standby=true)
                assertFalse(p.coin)
                assertNull(p.fired)
            }
            for (i in 90..120) p.hand(i/90f,flat.copy(side=V.up),standby=true)
            assertTrue(p.coin)
            p.hand(1.35f,flat,standby=true)
            assertFalse(p.coin)
            assertNull(p.fired)
        }
    }

    @Test fun requireStableUprightFistAndPreserveLastRayDuringFlick() {
        val p=Pilot()
        val ray=toward(testMenu.center)
        val up=((ray.direction cross V.up) cross ray.direction).unit()
        val fist=Grip(ray.origin,ray.direction,up,true,false,.3f,true)
        repeat(40) { p.hand(it*.01f,fist.copy(side=up * -1f),true) }
        assertFalse(p.coin)
        repeat(50) { p.hand(.4f+it*.01f,fist.copy(curled=false),true) }
        assertFalse(p.coin)
        for (i in 90..115) p.hand(i*.01f,fist,true)
        assertTrue(p.coin)
        val thumb=fist.copy(center=ray.origin+V.up*.12f,raised=true,close=false,radial=.85f)
        for (i in 116..121) p.hand(i*.01f,thumb,true)
        assertNotNull(p.fired)
        assertEquals(ray.origin,p.origin)
        assertNotNull(testMenu.hit(Release(p.origin,p.aim,p.fired!!)))
    }
}
