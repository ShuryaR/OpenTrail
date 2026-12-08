package com.example.cardscan

import com.example.data.repository.CrmRepository
import com.example.data.repository.LeadMatch
import java.io.File

enum class ScanMode { CREATE, ATTACH }

enum class CardField { FIRST_NAME, LAST_NAME, COMPANY, JOB_TITLE, PHONES, EMAIL, WEBSITE }

/** Everything the scan screen shows. Nothing is saved until the agent presses Save. */
data class CardScanState(
    val card: ScannedCard = ScannedCard(),
    val photos: List<File> = emptyList(),
    val matches: List<LeadMatch> = emptyList(),
    val mode: ScanMode = ScanMode.CREATE,
    val selected: String? = null,
    val busy: Boolean = false,
    val message: String? = null,
    /** Set once the lead exists but its images are not all attached, so Retry only re-sends images. */
    val savedLead: String? = null
) {
    fun canSave(): Boolean = !busy && when (mode) {
        ScanMode.CREATE -> CrmRepository.canCreateLeadFromCard(card)
        ScanMode.ATTACH -> selected != null
    }

    fun withPhoto(file: File): CardScanState = copy(photos = photos + file)

    fun withField(field: CardField, value: String): CardScanState = copy(
        card = when (field) {
            CardField.FIRST_NAME -> card.copy(firstName = value)
            CardField.LAST_NAME -> card.copy(lastName = value)
            CardField.COMPANY -> card.copy(company = value)
            CardField.JOB_TITLE -> card.copy(jobTitle = value)
            CardField.PHONES -> card.copy(phones = value.split(',').map { it.trim() }.filter { it.isNotEmpty() })
            CardField.EMAIL -> card.copy(email = value)
            CardField.WEBSITE -> card.copy(website = value)
        }
    )
}
