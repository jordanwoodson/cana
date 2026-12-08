package io.github.samolego.canta.ui.viewmodel

import io.github.samolego.canta.ops.CanaServices
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import io.github.samolego.canta.data.CantaSettings
import io.github.samolego.canta.util.BloatListUrlEditor
import io.github.samolego.canta.data.bloat.DEFAULT_BLOAT_URL
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val settingsStore: CantaSettings,
) : ViewModel() {

    private val _autoUpdateBloatList = MutableStateFlow(true)
    val autoUpdateBloatList = _autoUpdateBloatList.asStateFlow()

    private val urlEditor = BloatListUrlEditor(persist = settingsStore::setBloatListUrl)
    val bloatListUrlEditorState = urlEditor.state

    private val _bloatUnmeteredOnly = MutableStateFlow(false)
    val bloatUnmeteredOnly = _bloatUnmeteredOnly.asStateFlow()

    private val _allowUnsafeUninstalls = MutableStateFlow(false)
    val allowUnsafeUninstall = _allowUnsafeUninstalls.asStateFlow()


    private val _authEnabled = MutableStateFlow(false)
    val authEnabled = _authEnabled.asStateFlow()

    init {
        observeAutoUpdateBloatList()
        observeBloatListUrl()
        settingsStore.bloatUnmeteredOnlyFlow.onEach { _bloatUnmeteredOnly.value = it }.launchIn(viewModelScope)
        observeAllowUnsafeUninstalls()
        observeAuthEnabled()
    }

    private fun observeAutoUpdateBloatList() {
        settingsStore
                .autoUpdateBloatListFlow
                .onEach { _autoUpdateBloatList.value = it }
                .launchIn(viewModelScope)
    }

    private fun observeAllowUnsafeUninstalls() {
        settingsStore
            .allowUnsafeUninstallsFlow
            .onEach { _allowUnsafeUninstalls.value = it }
            .launchIn(viewModelScope)
    }

    private fun observeAuthEnabled() {
        settingsStore
            .authEnabledFlow
            .onEach { _authEnabled.value = it }
            .launchIn(viewModelScope)
    }

    private fun observeBloatListUrl() {
        settingsStore.bloatListUrlFlow.onEach {
            urlEditor.observeSaved(it)
        }.launchIn(viewModelScope)
    }

    fun saveAutoUpdateBloatList(autoupdate: Boolean) {
        viewModelScope.launch { settingsStore.setAutoUpdateBloatList(autoupdate) }
    }

    fun beginBloatListUrlEdit() = urlEditor.begin()
    fun editBloatListUrl(draft: String) = urlEditor.edit(draft)
    fun cancelBloatListUrlEdit() = urlEditor.cancel()
    fun resetBloatListUrlDraft() = urlEditor.edit(DEFAULT_BLOAT_URL)
    fun saveBloatListUrlDraft() { viewModelScope.launch { urlEditor.save() } }

    fun saveBloatUnmeteredOnly(value: Boolean) {
        viewModelScope.launch { settingsStore.setBloatUnmeteredOnly(value) }
    }

    fun saveAllowUnsafeUninstalls(allow: Boolean) {
        viewModelScope.launch { settingsStore.setAllowUnsafeUninstalls(allow) }
    }

    fun saveAuthEnabled(authEnabled: Boolean) {
        viewModelScope.launch { settingsStore.setAuthEnabled(authEnabled) }
    }
}

// Factory to create SettingsViewModel with required dependencies using manual dependency injection
// as this app opt no to choose any other DI framework so i tried manual DI
class SettingsViewModelFactory : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
        if (modelClass.isAssignableFrom(SettingsViewModel::class.java)) {
            val settingsStore = CanaServices.getInstance().settings
            return SettingsViewModel(settingsStore) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
