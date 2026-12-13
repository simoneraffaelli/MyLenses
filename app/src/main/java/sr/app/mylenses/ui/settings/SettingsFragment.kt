package sr.app.mylenses.ui.settings

import android.app.TimePickerDialog
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.text.format.DateFormat
import android.view.View
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import sr.app.mylenses.BaseFragment
import sr.app.mylenses.R
import sr.app.mylenses.databinding.SettingsFragmentBinding
import sr.app.mylenses.ui.collectState
import sr.app.mylenses.ui.screenViewModels
import sr.app.mylenses.utils.navigation.safeNavController
import sr.app.mylenses.utils.notifications.local.NotificationsHelper
import java.time.LocalTime
import java.time.format.DateTimeFormatter

class SettingsFragment : BaseFragment<SettingsFragmentBinding>(SettingsFragmentBinding::inflate) {
    private val viewModel: SettingsViewModel by viewModels { screenViewModels }
    private var picker: TimePickerDialog? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        ViewCompat.setOnApplyWindowInsetsListener(view) { root, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            root.updatePadding(top = bars.top, bottom = bars.bottom)
            insets
        }
        binding.back.setOnClickListener { safeNavController?.popBackStack() }
        binding.notificationsOff.setOnClickListener {
            startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, requireContext().packageName)
            })
        }
        collectState(viewModel.uiState, Lifecycle.State.RESUMED) { state ->
            binding.notificationsOff.isVisible = !NotificationsHelper(requireContext()).enabled()
            binding.time.isEnabled = !state.saving && (state.time != null || state.readFailed)
            if (state.readFailed) {
                binding.time.setText(R.string.reminder_retry_read)
                binding.time.setOnClickListener { viewModel.retryRead() }
            }
            state.time?.let { time ->
                val is24Hour = DateFormat.is24HourFormat(requireContext())
                val locale = resources.configuration.locales[0]
                val pattern = DateFormat.getBestDateTimePattern(locale, if (is24Hour) "Hm" else "hm")
                binding.time.text = time.format(DateTimeFormatter.ofPattern(pattern, locale))
                binding.time.setOnClickListener { chooseTime(state.retryTime ?: time, is24Hour) }
            }
            if (state.failed) {
                Toast.makeText(requireContext(), R.string.reminder_save_error, Toast.LENGTH_SHORT).show()
                viewModel.errorShown()
            }
        }
    }

    private fun chooseTime(time: LocalTime, is24Hour: Boolean) {
        picker = TimePickerDialog(requireContext(), { _, hour, minute ->
            viewModel.setTime(LocalTime.of(hour, minute))
        }, time.hour, time.minute, is24Hour).apply { show() }
    }

    override fun onDestroyView() {
        picker?.dismiss()
        picker = null
        super.onDestroyView()
    }
}
