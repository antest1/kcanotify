package com.antest1.kcanotify.activity

import android.os.Bundle
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import com.antest1.kcanotify.ui.component.KcaComposeActivity
import com.antest1.kcanotify.ui.theme.KcaTheme

class EquipmentListFilterActivity : KcaComposeActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        onBackPressedDispatcher.addCallback(this) { finishWithResult() }
        setContent {
            KcaTheme {
                EquipmentListFilterScreen(onBack = { finishWithResult() })
            }
        }
    }

    private fun finishWithResult() {
        setResult(RESULT_OK)
        finish()
    }
}
