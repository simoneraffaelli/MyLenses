package sr.app.mylenses

import android.app.Application
import android.app.UiModeManager
import android.os.Build
import android.widget.Toast
import androidx.appcompat.app.AppCompatDelegate
import com.google.firebase.crashlytics.FirebaseCrashlytics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import sr.app.mylenses.utils.log.tree.loggly.LogglyTree
import sr.app.mylenses.utils.log.tree.loggly.logglyClient
import sr.app.mylenses.utils.log.LogEvent
import sr.app.mylenses.utils.log.e
import sr.app.mylenses.utils.log.w
import sr.app.mylenses.utils.preferences.AppTheme
import sr.app.mylenses.utils.preferences.MotionPreferences
import sr.app.mylenses.utils.preferences.UiPreferences
import sr.app.mylenses.utils.preferences.UiSwitches
import sr.app.mylenses.utils.preferences.uiDataStore
import sr.app.mylenses.utils.data.store.createStoreAccess
import timber.log.Timber
import java.io.IOException

class MyLensesApp : Application() {
    companion object {

        private lateinit var _instance: MyLensesApp

        val instance: MyLensesApp
            get() {
                return _instance
            }
    }

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    internal val storeAccess by lazy { createStoreAccess(appScope) }
    private val preferences by lazy { UiPreferences(uiDataStore) }
    private val currentTheme = MutableStateFlow<AppTheme?>(null)
    internal val appTheme = currentTheme.asStateFlow()
    private var themeWrite: Job? = null

    override fun onCreate() {
        super.onCreate()
        _instance = this
        if (BuildConfig.DEBUG) {
            Timber.plant(Timber.DebugTree())
        } else {
            if (BuildConfig.LOGGLY_TOKEN.isNotBlank()) {
                Timber.plant(LogglyTree(logglyClient(BuildConfig.LOGGLY_TOKEN)))
            }
            FirebaseCrashlytics.getInstance().isCrashlyticsCollectionEnabled = true
        }
        appScope.launch {
            val saved = try {
                preferences.readTheme()
            } catch (failure: IOException) {
                w(LogEvent.SETTINGS_THEME_READ, failure)
                AppTheme.SYSTEM
            }
            applyTheme(saved)
        }
    }

    // Navigation loads these on startup. Reopening Settings or recreating the activity
    // for a theme change starts with the latest snapshot of all three switches.
    internal val switches by lazy {
        preferences.switches.catch {
            if (it !is IOException) throw it
            w(LogEvent.SETTINGS_SWITCHES_READ, it)
            emit(UiSwitches(MotionPreferences(animations = false), autoRotateCuriosities = false))
        }.stateIn(appScope, SharingStarted.WhileSubscribed(5_000), null)
    }

    internal fun setAnimations(enabled: Boolean) = savePreference { setAnimations(enabled) }
    internal fun setTilt(enabled: Boolean) = savePreference { setTilt(enabled) }
    internal fun setAutoRotateCuriosities(enabled: Boolean) = savePreference { setAutoRotateCuriosities(enabled) }

    private fun savePreference(write: suspend UiPreferences.() -> Unit) {
        appScope.launch {
            try {
                preferences.write()
            } catch (failure: IOException) {
                e(LogEvent.SETTINGS_SWITCHES_WRITE, failure)
                Toast.makeText(this@MyLensesApp, R.string.save_error, Toast.LENGTH_SHORT).show()
            }
        }
    }

    // Let the write finish even if the configuration change recreates the activity.
    internal fun setAppTheme(selection: AppTheme) {
        if (appTheme.value == null || selection == appTheme.value || themeWrite?.isActive == true) return
        themeWrite = appScope.launch {
            try {
                preferences.setTheme(selection)
            } catch (failure: IOException) {
                e(LogEvent.SETTINGS_THEME_WRITE, failure)
                Toast.makeText(this@MyLensesApp, R.string.save_error, Toast.LENGTH_SHORT).show()
                return@launch
            }
            applyTheme(selection)
        }
    }

    private fun applyTheme(selection: AppTheme) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // AUTO clears the per-app override. Never change the device-wide night mode.
            getSystemService(UiModeManager::class.java)?.setApplicationNightMode(
                when (selection) {
                    AppTheme.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
                    AppTheme.LIGHT -> UiModeManager.MODE_NIGHT_NO
                    AppTheme.DARK -> UiModeManager.MODE_NIGHT_YES
                }
            )
        } else {
            AppCompatDelegate.setDefaultNightMode(
                when (selection) {
                    AppTheme.SYSTEM -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                    AppTheme.LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
                    AppTheme.DARK -> AppCompatDelegate.MODE_NIGHT_YES
                }
            )
        }
        currentTheme.value = selection
    }
}
