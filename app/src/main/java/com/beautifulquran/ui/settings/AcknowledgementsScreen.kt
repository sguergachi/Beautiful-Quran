package com.beautifulquran.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.beautifulquran.ui.theme.QuranTheme
import com.beautifulquran.ui.theme.quietClickable
import com.beautifulquran.ui.theme.verticalFadingEdges

/** One credit line: what it is, and who it belongs to. */
internal data class Acknowledgement(
    val title: String,
    val body: String,
    val links: List<AcknowledgementLink> = emptyList(),
)

/** A source or license link attached to an acknowledgement. */
internal data class AcknowledgementLink(
    val label: String,
    val url: String,
)

/** The one Creative Commons licence YouTube offers; it does not name a version. */
private val YouTubeAttributionLicense =
    AcknowledgementLink("CC BY on YouTube", "https://support.google.com/youtube/answer/2797468")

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
        title = "Other translations and tafsir",
        body = "The translations of Abdel Haleem, Hilali & Khan, Maududi, Pickthall, Taqi Usmani " +
            "and Yusuf Ali, Tafsir Ibn Kathir (Abridged), Ma'arif al-Quran by Mufti Muhammad Shafi and Tazkirul " +
            "Quran by Maulana Wahiduddin Khan, in English, provided by Quran Foundation through " +
            "its Content API and kept on your device. Governed by the QF Developer Terms.",
    ),
    Acknowledgement(
        title = "Roots and morphology",
        body = "Root, lemma, and morphological annotation from the Quranic Arabic Corpus " +
            "(corpus.quran.com), © Kais Dukes, University of Leeds. Free with attribution and link.",
    ),
    Acknowledgement(
        title = "Word timings",
        body = "Every reciter but Yasser Al-Dosari: aligned word by word from each recording, repeats " +
            "included, with open speech models: Quran Muaalem and quran-phoneme-w2v-bert (MIT), with " +
            "MMS (Meta, CC-BY-NC 4.0) as arbiter.",
    ),
    Acknowledgement(
        title = "Yasser Al-Dosari timings",
        body = "Word timings from Qur’anic Universal Audio, CC-BY 4.0.",
    ),
    Acknowledgement(
        title = "Recitation audio",
        body = "Streamed from everyayah.com; Tawfeek As-Sawaigh from mp3quran.net; Saad Al-Ghamdi, " +
            "Ahmed Al-Ajmi, Fares Abbad, Ali Al-Hudhaify and Noreen Muhammad Siddique (Naqaa Studio) " +
            "from quranicaudio.com. Noreen Muhammad Siddique recites the riwaya of ad-Duri ʿan Abi ʿAmr, " +
            "and the text is shown in it with him. " +
            "Free; all rights to the recitations belong to the respective reciters.",
    ),
    Acknowledgement(
        title = "English typeface",
        body = "Junicode by Peter S. Baker (SIL OFL 1.1), with EB Garamond supplying the " +
            "letters it lacks. The comparison profile uses EB Garamond and Cormorant " +
            "Garamond (SIL OFL 1.1). Font licenses accompany the app.",
    ),
    Acknowledgement(
        title = "Arabic typefaces and ad-Duri text",
        body = "KFGQPC HAFS and Douri Uthmanic Scripts, and the text of the riwaya of ad-Duri, © King Fahd Glorious Quran Printing Complex, Madinah. " +
            "Redistribution permission / official license confirmation pending.",
    ),
    Acknowledgement(
        title = "Mishary Rashid Alafasy portrait",
        body = "Mishary Rashid Alafasy (copyright holder; photographer's permission obtained). " +
            "CC BY-SA 4.0; background removed, cropped, and toned to one ink.",
        links = listOf(
            AcknowledgementLink(
                "Wikimedia Commons source",
                "https://commons.wikimedia.org/wiki/File:Mishary_Rashid_Alafasy_portrait_blue_background.jpg",
            ),
            AcknowledgementLink("CC BY-SA 4.0", "https://creativecommons.org/licenses/by-sa/4.0/"),
        ),
    ),
    Acknowledgement(
        title = "Mahmoud Khalil Al-Husary portrait",
        body = "Egyptian government ID portrait (1973), public domain; background removed, cropped, and toned to one ink.",
        links = listOf(
            AcknowledgementLink(
                "Wikimedia Commons source",
                "https://commons.wikimedia.org/wiki/File:%D8%A8%D8%B7%D8%A7%D9%82%D8%A9_%D8%B4%D8%AE%D8%B5%D9%8A%D8%A9_%D9%84%D9%85%D8%AD%D9%85%D9%88%D8%AF_%D8%AE%D9%84%D9%8A%D9%84_%D8%A7%D9%84%D8%AD%D8%B5%D8%B1%D9%8A_(cropped).png",
            ),
        ),
    ),
    Acknowledgement(
        title = "AbdulBaset AbdulSamad portrait",
        body = "Unknown author, from an Egyptian radio magazine (1955); public domain. Background removed, cropped, and toned to one ink.",
        links = listOf(
            AcknowledgementLink(
                "Wikimedia Commons source",
                "https://commons.wikimedia.org/wiki/File:Abdel_Basit_Abdel_Samad_1955.png",
            ),
        ),
    ),
    Acknowledgement(
        title = "Mohamed Siddiq El-Minshawi portrait",
        body = "Unknown author; public domain. Background removed, cropped, and toned to one ink.",
        links = listOf(
            AcknowledgementLink(
                "Wikimedia Commons source",
                "https://commons.wikimedia.org/wiki/File:Elminshwey.jpg",
            ),
        ),
    ),
    Acknowledgement(
        title = "Abdurrahman As-Sudais portrait",
        body = "Prime Minister's Office, India. GODL-India; background removed, cropped, and toned to one ink.",
        links = listOf(
            AcknowledgementLink(
                "Wikimedia Commons source",
                "https://commons.wikimedia.org/wiki/File:Abdul-Rahman_Al-Sudais_(Cropped,_2011).jpg",
            ),
            AcknowledgementLink(
                "GODL-India license",
                "https://data.gov.in/sites/default/files/Gazette_Notification_OGDL.pdf",
            ),
        ),
    ),
    Acknowledgement(
        title = "Saud Ash-Shuraym portrait",
        body = "Vice President's Secretariat, India (3 March 2012). GODL-India; background removed, cropped, and toned to one ink.",
        links = listOf(
            AcknowledgementLink(
                "Wikimedia Commons source",
                "https://commons.wikimedia.org/wiki/File:The_IMAM_of_Holy_Mosque_in_Makka_Al_Mukarramah,_Saudi_Arabia,_Sheikh_Dr._Saud_Bin_Ibrahem_Al_Shuraim_meeting_the_Vice_President,_Shri_Mohd._Hamid_Ansari,_in_New_Delhi_on_March_03,_2012.jpg",
            ),
            AcknowledgementLink(
                "GODL-India license",
                "https://data.gov.in/sites/default/files/Gazette_Notification_OGDL.pdf",
            ),
        ),
    ),
    Acknowledgement(
        title = "Yasser Al-Dosari portrait",
        body = "Lectures from Al-Masjid Al-Haram, a frame of their video on YouTube, Creative Commons Attribution; " +
            "background removed, cropped, and toned to one ink.",
        links = listOf(
            AcknowledgementLink("Video", "https://www.youtube.com/watch?v=c8n0vH9U3bU"),
            YouTubeAttributionLicense,
        ),
    ),
    Acknowledgement(
        title = "Saad Al-Ghamdi portrait",
        body = "آيات, a frame of their video on YouTube, Creative Commons Attribution; " +
            "background removed, cropped, and toned to one ink.",
        links = listOf(
            AcknowledgementLink("Video", "https://www.youtube.com/watch?v=R9Ub_B_L_wo"),
            YouTubeAttributionLicense,
        ),
    ),
    Acknowledgement(
        title = "Maher Al-Muaiqly portrait",
        body = "Sazwanmisuari, CC0 1.0; background removed, cropped, and toned to one ink.",
        links = listOf(
            AcknowledgementLink(
                "Wikimedia Commons source",
                "https://commons.wikimedia.org/wiki/File:Mahir_Al-Muaiqly.png",
            ),
            AcknowledgementLink(
                "CC0 1.0",
                "https://creativecommons.org/publicdomain/zero/1.0/",
            ),
        ),
    ),
    Acknowledgement(
        title = "Ahmed Al-Ajmi portrait",
        body = "أحمد زين, CC BY-SA 3.0; background removed, cropped, and toned to one ink.",
        links = listOf(
            AcknowledgementLink(
                "Wikimedia Commons source",
                "https://commons.wikimedia.org/wiki/File:Ahmad_bin_Ali_Al-Ajmi.png",
            ),
            AcknowledgementLink("CC BY-SA 3.0", "https://creativecommons.org/licenses/by-sa/3.0/"),
        ),
    ),
    Acknowledgement(
        title = "Ali Al-Hudhaify portrait",
        body = "آيات, CC BY 3.0; background removed, cropped, and toned to one ink.",
        links = listOf(
            AcknowledgementLink(
                "Wikimedia Commons source",
                "https://commons.wikimedia.org/wiki/File:Ali_al-Hudhayfi.jpg",
            ),
            AcknowledgementLink("CC BY 3.0", "https://creativecommons.org/licenses/by/3.0/"),
        ),
    ),
    Acknowledgement(
        title = "Abu Bakr Al-Shatri portrait",
        body = "Al-Hidaayah Foundation, a frame of their video on YouTube, Creative Commons Attribution; " +
            "background removed, cropped, and toned to one ink.",
        links = listOf(
            AcknowledgementLink("Video", "https://www.youtube.com/watch?v=u4tpUhGfEaQ"),
            YouTubeAttributionLicense,
        ),
    ),
    Acknowledgement(
        title = "Noreen Muhammad Siddique portrait",
        body = "مركز الرائد للخدمات الصحفية والإعلامية, a frame of their video on YouTube, Creative Commons Attribution; " +
            "background removed, cropped, and toned to one ink.",
        links = listOf(
            AcknowledgementLink("Video", "https://www.youtube.com/watch?v=58v2lVycFT8"),
            YouTubeAttributionLicense,
        ),
    ),
    Acknowledgement(
        title = "Tawfeek As-Sawaigh portrait",
        body = "مركز الذكر الحكيم, a frame of their video on YouTube, Creative Commons Attribution; " +
            "background removed, cropped, and toned to one ink.",
        links = listOf(
            AcknowledgementLink("Video", "https://www.youtube.com/watch?v=ZZzQNNGQitk"),
            YouTubeAttributionLicense,
        ),
    ),
    Acknowledgement(
        title = "Mohammad Mahmoud Al-Tablawi portrait",
        body = "مع د/عاطف عبد الرشيد, a frame of their video on YouTube, Creative Commons Attribution; " +
            "background removed, cropped, and toned to one ink.",
        links = listOf(
            AcknowledgementLink("Video", "https://www.youtube.com/watch?v=xOD4-oiae88"),
            YouTubeAttributionLicense,
        ),
    ),
    Acknowledgement(
        title = "Fares Abbad portrait",
        body = "آيات, a frame of their video on YouTube, Creative Commons Attribution; " +
            "background removed, cropped, and toned to one ink.",
        links = listOf(
            AcknowledgementLink("Video", "https://www.youtube.com/watch?v=EGv-lL72iOA"),
            YouTubeAttributionLicense,
        ),
    ),
    Acknowledgement(
        title = "Hani Ar-Rifai portrait",
        body = "آيات, the title card of their video on YouTube, Creative Commons Attribution; " +
            "background removed, cropped, and toned to one ink.",
        links = listOf(
            AcknowledgementLink("Video", "https://www.youtube.com/watch?v=63FyNbJo4EQ"),
            YouTubeAttributionLicense,
        ),
    ),
)

/** The credits leaf: every source the app stands on, on its own sheet of paper. */
@Composable
internal fun AcknowledgementsPage(onBack: () -> Unit) {
    val uriHandler = LocalUriHandler.current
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
                if (acknowledgement.links.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        acknowledgement.links.forEach { link ->
                            Text(
                                text = link.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.quietClickable {
                                    uriHandler.openUri(link.url)
                                },
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(32.dp))
            Caption("This app is free, ad-free, and collects no data.")
            Spacer(Modifier.height(48.dp))
        }
    }
}
