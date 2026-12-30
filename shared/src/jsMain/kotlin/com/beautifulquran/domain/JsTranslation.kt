@file:OptIn(ExperimentalJsExport::class)

package com.beautifulquran.domain

import com.beautifulquran.data.model.TranslationEdition


/** `{edition, resourceId, name, about}[]`, in the order they are offered. */
@JsExport
fun translationSources(): Array<dynamic> = TranslationEdition.entries.map { edition ->
    val source = edition.source
    val o = newObject()
    o.edition = edition.name.lowercase()
    o.resourceId = source.resourceId
    o.name = source.name
    o.about = source.about
    o
}.toTypedArray()

@JsExport
fun translationPlainText(html: String): String = translationText(html)
