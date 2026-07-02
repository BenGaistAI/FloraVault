package com.example.floravault.ui

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel

class TabViewModel : ViewModel() {

    private val _selectedTab = MutableLiveData(1) // default: Garden
    val selectedTab: LiveData<Int> = _selectedTab

    fun setTab(position: Int) {
        if (_selectedTab.value != position) _selectedTab.value = position
    }
}
