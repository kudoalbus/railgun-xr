package studio.kudo.arcrelay

import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test
import studio.kudo.arcrelay.domain.model.*

class SharedCoinTest {
    private val x = V(1f,0f,0f)
    private fun hand(pos: Float, up: Boolean = true, closed: Boolean = false,
                     left: Boolean = pos < 0f, y: Float = 0f): HandFrame {
        val side = x * if (left==up) -1f else 1f
        val p = V(pos,y,-.48f)
        val grip = Grip(p,V.ahead,side,closed,false,.26f,closed)
        val surface = Palm(p,grip.normal(left),side,
            if (up) emptyList() else List(4){p+side*(.03f-.02f*it)}, closed)
        return HandFrame(grip,surface,p)
    }

    @Test fun firstHandKeepsCoinAsOtherAppears() {
        val g=SharedCoin()
        val l=hand(-.2f)
        val r=hand(.2f)
        assertNull(g.sample(0f,null,null))
        assertEquals(l.landing,g.sample(.02f,l,null)!!.center)
        repeat(160) {
            val pose=g.sample(.04f+it*.01f,l,r)!!
            assertEquals(0,g.owner)
            assertEquals(l.landing,pose.center)
        }
        assertNull(g.sample(1.65f,null,r))
        assertEquals(0,g.owner)
        assertEquals(l.landing,g.sample(1.72f,l,r)!!.center)
        assertNull(g.sample(1.75f,null,r))
        assertEquals(r.landing,g.sample(1.98f,null,r)!!.center)
        assertEquals(1,g.owner)
    }

    @Test fun oneStableRandomDrawOnEachReveal() {
        var count=0
        val g=SharedCoin { ++count % 2 == 1 }
        val up=hand(.2f)
        val fist=hand(.2f,false,true)
        val other=hand(-.2f)
        repeat(60) {
            assertTrue(g.sample(it*.01f,null,up)!!.reverse)
        }
        repeat(40) { assertNull(g.sample(.6f+it*.01f,other,fist)) }
        assertEquals(1,g.owner)
        assertEquals(1,count)
        repeat(60) { assertFalse(g.sample(1f+it*.01f,other,up)!!.reverse) }
        assertEquals(2,count)
        assertEquals(Trick.ROLL,g.sample(1.61f,other,hand(.2f,false))!!.trick)
        assertTrue(g.sample(1.63f,other,up)!!.reverse)
        assertEquals(3,count)
    }

    @Test fun compactFistHidesWhileLooseKnucklesKeepRolling() {
        for (left in listOf(true,false)) for (size in listOf(.065f,.085f,.105f)) {
            val side = x * if(left) 1f else -1f
            val p=Grip(V.zero,V.ahead,side,true,false,.3f,true)
            val bases=List(4){V.ahead*size+side*((1-it)*size*.22f)}
            val hinges=bases.map{it+V.ahead*(size*.22f)-V.up*(size*.3f)}
            fun pose(reach: Float)=palm(left,V.zero,p,bases,hinges,
                bases.map{it+V.ahead*(size*reach)-V.up*(size*.4f)})!!
            assertTrue(pose(-.25f).concealed)
            assertFalse(pose(.31f).concealed)
            assertNull(CoinPlay().sample(0f,pose(-.25f)))
            assertEquals(Trick.ROLL,CoinPlay().sample(0f,pose(.31f))!!.trick)
        }
    }

    @Test fun bothSwipeDirectionsTrackMovingCatchAndPreserveFace() {
        for (hz in listOf(45,60,72,90,120)) for (left in listOf(false,true)) {
            var flips=0
            val g=SharedCoin { flips++; true }
            val sign=if (left) 1f else -1f
            val air=mutableListOf<CoinPose>()
            var last:CoinPose?=null
            for (i in 0..hz) {
                val t=i.toFloat()/hz
                val src=hand((-.245f+((t-.23f)*1.1f).coerceIn(0f,.096f))*sign)
                val dst=if(t<.08f) null else hand((.22f+((t-.33f)*.24f).coerceIn(0f,.055f))*sign)
                val pose=if(left) g.sample(t,src,dst)!! else g.sample(t,dst,src)!!
                if(pose.trick==Trick.PASS) air.add(pose)
                last=pose
            }
            assertEquals(if(left) 1 else 0,g.owner)
            assertTrue(air.size.toFloat()/hz in .18f.. .37f)
            assertTrue(air.maxOf { it.center.y } in .045f.. .155f)
            assertTrue(air.zipWithNext().all { (a,b)->(b.center.x-a.center.x)*sign>0f })
            assertTrue(air.all { it.reverse && it.axis.length()>.99f })
            assertEquals(Trick.PALM,last!!.trick)
            assertEquals(.275f*sign,last.center.x,.001f)
            assertEquals(1,flips)
        }
    }

    @Test fun backAndForthDoesNotDuplicateOrBounceImmediately() {
        val g=SharedCoin()
        var count=0
        var prev:Trick?=null
        for (i in 0..170) {
            val t=i*.01f
            val a=hand(-.22f+(t-.19f).coerceIn(0f,.11f),up=t>.52f)
            val b=if (i<8) null else hand(.22f-(t-.91f).coerceIn(0f,.11f))
            val pose=g.sample(t,a,b)!!
            if(pose.trick==Trick.PASS && prev!=Trick.PASS) count++
            prev=pose.trick
        }
        assertEquals(2,count)
        assertEquals(0,g.owner)
    }

    @Test fun noTransferOnSlowDragWrongDirectionJitterOrVerticalToss() {
        for (kind in 0..4) {
            val g=SharedCoin()
            var tossed=false
            for (i in 0..120) {
                val t=i*.01f
                val dx=when(kind){
                    0 -> t*.12f
                    1 -> -(t-.2f).coerceIn(0f,.13f)
                    2 -> sin(i*1.17f)*.007f
                    3 -> 0f
                    else -> if(t>.5f) .20f else 0f
                }
                val y=if(kind==3) (t-.32f).coerceIn(0f,.09f) else 0f
                val pose=g.sample(t,hand(-.27f+dx,y=y),if(i==0) null else hand(.2f))!!
                assertNotEquals(Trick.PASS,pose.trick)
                if(pose.trick==Trick.TOSS) tossed=true
            }
            if (kind==3) assertTrue(tossed)
            assertEquals(0,g.owner)
        }
    }

    @Test fun noGhostCoinAfterLosingRecipientOrReset() {
        val g=SharedCoin()
        for(i in 0..30) {
            val l=hand(-.24f+(i*.01f-.2f).coerceIn(0f,.1f))
            g.sample(i*.01f,l,if(i<2) null else hand(.2f))
        }
        assertEquals(Trick.PASS,g.sample(.31f,hand(-.14f),null)!!.trick)
        assertNull(g.sample(.68f,hand(-.14f),null))
        assertEquals(Trick.PALM,g.sample(.9f,hand(-.14f),null)!!.trick)
        assertEquals(0,g.owner)
        g.reset()
        assertNull(g.sample(1f,null,null))
        assertEquals(-1,g.owner)
    }
}
