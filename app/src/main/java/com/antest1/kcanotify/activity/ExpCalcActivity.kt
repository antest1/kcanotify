package com.antest1.kcanotify.activity

import android.content.res.Configuration
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.mutableStateOf
import com.antest1.kcanotify.ui.component.KcaComposeActivity
import com.antest1.kcanotify.ui.theme.KcaTheme
import com.antest1.kcanotify.viewmodel.ExpCalcViewModel

class ExpCalcActivity : KcaComposeActivity() {
    private val viewModel: ExpCalcViewModel by viewModels()

    private val orientationState = mutableStateOf(Configuration.ORIENTATION_PORTRAIT)

    // Set once the saved plans are back in the view model: saving before that would replace
    // them with an empty list.
    private var plansLoaded = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        orientationState.value = resources.configuration.orientation
        if (!viewModel.init()) {
            Toast.makeText(applicationContext, "Error loading data.", Toast.LENGTH_LONG).show()
            finish()
            return
        }

        // Restored plans are registered before the first composition
        val initialTracks = viewModel.getRestoredTrackItems().map { data ->
            val tag = viewModel.addTrack(data)
            viewModel.buildTrackRow(tag, data)
        }
        plansLoaded = true

        setContent {
            KcaTheme {
                ExpCalcScreen(
                    viewModel = viewModel,
                    initialTracks = initialTracks,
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

    override fun onDestroy() {
        if (plansLoaded) viewModel.saveTracks()
        super.onDestroy()
    }
}
