package com.island.dynamic.core.util

import android.content.Context
import android.content.res.Configuration
import com.island.dynamic.domain.model.AppLanguage
import java.util.Locale

object LocaleHelper {

    fun localizedContext(base: Context, language: AppLanguage): Context {
        val targetLocale = when (language) {
            AppLanguage.SYSTEM -> return base
            AppLanguage.ENGLISH -> Locale("en")
            AppLanguage.BANGLA -> Locale("bn")
        }
        val config = Configuration(base.resources.configuration)
        config.setLocale(targetLocale)
        return base.createConfigurationContext(config)
    }
}
