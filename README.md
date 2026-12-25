<p align="center">
  <img src="app/src/main/res/mipmap-xxxhdpi/ic_spatial_launcher.png" alt="银色皇冠硬币" width="152">
</p>
<h1 align="center">超电磁炮Railgun</h1>
<p align="center">PICO Space Pro · Android Spatial · 混合现实手势游戏</p>

摊开手，看看银币朝上的是哪一面。握紧拳头把它藏起来，或向另一只手轻快一划，把它抛过去。想挑战分数时，竖握拳头瞄准「进入靶场」，弹起拇指，试试在 90 秒内打穿三波靶机。

**默认分支 `main` 为 PICO 原生应用。** 浏览器版本、原始硬币模型和 WebXR 使用说明保留在 [`webxr` 分支](https://github.com/kudoalbus/railgun-xr/tree/webxr)。

## 上手

在 PICO Space Pro 上授权手部追踪，面向一片开阔区域启动。应用保留房间透视，靶位按启动时的水平朝向布置。瞄准方向从手腕指向中指根部，眼动不参与判定。

| 动作 | 操作 |
| --- | --- |
| 亮币与藏币 | 待机时两手共用一枚硬币。手背朝上完全握紧即可藏币，翻掌摊开时随机亮出一面。 |
| 滚币与抛币 | 手背朝上，四指放松，让硬币沿指节来回翻滚。手心朝上短促上托，接住落回来的硬币。 |
| 双手传币 | 让两手都进入视野，接币手摊开。左手持币向右快划，右手持币向左快划。 |
| 装填与瞄准 | 待机时用持币手竖握拳，拇指侧朝上，拇指扣住食指约 0.18 秒。指向右侧「进入靶场」，按钮变色后弹起拇指。 |
| 射击与暂停 | 靶场第一发开始计时。两手独立装填和蓄力，可以同时射击。击中「暂停」返回待机，再打「进入靶场」继续。也可在战斗中双掌朝上约 0.75 秒暂停。 |

手部追踪不可用时，可以用手柄扳机按住蓄力、松开发射。指间玩币需要手追。

## 三波靶机

1. **引雷**　轻发击中蓝靶，电弧会跳向附近的另一枚蓝靶。
2. **破甲**　等前后靶机排成一线，装填后蓄满 0.95 秒再发射，一击贯穿橙色装甲。
3. **风暴眼**　击破四枚环绕的紫色卫星，解除护盾，再向红色核心集中火力。核心有 6 点耐久，满蓄命中扣 2 点。

## 构建与测试

当前版本为 `V1.8.1`，版本码 `10`。沿用包名 `studio.kudo.arcrelay`。使用 JDK 17、Android SDK 36、Build Tools 36.0.0、Gradle Wrapper 8.13 与 PICO Spatial BOM 6.3.4。目标设备为 arm64，minSdk 和 targetSdk 均为 35。仓库已包含运行所需的双面硬币网格、图标和短音效。

配置 Android SDK 后，在仓库根目录运行以下命令。在 Windows 上使用 `gradlew.bat`。

```sh
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
./gradlew assembleRelease
```

调试包生成在 `app/build/outputs/apk/debug/app-debug.apk`。Release 默认不签名，供平台打包签名。仓库不包含签名文件、本机配置或个人录屏。

## 源码导览

- [手势与瞄准](app/src/main/java/studio/kudo/arcrelay/domain/model/Pilot.kt) · [双手传币](app/src/main/java/studio/kudo/arcrelay/domain/model/SharedCoin.kt) · [抛币和滚币](app/src/main/java/studio/kudo/arcrelay/domain/model/CoinPlay.kt)
- [三波战斗与计分](app/src/main/java/studio/kudo/arcrelay/domain/model/Combat.kt) · [空间菜单](app/src/main/java/studio/kudo/arcrelay/domain/model/RangeMenu.kt)
- [实时渲染](app/src/main/java/studio/kudo/arcrelay/content/Flight.kt) · [电弧与火花](app/src/main/java/studio/kudo/arcrelay/content/Discharge.kt) · [自动测试](app/src/test/java/studio/kudo/arcrelay)
