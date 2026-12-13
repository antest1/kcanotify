package com.antest1.kcanotify.activity

import android.app.Activity
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.addCallback
import com.antest1.kcanotify.ui.component.KcaComposeActivity
import com.antest1.kcanotify.ui.theme.KcaTheme

class ShipInfoFilterActivity : KcaComposeActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        onBackPressedDispatcher.addCallback(this) { finishWithResult() }
        setContent {
            KcaTheme {
                ShipInfoFilterScreen(onBack = { finishWithResult() })
            }
        }
    }

    private fun finishWithResult() {
        setResult(Activity.RESULT_OK)
        finish()
    }
}
