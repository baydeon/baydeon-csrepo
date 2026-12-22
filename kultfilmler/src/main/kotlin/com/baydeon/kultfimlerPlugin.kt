package com.baydeon

import android.content.Context
import com.lagradost.cloudstream3.plugins.CloudstreamPlugin
import com.lagradost.cloudstream3.plugins.Plugin

@CloudstreamPlugin
class KultfilmlerPlugin : Plugin() {
    override fun load(context: Context) {
        registerMainAPI(KultfilmlerProvider())
    }
}
