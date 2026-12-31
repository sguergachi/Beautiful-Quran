package com.beautifulquran.domain

import com.beautifulquran.data.Settings
import com.beautifulquran.data.TafsirEdition
import com.beautifulquran.data.model.TranslationEdition

/** What the reader is told of a translation, and where Quran Foundation keeps it. */
data class TranslationSource(val resourceId: Int, val name: String, val about: String)

val TranslationEdition.source: TranslationSource
    get() = when (this) {
        TranslationEdition.SAHEEH -> TranslationSource(20, "Saheeh International", "Plain modern English. Comes with the app")
        TranslationEdition.ABDEL_HALEEM -> TranslationSource(85, "Abdel Haleem", "M.A.S. Abdel Haleem, 2004")
        TranslationEdition.HILALI_KHAN -> TranslationSource(203, "Hilali & Khan", "With explanations in brackets")
        TranslationEdition.MAUDUDI -> TranslationSource(95, "Maududi", "From his Tafhim al-Quran")
        TranslationEdition.PICKTHALL -> TranslationSource(19, "Pickthall", "Marmaduke Pickthall, 1930")
        TranslationEdition.TAQI_USMANI -> TranslationSource(84, "Taqi Usmani", "Mufti Muhammad Taqi Usmani")
        TranslationEdition.YUSUF_ALI -> TranslationSource(22, "Yusuf Ali", "Abdullah Yusuf Ali, 1930s")
    }

/** Whether the reader has asked for the work Quran Foundation numbers [resourceId]: nothing else is downloaded. */
fun Settings.wantsText(resourceId: Int): Boolean =
    resourceId in keptTexts || translationEdition.source.resourceId == resourceId ||
        tafsirEnabled && tafsirEdition.source.resourceId == resourceId

/** Reads the verses in [edition], and keeps it by when another is chosen after it. */
fun Settings.withTranslation(edition: TranslationEdition): Settings = copy(
    showTranslation = true,
    translationEdition = edition,
    keptTexts = if (edition == TranslationEdition.SAHEEH) keptTexts else keptTexts + edition.source.resourceId,
)

/** Puts [edition] under the verses, and keeps it by when another is chosen after it. */
fun Settings.withTafsir(edition: TafsirEdition): Settings =
    copy(tafsirEnabled = true, tafsirEdition = edition, keptTexts = keptTexts + edition.source.resourceId)

/** The translations at hand: the app's own and those the reader has asked for. */
fun Settings.translationsKept(): List<TranslationEdition> =
    TranslationEdition.entries.filter { it == TranslationEdition.SAHEEH || wantsText(it.source.resourceId) }

/** Settings' one line on what is read beside the verses. */
fun textsSummary(settings: Settings): String {
    val parts = buildList {
        if (settings.showTranslation) add(settings.translationEdition.source.name)
        if (settings.tafsirEnabled) add(settings.tafsirEdition.source.scholar)
    }
    return if (parts.isEmpty()) "Off" else parts.joinToString(" · ")
}

/** The settings once that work is deleted: a chosen translation gives way to the app's own, a tafsir in use is put away. */
fun Settings.withoutText(resourceId: Int): Settings = copy(
    keptTexts = keptTexts - resourceId,
    translationEdition = translationEdition.takeIf { it.source.resourceId != resourceId } ?: TranslationEdition.SAHEEH,
    tafsirEnabled = tafsirEnabled && tafsirEdition.source.resourceId != resourceId,
)

private val FOOTNOTE = Regex("<sup[^>]*>.*?</sup>")
private val TAG = Regex("</?[a-zA-Z][^>]*>")
private val SPACES = Regex("[\\s\\u00A0]+")


/** Two sentences or clauses the source ran together: "the unseen,keep up"; never "i.e." */
private val RUN_TOGETHER = Regex("(\\p{L}{2}[”’]*[,;:.!?][”’]*)(?=\\p{L}{2})")

/** A translation row's text without its footnote numbers and markup, and with the spaces it lost. */
fun translationText(html: String): String =
    html.replace(FOOTNOTE, "").replace(TAG, "").let(::decodeEntities)
        .replace(RUN_TOGETHER) { "${it.value} " }.replace(SPACES, " ").trim()
