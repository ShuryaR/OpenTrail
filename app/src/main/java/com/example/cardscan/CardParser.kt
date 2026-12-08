package com.example.cardscan

/** What was read from a visiting card; every field is editable before anything is saved. */
data class ScannedCard(
    val firstName: String = "",
    val lastName: String = "",
    val company: String = "",
    val jobTitle: String = "",
    val phones: List<String> = emptyList(),
    val email: String = "",
    val website: String = ""
)

private val EMAIL = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)+")
private val WEBSITE = Regex("(https?://\\S+|www\\.\\S+)", RegexOption.IGNORE_CASE)
private val LABEL = Regex("^(mobile|mob|cell|tel|ph|phone|whatsapp|call|m|t|p)\\s*[:.\\-]\\s*", RegexOption.IGNORE_CASE)
private val PHONE_CHARS = Regex("^[0-9 +\\-().]+$")
private val NAME_WORD = Regex("^[A-Za-z][A-Za-z.'-]*$")
private val TITLE = Regex(
    "\\b(manager|director|doctor|engineer|founder|co-founder|ceo|cto|cfo|owner|head|executive|consultant|" +
        "partner|proprietor|sales|senior|junior|chief|president|vp|officer|lead|specialist)\\b|ologist\\b",
    RegexOption.IGNORE_CASE
)
private val COMPANY = Regex(
    "\\b(pvt|ltd|llp|inc|clinic|hospital|traders|enterprises|solutions|technologies|services|associates|" +
        "industries|agency|studio|labs|group|company|co)\\b\\.?",
    RegexOption.IGNORE_CASE
)

private val ADDRESS = Regex(
    "\\b(near|opp|opposite|road|rd|street|nagar|flat|plot|avenue|colony|layout|" +
        "pin|pincode|tamil nadu|kerala|karnataka|andhra|telangana)\\b|\\b\\d{6}\\b",
    RegexOption.IGNORE_CASE
)

fun parseCardText(text: String): ScannedCard {
    val lines = text.lines().map { stripHonorific(repairEmailSpacing(it.trim()).trimEnd(',', ';')) }.filter { it.isNotEmpty() }
    val email = lines.firstNotNullOfOrNull { EMAIL.find(it)?.value }.orEmpty()
    val website = WEBSITE.find(text)?.value?.trimEnd('.', ',', ';').orEmpty()

    val phones = mutableListOf<String>()
    val rest = mutableListOf<String>()
    for (line in lines) {
        // A line can carry a phone next to the email or website; take them out and still look for the phone.
        var work = line
        var hadContact = false
        if (email.isNotEmpty() && work.contains(email)) { work = work.replace(email, " "); hadContact = true }
        if (website.isNotEmpty() && work.contains(website, ignoreCase = true)) { work = work.replace(website, " ", ignoreCase = true); hadContact = true }
        val segments = work.split(Regex("[,/|;]")).map { LABEL.replace(it.trim(), "").trim() }
        val found = segments.filter { it.isNotEmpty() && PHONE_CHARS.matches(it) && it.count(Char::isDigit) in 8..15 }
        if (found.isNotEmpty() && found.size == segments.count { it.isNotEmpty() }) phones += found
        else if (hadContact) continue
        else if (COMPANY.containsMatchIn(line) || TITLE.containsMatchIn(line) || !ADDRESS.containsMatchIn(line)) rest += line
    }
    val ordered = phones.filter { looksMobile(it) } + phones.filterNot { looksMobile(it) }

    val title = rest.firstOrNull { TITLE.containsMatchIn(it) }.orEmpty()
    val afterTitle = rest.filter { it != title || title.isEmpty() }
    var company = afterTitle.firstOrNull { COMPANY.containsMatchIn(it) }.orEmpty()
    val candidates = afterTitle.filter { it != company }
    // A name usually sits right above or below the job title, so look there before taking the first name-like line.
    val titleAt = rest.indexOf(title).takeIf { title.isNotEmpty() && it >= 0 }
    val beside = titleAt?.let { listOf(rest.getOrNull(it - 1), rest.getOrNull(it + 1)) }.orEmpty()
        .firstOrNull { it != null && it in candidates && isName(it) }
    val name = beside ?: candidates.firstOrNull { isName(it) }.orEmpty()
    if (company.isEmpty()) company = candidates.firstOrNull { it != name }.orEmpty()

    val words = name.split(Regex("\\s+")).filter { it.isNotEmpty() }
    return ScannedCard(
        firstName = words.firstOrNull().orEmpty(),
        lastName = words.drop(1).joinToString(" "),
        company = company,
        jobTitle = title,
        phones = ordered,
        email = email,
        website = website
    )
}

/** The reader often puts spaces around "@" and before the domain ending ("a @ b. in"); close them on lines that hold an "@". */
private fun repairEmailSpacing(line: String): String {
    if ('@' !in line) return line
    return line.replace(Regex("\\s*@\\s*"), "@").replace(Regex("(?<=[A-Za-z0-9])\\.\\s+(?=[A-Za-z]{2,}\\b)"), ".")
}

/** "Dr. Anu Menon" is a name with a prefix, not a job title. */
private fun stripHonorific(line: String): String =
    Regex("^(dr|mr|mrs|ms|prof)\\.?\\s+(.+)$", RegexOption.IGNORE_CASE).find(line)?.groupValues?.get(2) ?: line

private fun isName(line: String): Boolean {
    val words = line.split(Regex("\\s+")).filter { it.isNotEmpty() }
    return words.size in 1..4 && words.all { NAME_WORD.matches(it) }
}

private fun looksMobile(phone: String): Boolean {
    var d = phone.filter { it.isDigit() }
    if (d.length == 12 && d.startsWith("91")) d = d.drop(2) else if (d.length == 11 && d.startsWith("0")) d = d.drop(1)
    return d.length == 10 && d[0] in '6'..'9'
}
