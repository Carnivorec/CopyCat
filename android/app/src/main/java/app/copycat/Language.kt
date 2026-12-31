package app.copycat

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import java.util.Locale

class CopyCatApp : Application() {
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        Language.init(this)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        Language.init(this)
    }
}

object Language {
    private lateinit var app: Application
    private val prefs get() = app.getSharedPreferences("language", Context.MODE_PRIVATE)
    private var current by mutableStateOf<Resources?>(null)
    val resources get() = checkNotNull(current)
    val locale: Locale get() = resources.configuration.locales[0]

    fun init(application: Application) {
        app = application
        current = localized(app, resolve(prefs.getString("language", "auto")))
    }

    private fun resolve(language: String?): Locale {
        val code = when (language) {
            "zh", "en" -> language
            else -> Resources.getSystem().configuration.locales[0].language
        }
        return if (code == "zh") Locale.SIMPLIFIED_CHINESE else Locale.ENGLISH
    }

    private fun localized(context: Context, locale: Locale): Resources =
        context.createConfigurationContext(Configuration().apply { setLocale(locale) }).resources

    fun sync(preference: String, actual: String = preference) {
        if (prefs.getString("language", "auto") != preference) {
            prefs.edit().putString("language", preference).apply()
        }
        val next = resolve(actual)
        if (locale != next) {
            current = localized(app, next)
            Notifier.channel(app)
        }
    }

    fun message(raw: String): String = when {
        raw == "仅允许 CopyCat 应用调用" -> resources.getString(R.string.only_app)
        raw == "只能打开收到的文件" -> resources.getString(R.string.received_only)
        raw == "文件数量不合适" -> resources.getString(R.string.invalid_file_count)
        raw.startsWith("无法打开：") -> resources.getString(R.string.open_reason, raw.substringAfter("："))
        raw == "守护进程无法停止，没有删除任何文件" -> resources.getString(R.string.daemon_wipe_failed)
        raw == "看门狗无法停止，没有删除任何文件" -> resources.getString(R.string.watchdog_wipe_failed)
        raw.startsWith("未能删除 ") -> resources.getString(R.string.delete_failed, raw.substringAfter(' '))
        raw.startsWith("用法: ") -> resources.getString(R.string.usage, raw.substringAfter(' '))
        else -> raw
    }

    @Composable
    fun Content(content: @Composable () -> Unit) {
        val base = LocalContext.current
        val language = locale
        val context = remember(base, LocalConfiguration.current, language) {
            val translated = localized(base, language)
            object : ContextWrapper(base) {
                override fun getResources() = translated
            }
        }
        CompositionLocalProvider(
            LocalContext provides context,
            LocalResources provides context.resources,
            LocalConfiguration provides context.resources.configuration,
            content = content,
        )
    }
}
