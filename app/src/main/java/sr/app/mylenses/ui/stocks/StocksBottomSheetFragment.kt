package sr.app.mylenses.ui.stocks

import android.os.Bundle
import android.view.View
import androidx.lifecycle.lifecycleScope
import androidx.navigation.navGraphViewModels
import kotlinx.coroutines.launch
import sr.app.mylenses.BaseBottomSheetDialog
import sr.app.mylenses.R
import sr.app.mylenses.databinding.StocksBottomSheetFragmentBinding
import sr.app.mylenses.ui.MainNavGraphViewModel

class StocksBottomSheetFragment :
    BaseBottomSheetDialog<StocksBottomSheetFragmentBinding>(StocksBottomSheetFragmentBinding::inflate) {

    private val viewModel: MainNavGraphViewModel by navGraphViewModels(R.id.main_nav_graph)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.save.isEnabled = false
        viewModel.stocks.observe(viewLifecycleOwner) {
            binding.stocks.setText(String.format(resources.configuration.locales[0], "%d", it))
            binding.save.isEnabled = true
        }

        binding.reset.setOnClickListener { saveStocks(0) }
        binding.save.setOnClickListener { saveStocks(binding.stocks.text.toString().toIntOrNull() ?: 0) }
    }

    private fun saveStocks(stocks: Int) {
        binding.save.isEnabled = false
        binding.reset.isEnabled = false
        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.setStocks(stocks)
            dismiss()
        }
    }
}
