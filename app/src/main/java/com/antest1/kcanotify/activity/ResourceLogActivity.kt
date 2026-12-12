package com.antest1.kcanotify.activity

import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.mutableStateOf
import com.antest1.kcanotify.ui.component.KcaComposeActivity
import com.antest1.kcanotify.ui.theme.KcaTheme
import com.antest1.kcanotify.viewmodel.ResourceLogViewModel

class ResourceLogActivity : KcaComposeActivity() {
    private val viewModel: ResourceLogViewModel by viewModels()

    // `configChanges` keeps the activity alive on rotation, so the Compose content is not
    // recreated automatically; this state drives the portrait/landscape layout switch.
    private val orientationState = mutableStateOf(Configuration.ORIENTATION_PORTRAIT)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        orientationState.value = resources.configuration.orientation
        viewModel.init()
        setContent {
            KcaTheme {
                ResourceLogScreen(
                    viewModel = viewModel,
                    orientation = orientationState.value,
                    onBack = { finish() },
                )
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        orientationState.value = newConfig.orientation
    }
}
