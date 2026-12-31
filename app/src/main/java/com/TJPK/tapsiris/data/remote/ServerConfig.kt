package com.TJPK.tapsiris.data.remote

import com.TJPK.tapsiris.BuildConfig
import com.TJPK.tapsiris.data.localSource

class ServerConfig {
    val serverUrl = BuildConfig.TAPSIRIS_URL.trimEnd('/')
    val isDemoMode = localSource != null
}
