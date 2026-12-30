/**
 * One verse and all that one scholar says of it — Android `TafsirPage`, on the word viewer's sheet and
 * in its layout: the verse stands where the held word does (docs/ANNOTATIONS.md).
 */
import './tafsirPage.css'
import { useLayoutEffect, useMemo, useRef, type KeyboardEvent } from 'react'
import { tafsirs } from '../../data/tafsir'
import { TAFSIR_SOURCES, tafsirExplaining, tafsirSource } from '../../shared/Tafsir'
import { appStore, useAppSelector, type TafsirPageState } from '../../store/appStore'
import { formatAyahNumberMark } from '../../util/digits'
import { IconClose } from '../icons/PlaybackIcons'
import { ForwardChevron } from '../kit/DisclosureChevron'
import { ReferenceBleed, ReferenceSheet, useCollapsedTitle, type SheetPage } from '../root/ReferenceSheet'
import { ExplainedHeading } from '../root/RootViewer'

const finishClose = () => appStore.finishCloseTafsir()

interface Reading {
  fontScale: number
  arabicDigits: boolean
  onStep: (ayah: number) => void
}

export function TafsirPage(reading: Reading) {
  const page = useAppSelector((s) => s.tafsirPage)
  const closing = useAppSelector((s) => s.tafsirPageClosing)
  if (!page) return null
  return (
    <ReferenceSheet closing={closing} onClosed={finishClose}>
      {(leaf) => <TafsirBleed {...reading} {...page} closing={closing} leaf={leaf} />}
    </ReferenceSheet>
  )
}

function TafsirBleed({ chapter, ayah, origin, closing, leaf, fontScale, arabicDigits, onStep }: Reading & TafsirPageState & {
  closing: boolean
  leaf: SheetPage
}) {
  const rootRef = useRef<HTMLDivElement>(null)
  const openingRef = useRef<HTMLElement>(null)
  const { showTopTitle, scrollToTop } = useCollapsedTitle(rootRef, openingRef)
  const revision = useAppSelector((s) => s.tafsirRevision)
  const edition = useAppSelector((s) => s.settings.tafsirEdition)
  const passage = useMemo(
    () => tafsirExplaining(tafsirs.of(edition).passages(chapter.surah.id), ayah),
    // eslint-disable-next-line react-hooks/exhaustive-deps -- the revision stands for the cache's contents
    [chapter, ayah, edition, revision],
  )
  const source = tafsirSource(edition)
  useLayoutEffect(() => {
    const root = rootRef.current
    root?.scrollTo({ top: 0, behavior: 'instant' })
    // At either end of the chapter the step just pressed is gone, and the keyboard's place with it.
    if (document.activeElement === document.body) root?.focus({ preventScroll: true })
  }, [ayah])

  const { surah } = chapter
  const verse = chapter.ayahs[ayah - 1]
  const reference = `${surah.nameTransliteration} ${surah.id}:${ayah}`
  const previous = ayah > 1 ? ayah - 1 : null
  const next = ayah < surah.ayahCount ? ayah + 1 : null
  const onKeyDown = (event: KeyboardEvent) => {
    if (event.altKey || event.ctrlKey || event.metaKey || event.shiftKey) return
    const to = event.key === 'ArrowLeft' ? previous : event.key === 'ArrowRight' ? next : null
    if (to == null) return
    event.preventDefault()
    onStep(to)
  }

  return (
    <ReferenceBleed
      label="Tafsir"
      className="tafsir-bleed"
      bleedRef={rootRef}
      page={leaf}
      closing={closing}
      onClosed={finishClose}
      origin={origin}
      onKeyDown={onKeyDown}
    >
      <div className="ink-bleed-inner tafsir-page" style={{ ['--tafsir-scale' as string]: 0.9 + 0.1 * fontScale }}>
        <div className="ink-bleed-chrome">
          <div className="root-collapsed-title" data-visible={showTopTitle || undefined} inert={!showTopTitle}>
            <button type="button" className="tafsir-collapsed" aria-label="Scroll to top" onClick={scrollToTop}>
              {reference}
            </button>
          </div>
          <button type="button" className="close" aria-label="Close" onClick={() => appStore.closeTafsir()}>
            <IconClose width="1.35em" height="1.35em" />
          </button>
        </div>

        <header ref={openingRef} className="root-opening root-prose-measure">
          <div key={ayah} className="tafsir-turn">
            <p className="tafsir-reference">{reference}</p>
            <p className="tafsir-verse" lang="ar" dir="rtl">
              {verse?.text}{'\u00a0'}
              <span className="ayah-mark">{formatAyahNumberMark(ayah, arabicDigits, false)}</span>
            </p>
            <p className="tafsir-translator">Saheeh International</p>
            <p className="tafsir-translation">{verse?.translation}</p>
          </div>
        </header>

        <main key={`${ayah}-${edition}`} className="root-section root-prose-measure tafsir-turn">
          <ExplainedHeading kind="section" label={source.scholar} explanation={source.about} />
          <p className="tafsir-note">
            {source.work}
            {passage && passage.fromAyah !== passage.toAyah ? ` · on verses ${passage.fromAyah}–${passage.toAyah}` : null}
          </p>
          <div className="tafsir-others">
            {TAFSIR_SOURCES.filter((other) => other !== source).map((other) => (
              <button
                key={other.edition}
                type="button"
                aria-label={`Read ${other.scholar}`}
                onClick={() => {
                  // The pressed name leaves with its row; the keyboard stays on the page.
                  rootRef.current?.focus({ preventScroll: true })
                  appStore.updateSettings({ tafsirEdition: other.edition })
                }}
              >
                {other.scholar}
              </button>
            ))}
          </div>
          {passage ? null : (
            <p className="tafsir-prose">
              {tafsirs.of(edition).downloaded
                ? 'He has no separate comment on this verse.'
                : 'Downloading for the first time. This needs a connection.'}
            </p>
          )}
          {passage?.blocks().map(({ kind, text }, index) => kind === 'heading' ? <h3 key={index} dir="auto">{text}</h3> : (
            <p
              key={index}
              className={kind === 'arabic' ? 'tafsir-arabic' : 'tafsir-prose'}
              lang={kind === 'arabic' ? 'ar' : undefined}
              dir={kind === 'arabic' ? 'rtl' : 'auto'}
            >
              {text}
            </p>
          ))}
        </main>

        <nav className="tafsir-steps root-prose-measure" aria-label="Verses">
          {previous == null ? <span /> : (
            <button type="button" aria-label={`Previous, verse ${previous}`} onClick={() => onStep(previous)}>
              <ForwardChevron className="tafsir-back" /> Verse {previous}
            </button>
          )}
          {next == null ? null : (
            <button type="button" aria-label={`Next, verse ${next}`} onClick={() => onStep(next)}>
              Verse {next} <ForwardChevron />
            </button>
          )}
        </nav>
      </div>
    </ReferenceBleed>
  )
}
