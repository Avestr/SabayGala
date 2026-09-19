package com.example.sabaygala.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.viewbinding.ViewBinding

/**
 * A base class for all fragments in the app to reduce ViewBinding boilerplate and ensure
 * proper lifecycle management of the binding object.
 *
 * This class handles the initialization and nullification of the [ViewBinding] instance.
 * Subclasses should provide the [bindingInflater] in their constructor.
 *
 * @param VB The type of the [ViewBinding] class associated with the fragment.
 * @property bindingInflater A lambda function that inflates the specific ViewBinding.
 */
abstract class BaseFragment<VB : ViewBinding>(
    private val bindingInflater: (LayoutInflater, ViewGroup?, Boolean) -> VB
) : Fragment() {

    /**
     * Backing field for the binding. This is nullable and will be cleared in [onDestroyView].
     */
    protected var _binding: VB? = null

    /**
     * The binding instance for the fragment.
     * Accessing this property before [onCreateView] or after [onDestroyView] will throw a [NullPointerException].
     * Use this property to access UI elements in the fragment.
     */
    protected val binding get() = _binding!!

    /**
     * Standard Fragment lifecycle method to create the view.
     * It uses the [bindingInflater] to initialize the ViewBinding and returns the root view.
     *
     * @param inflater The LayoutInflater object that can be used to inflate any views in the fragment.
     * @param container If non-null, this is the parent view that the fragment's UI should be attached to.
     * @param savedInstanceState If non-null, this fragment is being re-constructed from a previous saved state.
     * @return The root view of the inflated binding.
     */
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        _binding = bindingInflater.invoke(inflater, container, false)
        return binding.root
    }

    /**
     * Standard Fragment lifecycle method called when the view is being destroyed.
     * This method nullifies the [_binding] reference to prevent memory leaks, as the
     * fragment's view lifecycle can be shorter than the fragment itself.
     */
    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
