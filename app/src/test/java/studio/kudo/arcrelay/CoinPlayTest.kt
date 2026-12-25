package studio.kudo.arcrelay

import org.junit.Assert.*
import org.junit.Test
import studio.kudo.arcrelay.domain.model.*
import kotlin.math.*

class CoinPlayTest {
    private fun open(left: Boolean, up: Boolean, folded: Boolean = false): Palm? {
        val flip = if (left == up) -1f else 1f
        val across = V(flip,0f,0f)
        val roots = listOf(.022f,0f,-.021f,-.04f).map { across*it + V.ahead*.085f }
        val hinge = roots.map { it + V.ahead*(if(folded) .004f else .04f) }
        val tips = roots.map { it + V.ahead*(if(folded) -.01f else .084f) }
        val g = Grip(V.zero,V.ahead,across,false,false,0f)
        return palm(left,V.zero,g,roots,hinge,tips)
    }
    @Test fun handednessAndFistRejection() {
        for (left in listOf(true,false)) {
            assertEquals(1f,open(left,true)!!.normal.y,.001f)
            assertEquals(-1f,open(left,false)!!.normal.y,.001f)
            assertNull(CoinPlay().sample(0f,open(left,false,true)))
            assertNull(open(left,true,true))
        }
    }
    @Test fun rollLiftsOntoEdgeAndReverses() {
        for (left in listOf(true,false)) {
            val pose=open(left,false)!!
            val toy=CoinPlay()
            val poses=(0..192).map { toy.sample(it*.01f,pose)!! }
            for (i in 0..6) {
                val target=pose.rests[min(i,6-i)]
                assertTrue((poses[i*32].center-target).length()<.0001f)
            }
            assertEquals(PI.toFloat()/2,poses[16].angle,.001f)
            assertEquals(.018f,poses[16].center.y-poses[0].center.y,.001f)
            assertTrue(poses.all { it.trick==Trick.ROLL })
        }
    }
    @Test fun tossMovesFreelyThenReturnsToMovingHand() {
        for (hz in listOf(45,60,72,90,120)) {
            val pose=open(false,true)!!
            val toy=CoinPlay()
            val poses=(0..hz*2).map {
                val t=it.toFloat()/hz
                val hand=pose.copy(seat=V(if(t>.5f) .08f else 0f,((t-.3f)*.65f).coerceIn(0f,.062f),0f))
                toy.sample(t,hand)!!
            }
            val air=poses.filter { it.trick==Trick.TOSS }
            assertTrue(air.size.toFloat()/hz in .35f.. .56f)
            assertTrue(air.maxOf { it.center.y }-air.first().center.y in .17f.. .37f)
            assertTrue(air.last().angle>11.5f)
            assertEquals(.08f,poses.last().center.x,.001f)
            assertEquals(.062f,poses.last().center.y,.001f)
            assertEquals(Trick.PALM,poses.last().trick)
        }
    }
    @Test fun idleJitterAndTrackingLossDoNotToss() {
        val p=open(false,true)!!
        val toy=CoinPlay()
        repeat(160) {
            val pose=p.copy(seat=p.seat+V.up*(sin(it*.83f)*.004f))
            assertEquals(Trick.PALM,toy.sample(it/90f,pose)!!.trick)
        }
        assertNull(toy.sample(1.8f,null))
        assertEquals(Trick.PALM,toy.sample(1.82f,p.copy(seat=V.up))!!.trick)
        assertEquals(Trick.ROLL,toy.sample(1.84f,open(false,false))!!.trick)
    }
    @Test fun restRequiresBothHandsAndPreservesRound() {
        val g=inRange()
        g.shoot(V.zero,V.ahead,0f)
        fun hold(up: Boolean,count: Int) {
            repeat(count) { g.step(.05f,true); g.restGesture(up,false) }
        }
        hold(true,10); hold(false,1); hold(true,10)
        assertEquals(Phase.PLAY,g.phase)
        hold(true,8)
        assertEquals(Phase.REST,g.phase)
        val remaining=g.time
        val hits=g.hits
        val shots=g.shots
        val pos=g.targets.map { it.pos }
        hold(false,600)
        g.shoot(V.zero,V.ahead,1f)
        assertEquals(remaining,g.time,.001f)
        assertEquals(hits,g.hits)
        assertEquals(shots,g.shots)
        assertEquals(pos,g.targets.map { it.pos })
        g.restGesture(false,true)
        assertEquals(Phase.REST,g.phase)
        g.hitMenu()
        g.step(.05f,true)
        assertEquals(Phase.PLAY,g.phase)
        assertTrue(g.time<remaining)
    }
    @Test fun glowFadesToTransparentAndHasWhiteCenter() {
        for (bloom in listOf(false,true)) {
            fun sample(x:Int,y:Int)=ArcLight.pixel(x,y,bloom)
            assertEquals(0,sample(0,15) ushr 24)
            assertEquals(0,sample(127,0) ushr 24)
            for (x in 0..127) {
                assertEquals(sample(x,15),sample(255-x,16))
                assertTrue(sample(x,15) ushr 24 <= sample(x+1,15) ushr 24)
            }
        }
        assertEquals(0xffffffff.toInt(),ArcLight.pixel(127,15,false))
        val blue=ArcLight.pixel(180,15,false)
        assertTrue((blue and 255)>((blue ushr 16) and 255))
    }
}
