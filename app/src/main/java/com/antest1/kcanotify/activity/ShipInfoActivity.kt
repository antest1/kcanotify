package com.antest1.kcanotify.activity

import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import com.antest1.kcanotify.ui.component.KcaComposeActivity
import com.antest1.kcanotify.ui.theme.KcaTheme
import com.antest1.kcanotify.viewmodel.ShipInfoViewModel

class ShipInfoActivity : KcaComposeActivity() {
    private val viewModel: ShipInfoViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!viewModel.init()) {
            Toast.makeText(applicationContext, "Error loading Exp Ship Info", Toast.LENGTH_LONG)
                .show()
            finish()
            return
        }

        // The old activity rebuilt the list in onCreate, before the first draw.
        viewModel.loadList()

        setContent {
            KcaTheme {
                ShipInfoScreen(
                    viewModel = viewModel,
                    onBack = { finish() },
                )
            }
        }
    }
}
