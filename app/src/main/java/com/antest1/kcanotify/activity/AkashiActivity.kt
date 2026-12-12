package com.antest1.kcanotify.activity

import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import com.antest1.kcanotify.KcaApiData
import com.antest1.kcanotify.KcaUtils
import com.antest1.kcanotify.R
import com.antest1.kcanotify.ui.component.KcaComposeActivity
import com.antest1.kcanotify.ui.theme.KcaTheme
import com.antest1.kcanotify.viewmodel.AkashiViewModel

class AkashiActivity : KcaComposeActivity() {
    private val viewModel: AkashiViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!viewModel.init()) {
            Toast.makeText(applicationContext, "Error Loading Akashi Data", Toast.LENGTH_LONG).show()
        } else {
            KcaUtils.showDataLoadErrorToast(applicationContext, getString(R.string.download_check_error))
            if (KcaApiData.getKcItemStatusById(2, "name") == null) {
                Toast.makeText(
                    applicationContext,
                    getString(R.string.kca_toast_get_data_at_settings_2),
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
        setContent {
            KcaTheme {
                AkashiScreen(
                    viewModel = viewModel,
                    onBack = { finish() },
                )
            }
        }
    }
}
