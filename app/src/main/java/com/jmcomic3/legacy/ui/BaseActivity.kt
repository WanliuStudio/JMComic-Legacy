package com.jmcomic3.legacy.ui

import android.content.Context
import androidx.appcompat.app.AppCompatActivity
import com.jmcomic3.legacy.core.LocaleHelper

/** 让所有页面统一应用当前语言，切换语言时无需重启应用。 */
abstract class BaseActivity : AppCompatActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrap(newBase))
    }
}
