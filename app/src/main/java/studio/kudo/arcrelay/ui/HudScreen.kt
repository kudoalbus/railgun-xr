package studio.kudo.arcrelay.ui

import studio.kudo.arcrelay.content.*
import studio.kudo.arcrelay.domain.model.Phase
import studio.kudo.arcrelay.domain.model.RangeMenu
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.LocalStageUpperLimbRenderModelManager
import com.pico.spatial.ui.platform.ability.UpperLimbRenderMode
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import com.pico.spatial.ui.platform.LocalPhysicalLengthConverter
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.ViewModelProvider

import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.SoundPool
import kotlinx.coroutines.delay
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.content.attachmentPanelComponent
import com.pico.spatial.ui.foundation.content.panelSize
import com.pico.spatial.ui.foundation.dsl.registerSystem
import com.pico.spatial.ui.foundation.dsl.unregisterSystem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val HANDS = "com.picovr.permission.HAND_TRACKING"
private val teal = Color(0xff77f6ff) // design-style: fixed-figma-color art/hud.svg teal
private val amber = Color(0xffffbb63) // design-style: fixed-figma-color art/hud.svg amber
private val slate = Color(0xf510192e) // design-style: fixed-figma-color art/hud.svg slate

// A physical shooting target. The same RangeMenu dimensions are used by the ray test.
@Composable
private fun RangeButton(b: HudUiState) {
    val idle = b.phase == Phase.IDLE || b.phase == Phase.REST
    val over = b.phase == Phase.WON || b.phase == Phase.LOST
    val label = when {
        idle -> "进入靶场"
        over -> "再来一局"
        else -> "暂停"
    }
    val tint = if (b.menuLocked) amber else teal
    Column(Modifier.size(RangeMenu.BUTTON_WIDTH.dp,RangeMenu.BUTTON_HEIGHT.dp)
        .background(tint,RoundedCornerShape(19.dp)),
        verticalArrangement=Arrangement.Center,horizontalAlignment=Alignment.CenterHorizontally) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            if (!idle && !over) {
                repeat(2) {
                    Box(Modifier.width(7.dp).height(26.dp).background(slate,RoundedCornerShape(2.dp)))
                    Spacer(Modifier.width(6.dp))
                }
                Spacer(Modifier.width(6.dp))
            }
            Text(label,color=slate,fontSize=34.sp,fontWeight=FontWeight.Bold)
        }
        Spacer(Modifier.height(6.dp))
        Text(if (b.menuLocked) "已锁定" else "射击此处",color=slate,fontSize=20.sp)
    }
}

@Composable
private fun Readout(b: HudUiState) {
    val idle = b.phase == Phase.IDLE || b.phase == Phase.REST
    val over = b.phase == Phase.WON || b.phase == Phase.LOST
    val title = when(b.phase) {
        Phase.IDLE -> "待机"
        Phase.REST -> "已暂停"
        Phase.WON -> "电网重启"
        Phase.LOST -> "时间耗尽"
        Phase.BREAK -> "区域净空"
        Phase.READY -> "靶场就绪"
        else -> listOf("引雷","破甲","风暴眼")[b.wave-1]
    }
    val caption = when {
        b.phase == Phase.IDLE -> "拇指侧朝上握拳，扣住食指装币"
        b.phase == Phase.REST -> "第 ${b.wave} 波    ·    ${b.seconds} 秒    ·    ${b.score} 分"
        over -> "BEST  ${b.record}"
        else -> "0${b.wave} / 03     剩余 ${b.count}"
    }
    Row(Modifier.fillMaxSize().background(slate,RoundedCornerShape(29.dp))
        .padding(RangeMenu.INSET.dp),verticalAlignment=Alignment.CenterVertically) {
        Column(Modifier.weight(1f).fillMaxHeight().padding(start=14.dp,end=28.dp),
            verticalArrangement=Arrangement.SpaceEvenly) {
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                Box(Modifier.width(6.dp).height(36.dp).background(amber))
                Spacer(Modifier.width(15.dp))
                Text(title,color=Color.White,fontSize=34.sp,fontWeight=FontWeight.Bold)
                Spacer(Modifier.width(18.dp))
                Text(caption,color=teal,fontSize=23.sp)
                if (!idle) {
                    Spacer(Modifier.weight(1f))
                    Text("×${b.combo}    ",color=amber,fontSize=24.sp)
                    Text(b.score.toString().padStart(6,'0'),color=Color.White,fontSize=30.sp,fontWeight=FontWeight.Bold)
                    Spacer(Modifier.width(28.dp))
                    Text("${b.seconds} s",color=if (b.seconds<15) Color(0xffff6858) else teal,fontSize=28.sp) // design-style: fixed-figma-color art/hud.svg lowTime
                }
            }
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                Text(b.instruction,fontSize=23.sp,color=Color(0xffe3efff)) // design-style: fixed-figma-color art/hud.svg instruction
                if (!idle && !over) {
                    Spacer(Modifier.weight(1f))
                    Text(if (b.power==10) "贯穿" else if(b.ready) "就绪" else "装填",fontSize=20.sp,
                        color=if(b.power==10) amber else teal)
                    Spacer(Modifier.width(12.dp))
                    repeat(10) { i ->
                        Box(Modifier.width(12.dp).height(22.dp).padding(end=3.dp).background(
                            if(i>=b.power) Color(0xff374862) else if(b.power==10) amber else teal)) // design-style: fixed-figma-color art/hud.svg emptyCell
                    }
                }
            }
        }
        RangeButton(b)
    }
}

// The Spatial attachment has its own lifetime, independent of the launch stub.
@Composable
private fun ViewModelStoreOwner.viewModel(): HudViewModel {
    val app = LocalContext.current.applicationContext
    return remember(this) { ViewModelProvider(this, HudViewModel.factory(app))[HudViewModel::class.java] }
}

@Composable
fun HomeStage() {
    val context = LocalContext.current

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val sensors = remember { Sensors() }
    val owner = remember { object : ViewModelStoreOwner {
        override val viewModelStore = ViewModelStore()
    } }
    DisposableEffect(owner) { onDispose { owner.viewModelStore.clear() } }
    val hudModel = owner.viewModel()

    // In passthrough, avoid compositing a second segmented hand over the token.
    val limbs = LocalStageUpperLimbRenderModelManager.current
    LaunchedEffect(limbs,hudModel) {
        hudModel.state.map { it.phase == Phase.IDLE || it.phase == Phase.REST ||
            it.phase == Phase.WON || it.phase == Phase.LOST }.distinctUntilChanged().collect { idle ->
            val mode = if (idle) UpperLimbRenderMode.Hidden else UpperLimbRenderMode.Default
            val result = limbs.setUpperLimbRenderMode(mode)
            android.util.Log.i("ArcRelay","hand overlay=$mode result=$result")
        }
    }

    val converter = LocalPhysicalLengthConverter.current
    val width = converter.dpToLength(RangeMenu.WIDTH.dp,LengthUnit.Meters) * RangeMenu.SCALE
    val panel = attachmentPanelComponent(size=panelSize(RangeMenu.WIDTH.dp,RangeMenu.HEIGHT.dp)) {
        PicoTheme { Readout(hudModel.state.collectAsState().value) }
    }
    val sound = remember {
        SoundPool.Builder().setMaxStreams(5).setAudioAttributes(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
    }
    val clips = remember(sound) {
        listOf("load","throw","impact").map { name ->
            context.assets.openFd("$name.wav").use { sound.load(it,1) }
        }
    }
    DisposableEffect(sound) { onDispose { sound.release() } }
    DisposableEffect(lifecycle) {
        fun allowed() = context.checkSelfPermission(HANDS) == PackageManager.PERMISSION_GRANTED
        registerSystem<FlightSystem>()
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> sensors.start(allowed())
                Lifecycle.Event.ON_PAUSE -> sensors.stop()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)

        onDispose {
            lifecycle.removeObserver(observer)
            sensors.stop()
            unregisterSystem<FlightSystem>()
        }
    }
    LaunchedEffect(sensors) {
        while (true) {
            delay(750)
            if (sensors.active && !sensors.permission &&
                context.checkSelfPermission(HANDS) == PackageManager.PERMISSION_GRANTED) {
                sensors.stop()
                sensors.start(true)
            }
        }
    }
    SpatialView(modifier=Modifier.fillMaxSize()) { content, _ ->
        val art = withContext(Dispatchers.IO) { Artwork.read(context) }
        val root = Entity()
        val stage = Entity()
        root.addChild(stage)
        stage.pose.setPosition(Vector3(0f,1.48f,0f))
        val hud = Entity()
        hud.components.set(panel)
        hud.pose.setPosition(RangeMenu.POSITION.vec()).setScaleVector(Vector3(RangeMenu.SCALE))
        stage.addChild(hud)
        val flight = Flight(root,stage,sensors,art,RangeMenu(width),hudModel.best,
            { hudModel.receive(HudEvent.Record(it)) },
            { hudModel.receive(HudEvent.Frame(it)) },
            { sound.play(clips[it],.55f,.55f,1,0,1f) })
        root.components.set(flight)
        content.addEntity(root)
    }
}
