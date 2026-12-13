package sr.app.mylenses.ui.addnewlenses

import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import androidx.navigation.fragment.navArgs
import kotlinx.coroutines.flow.combine
import org.joda.time.DateTime
import org.joda.time.LocalDate
import sr.app.mylenses.BaseFragment
import sr.app.mylenses.databinding.LensFragmentBinding
import sr.app.mylenses.ui.calendarDays
import sr.app.mylenses.ui.collectState
import sr.app.mylenses.utils.data.enums.Duration
import sr.app.mylenses.utils.data.enums.Type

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
        binding.spinner.onItemSelectedListener = null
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
            // Show an existing opening day even when travelling moved the clock back.
            val last = maxOf(today, date.toLocalDate())
            val first = firstPickerDay(date.year, DateTime.now().withDate(last))
            setFirstVisibleDate(first.year, first.monthOfYear - 1, first.dayOfMonth)
            setLastVisibleDate(last.year, last.monthOfYear - 1, last.dayOfMonth)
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

// TimelineView counts whole 24-hour intervals. Starting in winter can hide today in summer.
// Extend the past range to the nearest month with a matching offset, keeping the selected limit visible.
internal fun firstPickerDay(openingYear: Int, now: DateTime): LocalDate {
    val january = LocalDate(minOf(openingYear, now.year) - 1, 1, 1)
    val offset = now.zone.getOffset(now.millis)
    return (0..11).asSequence().map { january.minusMonths(it) }.firstOrNull {
        now.zone.getOffset(now.withDate(it).millis) >= offset
    } ?: january
}
