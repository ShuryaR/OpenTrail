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
    val savedLead: String? = null,
    val savedDoctype: String = "CRM Lead",
    /** Indexes of photos already attached, so Retry never attaches one twice. */
    val uploaded: Set<Int> = emptySet()
) {
    fun canSave(): Boolean = !busy && when (mode) {
        ScanMode.CREATE -> CrmRepository.canCreateLeadFromCard(card)
        ScanMode.ATTACH -> selected != null
    }

    fun withPhoto(file: File): CardScanState = copy(photos = photos + file)

    fun markUploaded(index: Int): CardScanState = copy(uploaded = uploaded + index)

    fun pendingUploadIndexes(): List<Int> = photos.indices.filter { it !in uploaded }

    fun selectedMatch(): LeadMatch? = matches.firstOrNull { it.name == selected }

    /** The number belongs to a record already in the CRM: offer attaching there instead of creating a duplicate. */
    fun existingFound(match: LeadMatch): CardScanState = copy(
        mode = ScanMode.ATTACH,
        matches = listOf(match) + matches.filter { it.name != match.name },
        selected = match.name, busy = false,
        message = "This number is already in your CRM as ${match.displayName}. Attach the card there, or change the number to make a new lead."
    )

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

/** Card photos older than [maxAgeMs]; they hold personal data and are deleted when the scan screen opens. */
fun staleCardFiles(files: List<File>, nowMs: Long, maxAgeMs: Long): List<File> =
    files.filter { nowMs - it.lastModified() > maxAgeMs }
