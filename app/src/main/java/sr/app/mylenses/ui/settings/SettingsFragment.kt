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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import sr.app.mylenses.BaseFragment
import sr.app.mylenses.R
import sr.app.mylenses.databinding.SettingsFragmentBinding
import sr.app.mylenses.utils.data.repository.RepositoryManager
import sr.app.mylenses.utils.log.w
import sr.app.mylenses.utils.navigation.safeNavController
import sr.app.mylenses.utils.notifications.local.NotificationsHelper
import java.io.IOException
import java.time.LocalTime
import java.time.format.DateTimeFormatter

class SettingsFragment : BaseFragment<SettingsFragmentBinding>(SettingsFragmentBinding::inflate) {
    private val reminders get() = RepositoryManager.reminders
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
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                binding.notificationsOff.isVisible = !NotificationsHelper(requireContext()).enabled()
                val is24Hour = DateFormat.is24HourFormat(requireContext())
                val locale = resources.configuration.locales[0]
                val pattern = DateFormat.getBestDateTimePattern(locale, if (is24Hour) "Hm" else "hm")
                val formatter = DateTimeFormatter.ofPattern(pattern, locale)
                try {
                    reminders.time.collect { time ->
                        binding.time.text = time.format(formatter)
                        binding.time.setOnClickListener { chooseTime(time, is24Hour) }
                    }
                } catch (failure: IOException) {
                    showError(failure)
                }
            }
        }
    }

    private fun chooseTime(time: LocalTime, is24Hour: Boolean) {
        picker = TimePickerDialog(requireContext(), { _, hour, minute ->
            viewLifecycleOwner.lifecycleScope.launch {
                try {
                    reminders.setTime(LocalTime.of(hour, minute))
                } catch (failure: IOException) {
                    showError(failure)
                }
            }
        }, time.hour, time.minute, is24Hour).apply { show() }
    }

    private fun showError(failure: IOException) {
        w(failure)
        Toast.makeText(requireContext(), R.string.reminder_save_error, Toast.LENGTH_SHORT).show()
    }

    override fun onDestroyView() {
        picker?.dismiss()
        picker = null
        super.onDestroyView()
    }
}
