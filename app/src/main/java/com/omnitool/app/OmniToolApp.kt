package com.omnitool.app

import android.app.Application
import com.omnitool.app.nfc.HceStateManager
import com.omnitool.app.nfc.NfcDumpStore

class OmniToolApp : Application() {
    override fun onCreate() {
        super.onCreate()
        NfcDumpStore.init(this)
        HceStateManager.init(this)
    }
}
