package com.antest1.kcanotify.activity

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import com.antest1.kcanotify.ui.component.KcaComposeActivity
import com.antest1.kcanotify.ui.theme.KcaTheme
import com.antest1.kcanotify.viewmodel.EquipmentInfoViewModel

class EquipmentInfoActivity : KcaComposeActivity() {
    private val viewModel: EquipmentInfoViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        viewModel.init()
        // The old activity rebuilt the list before wiring the ListView.
        viewModel.loadList()

        setContent {
            KcaTheme {
                EquipmentInfoScreen(
                    viewModel = viewModel,
                    onBack = { finish() },
                )
            }
        }
    }
}
