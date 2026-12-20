package com.omnitool.app

import android.app.Application
import com.omnitool.app.nfc.HceStateManager
import com.omnitool.app.nfc.NfcDumpStore
import com.omnitool.app.ui.theme.ThemeController

class OmniToolApp : Application() {
    override fun onCreate() {
        super.onCreate()
        ThemeController.init(this)
        NfcDumpStore.init(this)
        HceStateManager.init(this)
    }
}
