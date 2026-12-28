# Full-corpus timing sources

These manifests are the narrow admission path for a **new** highlighted voice.
They do not approve edits to any timing row that already ships. The timing
delta gate accepts a corpus only when:

- every delta for that reciter is an added row (or the entry is a replacement, below);
- the row count and the hash of every `(key, payloadHash)` pair match exactly;
- the source archive URL and SHA-256 are pinned; and
- any missing upstream row has durable acoustic evidence here.

This keeps ordinary corrections behind the stricter per-row dual-model verdict
gate while making a reviewed 6,236-row open dataset practical to import.

A voice that already ships may also be re-timed whole (`pinned_corpus_replacement`): the hash
then covers each changed row's old and new payload, no row may be lost, and the entry pins the
alignment artifact and names the models that heard it. It matches nothing but that exact change.

Twelve EveryAyah voices are our own alignment of the exact clips streamed, repeats included, by the
two phoneme models in `tools/reciter_align` with MMS-300m as arbiter. Ash-Shuraym, Al-Shatri,
Abdul Basit's and Minshawi's Mujawwads, Al-Husary's Muallim and Al-Tablawi came in on quran-align's
one-pass clock (`shuraym-`, `shatri-`, `abdul-basit-mujawwad-`, `minshawi-mujawwad-`,
`husary-muallim-`, `tablawi-alignment.json.gz`); their older entries here stay as history.
Alafasy, As-Sudais, Hani Ar-Rifai and the Murattals of Al-Husary, Abdul Basit and Minshawi were on
Quran.com's times, which the app downloaded and may not bundle (`alafasy-`, `sudais-`, `hani-`,
`husary-`, `abdul-basit-`, `minshawi-alignment.json.gz`). No Quran.com number is in any of these
files, and `test_build_db.py` checks that each of the twelve ships exactly as its artifact says.

Yasser Al-Dosari uses Qur'anic Universal Audio over the same whole-surah source,
rebased by `yasser-everyayah-clock.json` onto the first MPEG frame physically
present in each streamed clip. Every source occurrence inside that clip stays
in order, including 163 clips with an additional full or partial pass. The five
clips that cannot byte-match the QUA source are named by that clock artifact
and use the two-model evidence in `yasser-1-1-dual-model.json` and
`yasser-unmatched-dual-model.json`.

Regenerate the clock artifact only from locally downloaded source chapters and
8 KiB EveryAyah prefixes with `tools/build_yasser_clock_map.py`; its two corpus
hashes bind all 114 source files and all 6,236 clip prefixes used by the map.

Tawfeek As-Sawaigh has no per-verse source at all: the app streams each verse as a
byte range of his public surah recording (`tawfeek-verse-index.json`). His word times
are our own, from `tools/reciter_align` (`tawfeek-alignment.json.gz`, pinned to the
SHA-256 of all 114 recordings). MMS-300m aligned the whole surahs first and made the cuts;
since December 2026 the times are those of the two phoneme models, which heard each slice
as a clip, and the cuts were made again from them (`reciter_align/slices.py`: `join`, hear,
`pack`, then `build_verse_index.py --reciter tawfeek`, and the slices whose cut moved over
speech heard once more). The spoken openings between verses are still the first pass's.

Saad Al-Ghamdi, Ahmed Al-Ajmi, Fares Abbad and Ali Al-Hudhaify are streamed and timed
the same way from QuranicAudio's whole-surah recordings (`<key>-verse-index.json`,
`<key>-alignment.json.gz`; keys in `tools/range_reciters.py`). Maher Al-Muaiqly streams
from EveryAyah's 128 kbps clips; `muaiqly-alignment.json.gz` is our alignment of those
exact clips, each aligned alone to its own verse (`reciter_align join`, then `align
--clips`; each clip pinned by its size and each surah by a hash over its clips' hashes). It too
was first timed by MMS and is now by the two phoneme models.

Noreen Muhammad Siddique (`noreen-*`) is a range reciter like Ghamdi, from QuranicAudio's
Naqaa Studio recording, in the riwaya of ad-Duri ʿan Abi ʿAmr, aligned to the Hafs text.
