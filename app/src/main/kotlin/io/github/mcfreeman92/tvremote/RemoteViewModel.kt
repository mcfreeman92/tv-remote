package io.github.mcfreeman92.tvremote

import android.app.Application
import androidx.lifecycle.AndroidViewModel

class RemoteViewModel(app: Application) : AndroidViewModel(app) {
    val controller = RemoteController(app)

    override fun onCleared() = controller.stop()
}
