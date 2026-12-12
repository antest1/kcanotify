package com.antest1.kcanotify.activity

import android.os.Bundle
import androidx.activity.compose.setContent
import com.antest1.kcanotify.ui.component.KcaComposeActivity
import com.antest1.kcanotify.ui.theme.KcaTheme

class AkashiFilterActivity : KcaComposeActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            KcaTheme {
                AkashiFilterScreen(onBack = { finish() })
            }
        }
    }

    override fun finish() {
        setResult(RESULT_OK)
        super.finish()
    }
}
