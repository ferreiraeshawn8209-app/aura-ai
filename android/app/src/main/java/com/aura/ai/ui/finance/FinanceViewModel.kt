package com.aura.ai.ui.finance

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aura.ai.finance.data.repository.StatementFinanceRepository
import com.aura.ai.finance.domain.Transaction
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class FinanceUiState(
    val transactions: List<Transaction> = emptyList(),
    val importing: Boolean = false,
    val message: String? = null,
)

@HiltViewModel
class FinanceViewModel @Inject constructor(
    private val repository: StatementFinanceRepository,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    private val _state = MutableStateFlow(FinanceUiState(transactions = repository.importedTransactions()))
    val state = _state.asStateFlow()

    fun importStatement(uri: Uri) {
        viewModelScope.launch {
            _state.update { it.copy(importing = true, message = null) }
            val contents = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: error("Could not open that file.")
                }
            }
            contents.fold(
                onSuccess = { csv ->
                    withContext(Dispatchers.IO) {
                        repository.importCsv(csv).fold(
                            onSuccess = { result ->
                                _state.update {
                                    it.copy(
                                        transactions = repository.importedTransactions(),
                                        importing = false,
                                        message = "Imported ${result.imported} new transactions; skipped ${result.skipped} invalid or duplicate rows.",
                                    )
                                }
                            },
                            onFailure = { error -> _state.update { it.copy(importing = false, message = error.message ?: "Could not import this CSV.") } },
                        )
                    }
                },
                onFailure = { error -> _state.update { it.copy(importing = false, message = error.message ?: "Could not read that file.") } },
            )
        }
    }
}
