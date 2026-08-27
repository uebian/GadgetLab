package me.bocheng.gadgetlab.ui.filesystem

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.bocheng.gadgetlab.GadgetLabApplication

internal data class FileSelectorUiState(
    val currentPath: String = File.separator,
    val directories: List<String> = emptyList(),
    val files: List<String> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null,
)

internal class FileSelectorViewModel(application: Application) : AndroidViewModel(application) {
    private val rootSessionManager = (application as GadgetLabApplication).rootSessionManager
    private val mutableState = MutableStateFlow(FileSelectorUiState())
    val state = mutableState.asStateFlow()
    private var loadJob: Job? = null

    fun open(path: String) {
        loadJob?.cancel()
        mutableState.value = mutableState.value.copy(isLoading = true, error = null)
        loadJob = viewModelScope.launch {
            runCatching {
                val fileSystem = checkNotNull(rootSessionManager.fileSystemManager) {
                    "The root file system is not connected"
                }
                withContext(Dispatchers.IO) {
                    val directory = fileSystem.getFile(path.ifBlank { File.separator }).canonicalFile
                    require(directory.isDirectory) {
                        "Directory does not exist: ${directory.path}"
                    }
                    val children = checkNotNull(directory.listFiles()) {
                        "Unable to read directory: ${directory.path}"
                    }
                    val comparator = compareBy<String>(
                        { it.lowercase(Locale.ROOT) },
                        { it },
                    )
                    FileSelectorUiState(
                        currentPath = directory.path,
                        directories = children
                            .filter(File::isDirectory)
                            .map(File::getName)
                            .sortedWith(comparator),
                        files = children
                            .filter(File::isFile)
                            .map(File::getName)
                            .sortedWith(comparator),
                    )
                }
            }.onSuccess { result ->
                mutableState.value = result
            }.onFailure { error ->
                mutableState.value = mutableState.value.copy(
                    isLoading = false,
                    error = error.message ?: "Unable to read directory",
                )
            }
        }
    }

    fun openChild(name: String) {
        open(File(mutableState.value.currentPath, name).path)
    }

    fun openParent() {
        File(mutableState.value.currentPath).parent?.let(::open)
    }

    fun retry() {
        open(mutableState.value.currentPath)
    }

    override fun onCleared() {
        loadJob?.cancel()
    }
}
