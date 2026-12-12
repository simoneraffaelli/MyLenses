package sr.app.mylenses.view.viewpager

import androidx.fragment.app.Fragment
import androidx.viewpager2.adapter.FragmentStateAdapter
import sr.app.mylenses.ui.addnewlenses.LensFragment
import sr.app.mylenses.ui.addnewlenses.LensFragmentArgs
import sr.app.mylenses.utils.data.enums.Type

internal class LensPagerAdapter(fragment: Fragment) : FragmentStateAdapter(fragment) {

    override fun getItemCount() = 2

    override fun createFragment(position: Int) = LensFragment().apply {
        val eye = if (position == 0) Type.Left else Type.Right
        arguments = LensFragmentArgs(eye).toBundle()
    }
}
