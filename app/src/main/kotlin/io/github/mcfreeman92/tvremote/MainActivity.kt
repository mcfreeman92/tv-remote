package io.github.mcfreeman92.tvremote

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import io.github.mcfreeman92.tvremote.ui.RemoteApp
import io.github.mcfreeman92.tvremote.ui.RemoteTheme

class MainActivity : ComponentActivity() {
    private val viewModel: RemoteViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { RemoteTheme { RemoteApp(viewModel.controller) } }
    }

    // The link to the TV only lives while the app is on screen: no background service.
    override fun onStart() {
        super.onStart()
        viewModel.controller.start()
    }

    override fun onStop() {
        viewModel.controller.stop()
        super.onStop()
    }
}
