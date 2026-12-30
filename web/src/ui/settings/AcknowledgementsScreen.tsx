import { BackChevron } from '../kit/BackChevron'

export type Acknowledgement = {
  title: string
  body: string
}

/** The sources this app stands on — mirrors Android's AcknowledgementsPage. */
export const ACKNOWLEDGEMENTS: Acknowledgement[] = [
  {
    title: 'Quran text and translation',
    body: 'Uthmani script and Saheeh International translation via the quran-json project, from Tanzil and Al Quran Cloud. Free with attribution.',
  },
  {
    title: 'Word-by-word gloss',
    body: 'Word-by-word translation, transliteration, and QCF layout from the Quran Foundation authenticated Content API, held in a seven-day local cache. Governed by the QF Developer Terms.',
  },
  {
    title: 'Other translations and tafsir',
    body: 'The translations of Abdel Haleem, Hilali & Khan, Maududi, Pickthall, Taqi Usmani and Yusuf Ali, Tafsir Ibn Kathir (Abridged), Ma’arif al-Quran by Mufti Muhammad Shafi and Tazkirul Quran by Maulana Wahiduddin Khan, in English, provided by Quran Foundation through its Content API and kept on your device. Governed by the QF Developer Terms.',
  },
  {
    title: 'Roots and morphology',
    body: 'Root, lemma, and morphological annotation from the Quranic Arabic Corpus (corpus.quran.com), © Kais Dukes, University of Leeds. Free with attribution and link.',
  },
  {
    title: 'Word timings',
    body: 'Every reciter but Yasser Al-Dosari: aligned word by word from each recording, repeats included, with open speech models: Quran Muaalem and quran-phoneme-w2v-bert (MIT), with MMS (Meta, CC-BY-NC 4.0) as arbiter.',
  },
  {
    title: 'Yasser Al-Dosari timings',
    body: 'Word timings from Qur’anic Universal Audio, CC-BY 4.0.',
  },
  {
    title: 'Recitation audio',
    body: 'Streamed from everyayah.com; Tawfeek As-Sawaigh from mp3quran.net; Saad Al-Ghamdi, Ahmed Al-Ajmi, Fares Abbad, Ali Al-Hudhaify and Noreen Muhammad Siddique (Naqaa Studio) from quranicaudio.com. Noreen Muhammad Siddique recites the riwaya of ad-Duri ʿan Abi ʿAmr, and the text is shown in it with him. Free; all rights to the recitations belong to the respective reciters.',
  },
  {
    title: 'English typeface',
    body: 'Junicode by Peter S. Baker (SIL OFL 1.1), with EB Garamond (SIL OFL 1.1) supplying the letters it lacks. The tafsir’s Arabic is cut from Scheherazade New by SIL Global (SIL OFL 1.1). Font licenses accompany the app.',
  },
  {
    title: 'Arabic typefaces and ad-Duri text',
    body: 'KFGQPC HAFS and Douri Uthmanic Scripts, and the text of the riwaya of ad-Duri, © King Fahd Glorious Quran Printing Complex, Madinah. Redistribution permission / official license confirmation pending.',
  },
]

/** The credits leaf: every source the app stands on, on its own sheet. */
export function AcknowledgementsScreen({ onBack }: { onBack: () => void }) {
  return (
    <div className="acknowledgements">
      <button type="button" className="back settings-back" aria-label="Back" onClick={onBack}>
        <BackChevron />
      </button>
      <h1>Acknowledgements</h1>
      <p className="settings-caption acknowledgements-caption">
        Every source this app stands on.
      </p>
      {ACKNOWLEDGEMENTS.map((entry) => (
        <section key={entry.title} className="acknowledgements-entry">
          <h2 className="acknowledgements-title">{entry.title}</h2>
          <p className="acknowledgements-body">{entry.body}</p>
        </section>
      ))}
      <p className="settings-caption acknowledgements-foot">
        This app is free, ad-free, and collects no data.
      </p>
    </div>
  )
}
