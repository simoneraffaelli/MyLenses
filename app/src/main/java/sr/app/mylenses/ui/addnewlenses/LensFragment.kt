package sr.app.mylenses.ui.addnewlenses

import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import androidx.navigation.fragment.navArgs
import org.joda.time.LocalDate
import kotlinx.coroutines.flow.combine
import sr.app.mylenses.BaseFragment
import sr.app.mylenses.databinding.LensFragmentBinding
import sr.app.mylenses.ui.calendarDays
import sr.app.mylenses.ui.collectState
import sr.app.mylenses.utils.data.enums.Duration
import sr.app.mylenses.utils.data.enums.Type
import java.util.Calendar

class LensFragment : BaseFragment<LensFragmentBinding>(LensFragmentBinding::inflate) {
    private val args by navArgs<LensFragmentArgs>()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val editor = (requireParentFragment() as LensEditorBottomSheetFragment).viewModel
        val eye = args.lensTypeArgKey
        var lastDay: LocalDate? = null
        collectState(editor.uiState.combine(calendarDays()) { state, today -> state to today }) { (state, today) ->
            val draft = if (eye == Type.Left) state.left else state.right
            binding.root.visibility = if (draft != null) View.VISIBLE else View.INVISIBLE
            if (draft != null && lastDay != today) {
                lastDay = today
                setup(editor, eye, draft, today)
            }
            val editable = !state.saving && !state.stale
            binding.spinner.isEnabled = editable
            binding.datepicker.isEnabled = editable
            if (draft != null && state.failed) {
                val date = draft.start
                binding.datepicker.setSelectedDate(date.year, date.monthOfYear - 1, date.dayOfMonth)
            }
        }
    }

    private fun setup(editor: LensEditorViewModel, eye: Type, draft: LensDraft, today: LocalDate) {
        binding.spinner.adapter = ArrayAdapter(
            requireContext(), android.R.layout.simple_spinner_item, Duration.labels
        ).apply { setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
        binding.spinner.setSelection(draft.duration.ordinal)
        binding.spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>, item: View, position: Int, id: Long) {
                editor.selectDuration(eye, Duration.fromIndex(position))
            }

            override fun onNothingSelected(parent: AdapterView<*>) = Unit
        }
        val date = draft.start
        binding.datepicker.apply {
            setOnDateSelectedListener(null)
            setFirstVisibleDate(date.year - 1, Calendar.JANUARY, 1)
            setLastVisibleDate(today.year, today.monthOfYear - 1, today.dayOfMonth)
            setSelectedDate(date.year, date.monthOfYear - 1, date.dayOfMonth)
            setOnDateSelectedListener { year, month, day, _ ->
                val selected = LocalDate(year, month + 1, day)
                editor.selectDay(eye, selected)
                val state = editor.uiState.value
                val accepted = if (eye == Type.Left) state.left else state.right
                val actual = accepted?.start?.toLocalDate()
                if (actual != null && actual != selected) {
                    setSelectedDate(actual.year, actual.monthOfYear - 1, actual.dayOfMonth)
                }
            }
        }
    }

    override fun onDestroyView() {
        binding.spinner.onItemSelectedListener = null
        binding.datepicker.setOnDateSelectedListener(null)
        super.onDestroyView()
    }
}
