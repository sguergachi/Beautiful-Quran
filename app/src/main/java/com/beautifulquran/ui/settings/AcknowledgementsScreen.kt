package com.beautifulquran.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.beautifulquran.ui.theme.QuranTheme
import com.beautifulquran.ui.theme.verticalFadingEdges

/** One credit line: what it is, and who it belongs to. */
internal data class Acknowledgement(
    val title: String,
    val body: String,
)

/** The sources this app stands on — same list as README's Data & attribution. */
internal val ACKNOWLEDGEMENTS = listOf(
    Acknowledgement(
        title = "Quran text and translation",
        body = "Uthmani script and Saheeh International translation via the " +
            "quran-json project, from Tanzil and Al Quran Cloud. Free with attribution.",
    ),
    Acknowledgement(
        title = "Word-by-word gloss",
        body = "Word-by-word translation, transliteration, and QCF layout from the " +
            "Quran Foundation authenticated Content API, held in a seven-day local cache. " +
            "Governed by the QF Developer Terms.",
    ),
    Acknowledgement(
        title = "Roots and morphology",
        body = "Root, lemma, and morphological annotation from the Quranic Arabic Corpus " +
            "(corpus.quran.com), © Kais Dukes, University of Leeds. Free with attribution and link.",
    ),
    Acknowledgement(
        title = "Word timings",
        body = "Alafasy, Al-Husary, Abdul Basit, Al-Minshawi, As-Sudais, Ash-Shuraym, Ar-Rifai, " +
            "Al-Shatri and Al-Tablawi: aligned word by word from each recording, repeats included, " +
            "with open speech models: Quran Muaalem and quran-phoneme-w2v-bert (MIT), with MMS " +
            "(Meta, CC-BY-NC 4.0) as arbiter.",
    ),
    Acknowledgement(
        title = "Yasser Al-Dosari timings",
        body = "Word timings from Qur’anic Universal Audio, CC-BY 4.0.",
    ),
    Acknowledgement(
        title = "More timings aligned for this app",
        body = "Tawfeek As-Sawaigh, Saad Al-Ghamdi, Maher Al-Muaiqly, Ahmed Al-Ajmi, Fares Abbad, " +
            "Ali Al-Hudhaify and Noreen Muhammad Siddique: aligned from their recordings against the " +
            "canonical text, with open " +
            "speech models: MMS (Meta, CC-BY-NC 4.0) and XLSR-53 Arabic (Apache 2.0).",
    ),
    Acknowledgement(
        title = "Recitation audio",
        body = "Streamed from everyayah.com; Tawfeek As-Sawaigh from mp3quran.net; Saad Al-Ghamdi, " +
            "Ahmed Al-Ajmi, Fares Abbad, Ali Al-Hudhaify and Noreen Muhammad Siddique (Naqaa Studio) " +
            "from quranicaudio.com. Noreen Muhammad Siddique recites the riwaya of ad-Duri ʿan Abi ʿAmr; " +
            "the text shown is Hafs. " +
            "Free; all rights to the recitations belong to the respective reciters.",
    ),
    Acknowledgement(
        title = "English typeface",
        body = "Junicode by Peter S. Baker (SIL OFL 1.1), with EB Garamond supplying the " +
            "letters it lacks. The comparison profile uses EB Garamond and Cormorant " +
            "Garamond (SIL OFL 1.1). Font licenses accompany the app.",
    ),
    Acknowledgement(
        title = "Arabic typeface",
        body = "KFGQPC HAFS Uthmanic Script © King Fahd Glorious Quran Printing Complex, Madinah. " +
            "Redistribution permission / official license confirmation pending.",
    ),
)

/** The credits leaf: every source the app stands on, on its own sheet of paper. */
@Composable
internal fun AcknowledgementsPage(onBack: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxHeight()
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.systemBars)
                .verticalFadingEdges(
                    color = MaterialTheme.colorScheme.background,
                    top = 20.dp,
                    bottom = 40.dp,
                )
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp),
        ) {
            Spacer(Modifier.height(20.dp))
            BackChevron(onBack)
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Acknowledgements",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(2.dp))
            LeafIntro("Every source this app stands on.")
            ACKNOWLEDGEMENTS.forEach { acknowledgement ->
                Spacer(Modifier.height(28.dp))
                Text(
                    text = acknowledgement.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = acknowledgement.body,
                    style = MaterialTheme.typography.bodyMedium,
                    // A citation, read: the muted rung, not running-head quiet.
                    color = QuranTheme.ink.muted,
                )
            }
            Spacer(Modifier.height(32.dp))
            Caption("This app is free, ad-free, and collects no data.")
            Spacer(Modifier.height(48.dp))
        }
    }
}
