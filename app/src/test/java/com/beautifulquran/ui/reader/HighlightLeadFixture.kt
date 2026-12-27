package com.beautifulquran.ui.reader

/** Runs [check] under a word lead of [ms], so expected washes do not move with the shipped lead. */
internal fun withHighlightLead(ms: Int, check: () -> Unit) {
    val saved = InkEngine.highlightLeadMs
    InkEngine.highlightLeadMs = ms
    try {
        check()
    } finally {
        InkEngine.highlightLeadMs = saved
    }
}
