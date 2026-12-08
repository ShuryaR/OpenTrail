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
import com.example.cardscan.sweepOldCardPhotos
import com.example.data.repository.CrmRepository
import com.example.data.repository.LeadMatch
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

    init {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) { sweepOldCardPhotos(appContext) }
    }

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

    /**
     * Creates or picks the record, then attaches each photo not yet attached. A failed attach keeps the record and
     * allows Retry without re-attaching photos that already went through. A number already in the CRM never creates
     * a duplicate: the screen switches to "Add to existing" with that record chosen.
     */
    fun save(onDone: (doctype: String, name: String) -> Unit) {
        val start = _state.value
        if (start.busy) return
        if (!start.canSave() && start.savedLead == null) return
        _state.update { it.copy(busy = true, message = null) }
        viewModelScope.launch {
            var doctype = start.savedDoctype
            val leadName = start.savedLead ?: when (start.mode) {
                ScanMode.CREATE -> when (val res = repository.createLeadFromCard(start.card)) {
                    is RepoResult.Success -> {
                        val made = res.data
                        if (made.existing) {
                            _state.update { it.existingFound(LeadMatch(made.name, made.displayName, "", "", made.doctype)) }
                            return@launch
                        }
                        doctype = made.doctype
                        made.name
                    }
                    is RepoResult.Error -> {
                        _state.update { it.copy(busy = false, message = res.message) }
                        return@launch
                    }
                }
                ScanMode.ATTACH -> {
                    val match = start.selectedMatch()
                    if (match == null) {
                        _state.update { it.copy(busy = false) }
                        return@launch
                    }
                    doctype = match.doctype
                    match.name
                }
            }
            _state.update { it.copy(savedLead = leadName, savedDoctype = doctype) }
            for (index in _state.value.pendingUploadIndexes()) {
                val file = _state.value.photos[index]
                val res = repository.uploadCardImage(leadName, file, index, doctype)
                if (res is RepoResult.Error) {
                    _state.update { it.copy(busy = false, message = "Saved to $leadName. ${res.message}") }
                    return@launch
                }
                file.delete() // personal data: gone as soon as it is safely in the CRM
                _state.update { it.markUploaded(index) }
            }
            _state.update { it.copy(busy = false, savedLead = null) }
            onDone(doctype, leadName)
        }
    }

    override fun onCleared() {
        // Photos are personal data. Keep them only while an attach Retry is still pending.
        val s = _state.value
        if (s.savedLead == null) s.photos.forEach { it.delete() }
    }

    class Factory(private val repository: CrmRepository, private val appContext: Context) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            CardScanViewModel(repository, appContext.applicationContext) as T
    }
}
