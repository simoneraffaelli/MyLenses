package sr.app.mylenses

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.compose.setContent
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType.IMMEDIATE
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import sr.app.mylenses.ui.navigation.MyLensesNavigation
import sr.app.mylenses.utils.data.repository.RepositoryManager
import sr.app.mylenses.utils.log.LogEvent
import sr.app.mylenses.utils.log.w
import sr.app.mylenses.utils.worker.UpdateResourcesWorker

class MainActivity : AppCompatActivity() {

    private lateinit var appUpdateManager: AppUpdateManager
    private lateinit var installStateUpdatedListener: InstallStateUpdatedListener
    private lateinit var activityResultLauncher: ActivityResultLauncher<IntentSenderRequest>

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            refreshReminders()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        // A pre-Compose task may still contain a NavHostFragment and open DialogFragments.
        // Never restore these windows over the new host. Keep normal saved state thereafter.
        super.onCreate(composeHostState(savedInstanceState))
        // The platform remembers the splash theme from Android 12. On older devices, wait
        // briefly for DataStore without blocking the main thread or delaying a warm start.
        val theme = MyLensesApp.instance.appTheme
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S && theme.value == null) {
            val deadline = SystemClock.uptimeMillis() + 1000L
            splash.setKeepOnScreenCondition { theme.value == null && SystemClock.uptimeMillis() < deadline }
        }
        setContent { MyLensesNavigation() }
        if (savedInstanceState == null) {
            requestNotificationPermission()
        }
        initInAppUpdate()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(COMPOSE_HOST, true)
    }

    private fun refreshReminders() {
        lifecycleScope.launch { RepositoryManager.reminders.refresh() }
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch(Dispatchers.IO) { UpdateResourcesWorker.scheduleIfDue(applicationContext) }
        refreshReminders()

        appUpdateManager
            .appUpdateInfo
            .addOnSuccessListener(this) { appUpdateInfo ->
                if (appUpdateInfo.updateAvailability()
                    == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS
                ) {
                    appUpdateManager.startUpdateFlowForResult(
                        appUpdateInfo,
                        activityResultLauncher,
                        AppUpdateOptions.newBuilder(IMMEDIATE).build()
                    )
                }
            }
    }

    private fun initInAppUpdate() {
        appUpdateManager = AppUpdateManagerFactory.create(baseContext)
        registerInAppUpdateResultWatcher()
        initInstallStateListener()
        checkUpdates()
    }

    private fun initInstallStateListener() {
        installStateUpdatedListener = InstallStateUpdatedListener { installState ->
            if (installState.installStatus() == InstallStatus.DOWNLOADED) appUpdateManager.completeUpdate()
        }
    }

    override fun onStart() {
        super.onStart()
        MyLensesApp.instance.storeAccess.refresh()
        appUpdateManager.registerListener(installStateUpdatedListener)
    }

    override fun onStop() {
        appUpdateManager.unregisterListener(installStateUpdatedListener)
        super.onStop()
    }

    private fun registerInAppUpdateResultWatcher() {
        activityResultLauncher =
            registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
                if (it.resultCode != RESULT_OK) {
                    w(LogEvent.UPDATE_FLOW_FAILED)
                }
            }
    }

    private fun checkUpdates() {
        appUpdateManager.appUpdateInfo.addOnSuccessListener(this) { appUpdateInfo ->
            if (appUpdateInfo.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE
                && appUpdateInfo.isUpdateTypeAllowed(IMMEDIATE)
            ) {

                appUpdateManager.startUpdateFlowForResult(
                    appUpdateInfo,
                    activityResultLauncher,
                    AppUpdateOptions.newBuilder(IMMEDIATE).build()
                )
            }
        }
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return

        val permission = Manifest.permission.POST_NOTIFICATIONS
        if (ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED) {
            notificationPermission.launch(permission)
        }
    }
}

private const val COMPOSE_HOST = "sr.app.mylenses.composeHost"

internal fun composeHostState(saved: Bundle?): Bundle? = saved?.takeIf { it.getBoolean(COMPOSE_HOST) }
