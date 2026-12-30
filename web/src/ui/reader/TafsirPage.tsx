/**
 * One verse and what each scholar says of it — Android `TafsirPage`, on the word viewer's sheet and
 * in its layout: the verse stands where the held word does (docs/ANNOTATIONS.md).
 */
import './tafsirPage.css'
import { useLayoutEffect, useMemo, useRef, useState, type KeyboardEvent } from 'react'
import { tafsirOf } from '../../data/tafsir'
import { keepText } from '../../data/texts'
import { translationOf } from '../../data/translations'
import { TAFSIR_SOURCES, tafsirExplaining, tafsirSource, type TafsirEdition } from '../../shared/Tafsir'
import { TRANSLATION_SOURCES, translationSource } from '../../shared/Translation'
import { appStore, useAppSelector, type TafsirPageState } from '../../store/appStore'
import { formatAyahNumberMark } from '../../util/digits'
import { IconClose } from '../icons/PlaybackIcons'
import { DisclosureChevron, ForwardChevron } from '../kit/DisclosureChevron'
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
  const revision = useAppSelector((s) => s.textsRevision)
  // The scholar read under the verses is first, and open. The others wait folded beneath.
  const main = useAppSelector((s) => s.settings.tafsirEdition)
  const order = [tafsirSource(main), ...TAFSIR_SOURCES.filter((source) => source.edition !== main)]
  // Kept from verse to verse, so the scholars being compared stay open.
  const [open, setOpen] = useState<ReadonlySet<TafsirEdition>>(() => new Set([main]))
  const chapterPassages = useMemo(
    () => TAFSIR_SOURCES.map(({ edition }) => [edition, tafsirOf(edition).passages(chapter.surah.id)] as const),
    // eslint-disable-next-line react-hooks/exhaustive-deps -- the revision stands for the caches' contents
    [chapter, revision],
  )
  // The other downloaded translations fold out under the one being read.
  const shownIn = chapter.renderedBy ?? 'saheeh'
  const [comparing, setComparing] = useState(false)
  const others = useMemo(
    () => TRANSLATION_SOURCES.filter(({ edition }) => edition !== shownIn).flatMap(({ edition, name }) => {
      const verses = edition === 'saheeh'
        ? new Map(chapter.ayahs.map((verse) => [verse.number, verse.translation]))
        : translationOf(edition)?.verses(chapter.surah.id)
      return verses?.size ? [{ name, verses }] : []
    }),
    // eslint-disable-next-line react-hooks/exhaustive-deps -- the revision stands for the caches' contents
    [chapter, shownIn, revision],
  )
  const passages = new Map(chapterPassages.map(([edition, all]) => [edition, tafsirExplaining(all, ayah)]))
  const toggle = (edition: TafsirEdition, head: HTMLElement) => {
    const next = new Set(open)
    if (next.delete(edition)) {
      // Folded from deep inside, the page would land in whatever comes after.
      const section = head.parentElement
      if (section && section.getBoundingClientRect().top < head.getBoundingClientRect().top) section.scrollIntoView({ block: 'start' })
    } else {
      next.add(edition)
      // Asks for it as plainly as Settings does.
      const { settings } = appStore.getSnapshot()
      appStore.updateSettings(keepText(settings, tafsirSource(edition).resourceId))
    }
    setOpen(next)
  }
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
            <p className="tafsir-chapter">{surah.nameTransliteration}</p>
            <p className="tafsir-number ayah-mark">{formatAyahNumberMark(ayah, arabicDigits, true, surah.id)}</p>
            <p className="tafsir-verse" lang="ar" dir="rtl">{verse?.text}</p>
            <p className="tafsir-translator">{translationSource(shownIn).name}</p>
            <p className="tafsir-translation">{verse?.rendering ?? verse?.translation}</p>
          </div>
        </header>

        <main className="root-prose-measure">
          {others.length ? (
            <section className="root-section tafsir-section">
              <div className="tafsir-head" onClick={() => setComparing(!comparing)}>
                <ExplainedHeading
                  kind="section"
                  label="Other translations"
                  trailing={(
                    <button type="button" aria-expanded={comparing} aria-label="Other translations">
                      <DisclosureChevron expanded={comparing} />
                    </button>
                  )}
                />
              </div>
              {comparing ? others.map(({ name, verses }) => (
                <div key={name}>
                  <p className="tafsir-translator tafsir-translator--other">{name}</p>
                  <p className="tafsir-prose">{verses.get(ayah)}</p>
                </div>
              )) : null}
            </section>
          ) : null}
          {order.map((source) => {
            const { edition } = source
            const isOpen = open.has(edition)
            const passage = passages.get(edition) ?? null
            const work = (
              <p className="tafsir-note">
                {source.work}
                {passage && passage.fromAyah !== passage.toAyah
                  ? ` · on verses ${passage.fromAyah}–${passage.toAyah}` : null}
              </p>
            )
            return (
              <section key={edition} className="root-section tafsir-section">
                <div
                  className="tafsir-head"
                  onClick={(event) => {
                    // The ⓘ has its own business.
                    if (!(event.target as Element).closest('.root-info-button, .root-explanation')) toggle(edition, event.currentTarget)
                  }}
                >
                  <ExplainedHeading
                    kind="section"
                    label={source.scholar}
                    explanation={source.about}
                    trailing={(
                      <button type="button" aria-expanded={isOpen} aria-label={source.scholar}>
                        <DisclosureChevron expanded={isOpen} />
                      </button>
                    )}
                  />
                  {isOpen ? null : work}
                </div>
                {isOpen ? (
                  <div key={ayah} className="tafsir-turn">
                    {work}
                    {passage ? null : (
                      <p className="tafsir-prose">
                        {tafsirOf(edition).downloaded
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
                  </div>
                ) : null}
              </section>
            )
          })}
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
