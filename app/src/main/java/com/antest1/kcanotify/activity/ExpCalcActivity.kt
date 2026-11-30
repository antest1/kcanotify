package com.antest1.kcanotify.activity

import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import com.antest1.kcanotify.ui.component.KcaComposeActivity
import com.antest1.kcanotify.ui.theme.KcaTheme
import com.antest1.kcanotify.viewmodel.ExpCalcViewModel

class ExpCalcActivity : KcaComposeActivity() {
    private val viewModel: ExpCalcViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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

        setContent {
            KcaTheme {
                ExpCalcScreen(
                    viewModel = viewModel,
                    initialTracks = initialTracks,
                    onBack = { finish() },
                )
            }
        }
    }

    override fun onDestroy() {
        viewModel.saveTracks()
        super.onDestroy()
    }
}
