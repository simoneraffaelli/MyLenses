package sr.app.mylenses.ui.settings

import android.app.TimePickerDialog
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.text.format.DateFormat
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import sr.app.mylenses.MyLensesApp
import sr.app.mylenses.R
import sr.app.mylenses.ui.motion.PhoneTilt
import sr.app.mylenses.ui.motion.systemMotionScale
import sr.app.mylenses.ui.screenViewModels
import sr.app.mylenses.utils.notifications.local.NotificationsHelper
import java.time.LocalTime
import java.time.format.DateTimeFormatter

@Composable
internal fun SettingsRoute(onBack: () -> Unit) {
    val model = viewModel<SettingsViewModel>(factory = screenViewModels)
    val context = LocalContext.current
    val app = MyLensesApp.instance
    val state by model.uiState.collectAsStateWithLifecycle(minActiveState = Lifecycle.State.RESUMED)
    val motion by app.motion.collectAsStateWithLifecycle(initialValue = null)
    val host = LocalView.current
    val hasTilt = remember(host) { PhoneTilt(host).available }
    val theme by app.appTheme.collectAsStateWithLifecycle()
    val rotate by app.autoRotateCuriosities.collectAsStateWithLifecycle(initialValue = null)
    var notificationsEnabled by remember { mutableStateOf(NotificationsHelper(context).enabled()) }
    var is24Hour by remember { mutableStateOf(DateFormat.is24HourFormat(context)) }
    LifecycleResumeEffect(context) {
        notificationsEnabled = NotificationsHelper(context).enabled()
        is24Hour = DateFormat.is24HourFormat(context)
        onPauseOrDispose {}
    }
    val locale = LocalConfiguration.current.locales[0]
    val formatter = remember(locale, is24Hour) {
        val pattern = DateFormat.getBestDateTimePattern(locale, if (is24Hour) "Hm" else "hm")
        DateTimeFormatter.ofPattern(pattern, locale)
    }
    LaunchedEffect(state.failed) {
        if (state.failed) {
            Toast.makeText(app, R.string.reminder_save_error, Toast.LENGTH_SHORT).show()
            model.errorShown()
        }
    }

    var pickerStart by rememberSaveable { mutableIntStateOf(-1) }
    if (pickerStart >= 0) {
        ReminderPicker(LocalTime.ofSecondOfDay(pickerStart.toLong()), is24Hour, model::setTime) {
            pickerStart = -1
        }
    }
    SettingsScreen(
        theme = theme,
        time = state.time?.format(formatter),
        saving = state.saving,
        readFailed = state.readFailed,
        notificationsEnabled = notificationsEnabled,
        motion = motion,
        hasTilt = hasTilt,
        systemMotion = systemMotionScale() > 0f,
        onAnimations = app::setAnimations,
        onTilt = app::setTilt,
        autoRotate = rotate,
        onRotate = app::setAutoRotateCuriosities,
        onTheme = app::setAppTheme,
        onTime = {
            val current = model.uiState.value
            if (!current.saving && pickerStart < 0) {
                if (current.readFailed) model.retryRead()
                else (current.retryTime ?: current.time)?.let { pickerStart = it.toSecondOfDay() }
            }
        },
        onNotifications = {
            context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            })
        },
        onBack = onBack
    )
}

// Preserve the platform picker and its unconfirmed selection without a second navigation host.
@Composable
private fun ReminderPicker(start: LocalTime, is24Hour: Boolean, confirm: (LocalTime) -> Unit, close: () -> Unit) {
    val context = LocalContext.current
    fun create() = TimePickerDialog(
        context, { _, hour, minute -> confirm(LocalTime.of(hour, minute)) },
        start.hour, start.minute, is24Hour
    )
    val dialog = rememberSaveable(
        saver = Saver<TimePickerDialog, Bundle>(
            save = { it.onSaveInstanceState() },
            restore = { saved -> create().apply { onRestoreInstanceState(saved) } }
        )
    ) { create() }
    DisposableEffect(dialog) {
        dialog.setOnDismissListener { close() }
        dialog.show()
        onDispose {
            dialog.setOnDismissListener(null)
            dialog.dismiss()
        }
    }
}
