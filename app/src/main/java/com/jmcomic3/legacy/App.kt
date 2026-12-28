package com.jmcomic3.legacy

import android.app.Application
import com.jmcomic3.legacy.compat.ImageLoader
import com.jmcomic3.legacy.core.Prefs
import com.jmcomic3.legacy.core.Session

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        ImageLoader.get(this)
        Session.init(this)
    }
}
