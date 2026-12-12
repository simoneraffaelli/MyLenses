package sr.app.mylenses.ui.charts

import android.animation.ValueAnimator
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.view.View
import androidx.core.text.bold
import androidx.fragment.app.viewModels
import com.google.android.material.transition.MaterialContainerTransform
import sr.app.mylenses.BaseFragment
import sr.app.mylenses.R
import sr.app.mylenses.databinding.ChartsFragmentBinding
import sr.app.mylenses.ui.collectState
import sr.app.mylenses.ui.screenViewModels
import sr.app.mylenses.utils.data.enums.Duration
import sr.app.mylenses.utils.lang.StringsManager
import sr.app.mylenses.view.gone
import sr.app.mylenses.view.visible

class ChartsFragment : BaseFragment<ChartsFragmentBinding>(ChartsFragmentBinding::inflate) {

    private val viewModel: ChartsViewModel by viewModels { screenViewModels }
    private val animators = mutableListOf<ValueAnimator>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        sharedElementEnterTransition = MaterialContainerTransform().apply {
            duration = 600
            fadeMode = MaterialContainerTransform.FADE_MODE_THROUGH
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.barChart.animate(listOf())
        binding.donutChart.animate(listOf())

        collectState(viewModel.uiState) { state ->
            stopAnimations()
            if (state.total == 0) {
                binding.noDataContainer.visible()
                binding.scrollview.gone()
                return@collectState
            }
            binding.noDataContainer.gone()
            binding.scrollview.visible()
            val bars = Duration.entries.filterNot { it == Duration.undefined }.map {
                getBarChartDescription(it.name.lowercase()) to (state.byDuration[it] ?: 0).toFloat()
            }
            animateSubtitleTextView(state.total)
            animateDonutChartDesc(state.withinDeadline, state.overdue)
            buildCharts(bars, listOf(state.withinDeadline.toFloat(), state.overdue.toFloat()))
        }
    }

    private fun stopAnimations() {
        animators.forEach {
            it.removeAllUpdateListeners()
            it.cancel()
        }
        animators.clear()
    }

    override fun onDestroyView() {
        stopAnimations()
        super.onDestroyView()
    }

    private fun buildCharts(barSet: List<Pair<String, Float>>, donutSet: List<Float>) {
        /**
         * Bar Chart
         */
        binding.barChart.animation.duration = animationDuration
        binding.barChart.animate(barSet)

        /**
         * Donut Chart
         */
        binding.donutChart.donutColors = intArrayOf(
            resources.getColor(R.color.lensesUsedWithinDeadline, requireActivity().theme),
            resources.getColor(R.color.lensesUsedOutOfDeadline, requireActivity().theme)
        )
        binding.donutChart.animation.duration = animationDuration
        binding.donutChart.donutTotal = donutSet.sum()
        binding.donutChart.animate(donutSet)
    }

    private fun animateDonutChartDesc(endValue1: Int, endValue2: Int) {
        val originalStr = StringsManager.get("lensesDeadlineRespected").split('|')
        val animator = ValueAnimator.ofInt(0, intArrayOf(endValue1, endValue2).max())
        animator.duration = animationDuration
        animator.addUpdateListener { animation ->
            binding.donutChartDesc.text = SpannableStringBuilder()
                .append(originalStr[0])
                .bold { append(" ${(animation.animatedValue as Int).coerceAtMost(endValue1)} ") }
                .append(originalStr[1])
                .bold { append(" ${(animation.animatedValue as Int).coerceAtMost(endValue2)} ") }
                .append(originalStr[2])
        }
        animators.add(animator)
        animator.start()
    }

    private fun animateSubtitleTextView(endValue: Int) {
        val originalStr = StringsManager.get("lensesUsed").split('|')
        val animator = ValueAnimator.ofInt(0, endValue)
        animator.duration = animationDuration
        animator.addUpdateListener { animation ->
            binding.lineChartDescription.text = SpannableStringBuilder()
                .append(originalStr[0])
                .bold { append(" ${animation.animatedValue} ") }
                .append(originalStr[1])
        }
        animators.add(animator)
        animator.start()
    }

    private fun getBarChartDescription(key: String): String {
        val str = StringsManager.get(key)
        return str.takeIf { it.length > 10 }?.let { "${it.take(8)}…" } ?: str
    }

    companion object {
        const val animationDuration = 1000L
    }
}
