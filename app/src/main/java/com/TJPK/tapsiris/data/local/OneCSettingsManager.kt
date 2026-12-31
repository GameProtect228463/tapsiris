package com.TJPK.tapsiris.data.local

import android.content.Context
import com.TJPK.tapsiris.data.remote.ServerConfig

class OneCSettingsManager(context: Context) {
    init {
        context.getSharedPreferences("one_c_config_prefs", 0).edit().clear().apply()
    }
    fun getConfig() = ServerConfig()
}
