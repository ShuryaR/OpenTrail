package com.example.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.cardscan.CardField
import com.example.cardscan.CardScanState
import com.example.cardscan.ScanMode
import com.example.cardscan.parseCardText
import com.example.cardscan.readCardText
import com.example.data.repository.CrmRepository
import com.example.data.repository.RepoResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

class CardScanViewModel(
    private val repository: CrmRepository,
    private val appContext: Context
) : ViewModel() {

    private val _state = MutableStateFlow(CardScanState())
    val state: StateFlow<CardScanState> = _state.asStateFlow()

    /** A photo was taken: read it, fill the form (a second side only fills what is still blank). */
    fun onPhoto(file: File) {
        _state.update { it.withPhoto(file).copy(busy = true, message = null) }
        viewModelScope.launch {
            val parsed = parseCardText(readCardText(appContext, file))
            val current = _state.value.card
            val merged = current.copy(
                firstName = current.firstName.ifBlank { parsed.firstName },
                lastName = current.lastName.ifBlank { parsed.lastName },
                company = current.company.ifBlank { parsed.company },
                jobTitle = current.jobTitle.ifBlank { parsed.jobTitle },
                phones = (current.phones + parsed.phones).distinct(),
                email = current.email.ifBlank { parsed.email },
                website = current.website.ifBlank { parsed.website }
            )
            val matches = repository.findExistingForCard(merged)
            _state.update {
                it.copy(
                    card = merged, matches = matches, busy = false,
                    message = if (parsed == com.example.cardscan.ScannedCard()) "Could not read this photo. Type the details below." else null
                )
            }
        }
    }

    fun edit(field: CardField, value: String) = _state.update { it.withField(field, value) }

    fun setMode(mode: ScanMode) = _state.update { it.copy(mode = mode) }

    fun select(name: String) = _state.update { it.copy(selected = name) }

    fun search(query: String) {
        viewModelScope.launch {
            val found = repository.searchLeadsByName(query)
            _state.update { it.copy(matches = if (query.isBlank()) it.matches else found) }
        }
    }

    /** Creates or picks the lead, then attaches every photo. A failed attach keeps the lead and allows Retry. */
    fun save(onDone: (String) -> Unit) {
        val start = _state.value
        if (!start.canSave() && start.savedLead == null) return
        _state.update { it.copy(busy = true, message = null) }
        viewModelScope.launch {
            val leadName = start.savedLead ?: when (start.mode) {
                ScanMode.CREATE -> when (val res = repository.createLeadFromCard(start.card)) {
                    is RepoResult.Success -> res.data
                    is RepoResult.Error -> {
                        _state.update { it.copy(busy = false, message = res.message) }
                        return@launch
                    }
                }
                ScanMode.ATTACH -> start.selected ?: return@launch
            }
            start.photos.forEachIndexed { index, file ->
                val res = repository.uploadCardImage(leadName, file, index)
                if (res is RepoResult.Error) {
                    _state.update { it.copy(busy = false, savedLead = leadName, message = "Lead saved. ${res.message}") }
                    return@launch
                }
            }
            _state.update { it.copy(busy = false, savedLead = null) }
            onDone(leadName)
        }
    }

    class Factory(private val repository: CrmRepository, private val appContext: Context) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            CardScanViewModel(repository, appContext.applicationContext) as T
    }
}
