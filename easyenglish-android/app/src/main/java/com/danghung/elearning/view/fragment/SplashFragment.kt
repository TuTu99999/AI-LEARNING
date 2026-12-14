package com.danghung.elearning.view.fragment

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withResumed
import com.danghung.elearning.databinding.FragmentSplashBinding
import com.danghung.elearning.viewmodel.CommomVM
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch


class SplashFragment : BaseFragment<FragmentSplashBinding, CommomVM>() {
    companion object {
        val TAG: String = SplashFragment::class.java.name
    }

    override fun getClassVM(): Class<CommomVM> = CommomVM::class.java

    override fun initViewBinding(
        inflater: LayoutInflater, container: ViewGroup?
    ): FragmentSplashBinding = FragmentSplashBinding.inflate(inflater, container, false)

    override fun initViews() {
        viewLifecycleOwner.lifecycleScope.launch {
            delay(2000)
            viewLifecycleOwner.lifecycle.withResumed {
                callBack.showFragment(OnboardingFragment.TAG, null, false)
            }
        }
    }

}
