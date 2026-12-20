package com.example

import android.app.Application
import android.util.Log
import com.ccpp.pgw.sdk.android.builder.PGWSDKParamsBuilder
import com.ccpp.pgw.sdk.android.core.PGWSDK
import com.ccpp.pgw.sdk.android.enums.APIEnvironment

/**
 * Initializes the official 2C2P Payment Gateway (PGW) Android SDK on application startup
 * per https://developer.2c2p.com/docs/sdk-how-to-integrate.
 */
class VeloPayApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        try {
            val params = PGWSDKParamsBuilder(this, APIEnvironment.Sandbox).build()
            PGWSDK.initialize(params)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize 2C2P PGW SDK", e)
        }
    }

    companion object {
        private const val TAG = "VeloPayApp"
    }
}
