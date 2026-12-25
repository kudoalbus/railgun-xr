package studio.kudo.arcrelay.platform

import com.pico.spatial.ui.platform.stub.SpatialLaunchActivity

class LaunchActivity : SpatialLaunchActivity() {
    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        val hand = "com.picovr.permission.HAND_TRACKING"
        if (savedInstanceState == null && checkSelfPermission(hand) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(hand),640)
        }
    }
}
