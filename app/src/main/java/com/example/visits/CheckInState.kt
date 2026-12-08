package com.example.visits

enum class CheckInPhase { IDLE, LOCATING, CONFIRM, SAVING, DONE }

/** The check-in sheet's state. Pure, so the double-tap and retry rules are unit-tested. */
data class CheckInState(
    val phase: CheckInPhase = CheckInPhase.IDLE,
    val draft: VisitDraft? = null,
    val message: String? = null,
    /** Permission was refused for good: only the system settings can turn it on. */
    val needsSettings: Boolean = false
) {
    fun canSave(): Boolean = phase == CheckInPhase.CONFIRM && draft != null

    fun locating() = copy(phase = CheckInPhase.LOCATING, message = null)

    fun fixed(fix: VisitDraft) = copy(phase = CheckInPhase.CONFIRM, draft = fix, message = null)

    fun withNote(note: String) = copy(draft = draft?.copy(note = note))

    fun saving() = copy(phase = CheckInPhase.SAVING, message = null)

    fun saved() = copy(phase = CheckInPhase.DONE, message = null)

    /** Back to the form with the fix and note kept, so Retry never asks for the location again. */
    fun failed(message: String, needsSettings: Boolean = false) =
        copy(phase = if (draft != null) CheckInPhase.CONFIRM else CheckInPhase.IDLE, message = message, needsSettings = needsSettings)

    fun dismissed() = CheckInState()
}
