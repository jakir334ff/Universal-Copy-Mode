package com.md.juniversalcopy

import android.app.Application
import com.md.juniversalcopy.data.Repository

class JUniversalApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Warm up Room so the first save from Copy Mode is instant.
        Repository.database(this)
    }
}
