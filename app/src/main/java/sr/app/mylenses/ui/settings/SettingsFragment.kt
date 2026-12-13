package sr.app.mylenses.ui.settings

import android.app.Dialog
import android.app.TimePickerDialog
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.text.format.DateFormat
import android.view.View
import android.widget.Toast
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import sr.app.mylenses.BaseFragment
import sr.app.mylenses.MyLensesApp
import sr.app.mylenses.R
import sr.app.mylenses.databinding.SettingsFragmentBinding
import sr.app.mylenses.ui.motion.PhoneTilt
import sr.app.mylenses.ui.motion.systemMotionScale
import sr.app.mylenses.ui.screenViewModels
import sr.app.mylenses.ui.theme.IndacoScreen
import sr.app.mylenses.utils.navigation.safeNavController
import sr.app.mylenses.utils.notifications.local.NotificationsHelper
import java.time.LocalTime
import java.time.format.DateTimeFormatter

class SettingsFragment : BaseFragment<SettingsFragmentBinding>(SettingsFragmentBinding::inflate) {
    private val viewModel: SettingsViewModel by viewModels { screenViewModels }
    private var notificationsEnabled by mutableStateOf(true)
    private var is24Hour by mutableStateOf(false)

    override fun onResume() {
        super.onResume()
        notificationsEnabled = NotificationsHelper(requireContext()).enabled()
        is24Hour = DateFormat.is24HourFormat(requireContext())
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val app = MyLensesApp.instance
        binding.root.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        binding.root.setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle(minActiveState = Lifecycle.State.RESUMED)
            val motion by app.motion.collectAsStateWithLifecycle(initialValue = null)
            val host = LocalView.current
            val hasTilt = remember(host) { PhoneTilt(host).available }
            val theme by app.appTheme.collectAsStateWithLifecycle()
            val rotate by app.autoRotateCuriosities.collectAsStateWithLifecycle(initialValue = null)
            val locale = LocalConfiguration.current.locales[0]
            val formatter = remember(locale, is24Hour) {
                val pattern = DateFormat.getBestDateTimePattern(locale, if (is24Hour) "Hm" else "hm")
                DateTimeFormatter.ofPattern(pattern, locale)
            }
            LaunchedEffect(state.failed) {
                if (state.failed) {
                    Toast.makeText(app, R.string.reminder_save_error, Toast.LENGTH_SHORT).show()
                    viewModel.errorShown()
                }
            }
            IndacoScreen {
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
                    onTime = ::chooseTime,
                    onNotifications = ::openNotificationSettings,
                    onBack = {
                        safeNavController?.takeIf { it.currentDestination?.id == R.id.settingsFragment }
                            ?.popBackStack()
                    }
                )
            }
        }
    }

    private fun openNotificationSettings() {
        startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, requireContext().packageName)
        })
    }

    private fun chooseTime() {
        val state = viewModel.uiState.value
        if (state.saving) return
        if (state.readFailed) {
            viewModel.retryRead()
            return
        }
        val time = state.retryTime ?: state.time ?: return
        val manager = childFragmentManager
        if (manager.isStateSaved || manager.findFragmentByTag(PICKER) != null) return
        ReminderTimeDialog().apply {
            arguments = Bundle().apply {
                putInt("hour", time.hour)
                putInt("minute", time.minute)
            }
        }.showNow(manager, PICKER)
    }

    private companion object {
        const val PICKER = "reminderTime"
    }
}

// Let FragmentManager restore the open system picker, including an unconfirmed edit.
class ReminderTimeDialog : DialogFragment() {
    private val viewModel: SettingsViewModel by viewModels({ requireParentFragment() }) { screenViewModels }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val args = requireArguments()
        return TimePickerDialog(
            requireContext(),
            { _, hour, minute -> viewModel.setTime(LocalTime.of(hour, minute)) },
            args.getInt("hour"),
            args.getInt("minute"),
            DateFormat.is24HourFormat(requireContext())
        )
    }
}
