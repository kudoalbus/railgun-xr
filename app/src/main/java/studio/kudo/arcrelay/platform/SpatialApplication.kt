package studio.kudo.arcrelay.platform

import android.app.Application
import com.pico.spatial.ui.foundation.dsl.launch
import studio.kudo.arcrelay.mainApp

class SpatialApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        launch(::mainApp)
    }
}
