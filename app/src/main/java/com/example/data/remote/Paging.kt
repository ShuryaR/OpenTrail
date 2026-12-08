package com.example.data.remote

data class PagedRows(val rows: List<Map<String, Any?>>, val truncated: Boolean)

/**
 * Reads a Frappe list page by page. [fetch] returns one page (start offset, page size) or null when
 * the request failed. Returns null when the very first page fails; otherwise every row read, with
 * [PagedRows.truncated] set when a later page failed or [maxRows] was reached with more rows to read,
 * so callers can say the numbers are partial instead of presenting them as complete.
 */
suspend fun fetchAllPages(
    pageSize: Int,
    maxRows: Int,
    fetch: suspend (start: Int, limit: Int) -> List<Map<String, Any?>>?
): PagedRows? {
    val all = mutableListOf<Map<String, Any?>>()
    var start = 0
    while (true) {
        val page = fetch(start, pageSize) ?: return if (start == 0) null else PagedRows(all, truncated = true)
        all += page
        if (page.size < pageSize) return PagedRows(all, truncated = false)
        if (all.size >= maxRows) return PagedRows(all, truncated = true)
        start += pageSize
    }
}
