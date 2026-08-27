package me.bocheng.gadgetlab.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import me.bocheng.gadgetlab.GadgetLabApplication
import me.bocheng.gadgetlab.settings.AppSettings

class SettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val store = (application as GadgetLabApplication).appSettingsStore

    val settings = store.settings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = AppSettings(),
    )

    fun setShowNonDefaultAospGadgets(enabled: Boolean) {
        viewModelScope.launch {
            store.setShowNonDefaultAospGadgets(enabled)
        }
    }
}
