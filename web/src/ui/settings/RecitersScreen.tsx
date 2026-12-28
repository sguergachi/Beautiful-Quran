import { Fragment, useCallback, useEffect, useState, useSyncExternalStore } from 'react'
import type { Reciter, Surah } from '../../data/models'
import {
  actionIsFetch,
  allChaptersLabels,
  chaptersProgressFraction,
  chapterActionLabel,
  chapterComplete,
  chapterFactLine,
  chapterKey,
  chapterOffersDelete,
  chapterProgressFactLine,
  chapterProgressFraction,
  chapterLineLabels,
  deletePrompt,
  downloadPercent,
  formatUsage,
  isReciterBusy,
  isReciterPaused,
  recitationDownloads,
  reciterBytes,
  reciterProgressLabel,
  voiceLineFact,
  voiceVerbText,
  type ChapterDownload,
  type RecitationUsage,
  type ReciterDownloads,
} from '../../playback/recitationDownloads'
import { BackChevron } from '../kit/BackChevron'
import { ReciterChoices, type ReciterChoicesProps } from './ReciterChoices'

type Pending =
  | { kind: 'all' }
  | { kind: 'reciter'; reciterId: number }
  | { kind: 'chapter'; reciterId: number; surahId: number }

const samePending = (a: Pending | null, b: Pending) => JSON.stringify(a) === JSON.stringify(b)

/**
 * Android `RecitersPage`: every voice, and what of each is on this device.
 * Choose a reciter, star the ones Settings keeps, and fetch or let go of their
 * chapters — per reciter, per chapter, or all at once (#952). Each voice names
 * its style, audio quality and source. Confirmations happen in place on the
 * paper (Keep / Delete), never a dialog.
 */
export function RecitersScreen({
  surahs,
  onBack,
  ...choices
}: Omit<ReciterChoicesProps, 'below' | 'open'> & { surahs: Surah[]; onBack: () => void }) {
  const { reciters } = choices
  const progress = useSyncExternalStore(recitationDownloads.subscribe, recitationDownloads.getProgress)
  const [usage, setUsage] = useState<RecitationUsage | null>(null)
  const [rows, setRows] = useState<ReciterDownloads[] | null>(null)
  const [expanded, setExpanded] = useState<Set<number>>(() => new Set())
  const [pending, setPending] = useState<Pending | null>(null)
  const [deleting, setDeleting] = useState(false)

  const refresh = useCallback(async () => {
    const [nextUsage, nextRows] = await Promise.all([
      recitationDownloads.usage(),
      recitationDownloads.catalog(reciters, surahs),
    ])
    setUsage(nextUsage)
    setRows(nextRows)
  }, [reciters, surahs])

  useEffect(() => {
    void refresh().catch(() => setRows([]))
  }, [refresh, progress.revision])

  // Listening warms the evictable cache behind our back; keep its share fresh.
  useEffect(() => {
    const id = window.setInterval(() => {
      if (document.visibilityState === 'visible') void recitationDownloads.usage().then(setUsage).catch(() => undefined)
    }, 5000)
    return () => window.clearInterval(id)
  }, [])

  const remove = (work: () => Promise<void>) => {
    if (deleting) return
    setPending(null)
    setDeleting(true)
    void work().finally(() => {
      void refresh().finally(() => setDeleting(false))
    })
  }

  const surahName = (id: number) => surahs.find((s) => s.id === id)?.nameTransliteration ?? ''
  const loaded = rows != null && usage != null

  const toggle = (reciterId: number) => {
    if (!loaded) return
    setPending(null)
    setExpanded((prev) => {
      const next = new Set(prev)
      if (next.has(reciterId)) next.delete(reciterId)
      else next.add(reciterId)
      return next
    })
  }

  // A tap on the voice opens its chapters (Android ReciterChoiceRow onOpen);
  // the nuqta alone chooses it.
  const open = (reciter: Reciter) => {
    const expandedNow = loaded && expanded.has(reciter.id)
    return {
      expanded: expandedNow,
      label: `${expandedNow ? 'Hide' : 'Show'} chapters of ${reciter.name}`,
      onToggle: () => toggle(reciter.id),
    }
  }

  const voice = (reciter: Reciter) => {
    const row = rows?.find((r) => r.reciter.id === reciter.id) ?? { reciter, chapters: [] }
    const reciterId = reciter.id
    const busy = isReciterBusy(progress, reciterId)
    const hasPaused = isReciterPaused(progress, reciterId)
    const downloadable = row.chapters.filter((ch) => {
      const key = chapterKey(reciterId, ch.surah.id)
      return !chapterComplete(ch) && progress.active !== key && !progress.queued.includes(key) && !progress.paused.has(key)
    })
    const bytes = reciterBytes(row)
    const labels = allChaptersLabels({
      busy,
      paused: hasPaused && !busy,
      hasDownloadable: downloadable.length > 0,
      hasBytes: bytes > 0,
    })
    const run = (label: string) => {
      switch (label) {
        case 'Pause':
          recitationDownloads.pauseReciter(reciterId)
          break
        case 'Resume':
          recitationDownloads.resumeReciter(reciter, surahs)
          break
        case 'Delete':
          setPending({ kind: 'reciter', reciterId })
          break
        case 'Download all':
          recitationDownloads.downloadAll(reciter, downloadable.map((ch) => ch.surah))
          break
      }
    }
    return { row, bytes, labels, run }
  }

  // A voice's download line: what of it is kept, then its verbs. Closed, a
  // voice is its name, its facts and its gauge; the line unrolls above the
  // gauge and pushes it down, as the header its chapters are shelved under. A
  // tap on the fact closes them as a tap on the name does (that button is the
  // one assistive tech hears).
  const voiceLine = (reciter: Reciter) => {
    const subject = `chapters of ${reciter.name}`
    const onFact = () => toggle(reciter.id)
    const { row, bytes, labels, run } = voice(reciter)
    if (samePending(pending, { kind: 'reciter', reciterId: reciter.id })) {
      return (
        <FactVerbsLine
          className="download-voice-line"
          ask
          fact={deletePrompt(bytes)}
          onFact={onFact}
          verbs={[
            { text: 'Keep', fetch: true, ariaLabel: `Keep ${subject}`, onClick: () => setPending(null) },
            {
              text: 'Delete',
              fetch: false,
              ariaLabel: `Delete ${subject}`,
              onClick: () => remove(() => recitationDownloads.clearReciter(reciter)),
            },
          ]}
        />
      )
    }
    return (
      <FactVerbsLine
        className="download-voice-line"
        fact={voiceLineFact(row, reciterProgressLabel(progress, reciter.id, surahName), labels)}
        onFact={onFact}
        verbs={labels.map((label) => ({
          text: voiceVerbText(label, bytes <= 0, row.chapters.length),
          fetch: actionIsFetch(label),
          enabled: !deleting,
          ariaLabel: `${label} ${subject}`,
          onClick: () => run(label),
        }))}
      />
    )
  }

  // Under the voice, from its names' column to the edge: its line while open,
  // its gauge, as each chapter has its own, then its chapters while open.
  const below = (reciter: Reciter) => {
    const { row } = voice(reciter)
    const reciterId = reciter.id
    return (
      <>
        {/* Kept in the page while closed (hidden) so it can roll up. */}
        <div className="download-voice-head" data-open={(loaded && expanded.has(reciterId)) || undefined}>
          <div>
            <div>{loaded ? voiceLine(reciter) : null}</div>
          </div>
        </div>
        <Gauge fill={loaded ? chaptersProgressFraction(row) : null} />
        {loaded && expanded.has(reciterId) ? (
          <div className="download-chapters">
            {row.chapters.map((chapter) => (
              <ChapterRow
                key={chapter.surah.id}
                row={chapter}
                reciter={reciter}
                progress={progress}
                confirming={samePending(pending, { kind: 'chapter', reciterId, surahId: chapter.surah.id })}
                enabled={!deleting}
                onConfirm={() => setPending({ kind: 'chapter', reciterId, surahId: chapter.surah.id })}
                onKeep={() => setPending(null)}
                onDelete={() => remove(() => recitationDownloads.clearChapter(reciter, chapter.surah))}
              />
            ))}
          </div>
        ) : null}
      </>
    )
  }

  return (
    <div className="reciters">
      <button type="button" className="back settings-back" aria-label="Back" onClick={onBack}>
        <BackChevron />
      </button>
      <h1>Reciters</h1>
      {/* The page's storage, said as a voice's line is: the fact, then its verb. */}
      {!loaded ? (
        <FactVerbsLine className="download-fact-row--lead" fact="Downloads" verbs={[SETTLING]} />
      ) : samePending(pending, { kind: 'all' }) ? (
        <FactVerbsLine
          className="download-fact-row--lead"
          fact="Delete all downloads?"
          verbs={[
            { text: 'Keep', fetch: true, onClick: () => setPending(null) },
            { text: 'Delete', fetch: false, onClick: () => remove(() => recitationDownloads.clearAll()) },
          ]}
        />
      ) : (
        <FactVerbsLine
          className="download-fact-row--lead"
          fact={formatUsage(usage!)}
          verbs={
            deleting
              ? [SETTLING]
              : usage!.listenBytes + usage!.keepBytes > 0
                ? [{ text: 'Delete all', fetch: false, onClick: () => setPending({ kind: 'all' }) }]
                : []
          }
        />
      )}
      {progress.error ? <p className="settings-caption download-error">{progress.error}</p> : null}
      {/* No "All reciters" label: the title already says it. */}
      <section className="settings-section reciters-list">
        <ReciterChoices
          {...choices}
          reciters={[...reciters].sort((a, b) => a.name.localeCompare(b.name))}
          below={below}
          open={open}
        />
      </section>
    </div>
  )
}

function ChapterRow({
  row,
  reciter,
  progress,
  confirming,
  enabled,
  onConfirm,
  onKeep,
  onDelete,
}: {
  row: ChapterDownload
  reciter: Reciter
  progress: ReturnType<typeof recitationDownloads.getProgress>
  confirming: boolean
  enabled: boolean
  onConfirm: () => void
  onKeep: () => void
  onDelete: () => void
}) {
  const key = chapterKey(reciter.id, row.surah.id)
  const downloading = progress.active === key
  const waiting = progress.queued.includes(key)
  const pausedClock = progress.paused.get(key)
  const paused = pausedClock != null
  const pausedAyahs = pausedClock && pausedClock.ayahCount > 0 ? pausedClock.ayah : row.cached
  const percent = downloading
    ? downloadPercent(progress.ayah, progress.ayahCount)
    : paused
      ? downloadPercent(pausedAyahs, row.surah.ayahCount)
      : null
  const complete = chapterComplete(row)
  const facts =
    downloading || paused
      ? chapterProgressFactLine(downloading ? progress.ayah : pausedAyahs, row.surah.ayahCount, downloading ? percent : null)
      : chapterFactLine(row, waiting, paused)
  const action = chapterActionLabel(row, downloading, waiting, paused)
  const labels = chapterLineLabels(action, chapterOffersDelete(row, downloading, waiting, paused))
  const fill = chapterProgressFraction(downloading, paused, percent, complete)
  const name = row.surah.nameTransliteration
  const run = (label: string) => {
    switch (label) {
      case 'Download':
        recitationDownloads.downloadChapter(reciter, row.surah)
        break
      case 'Resume':
        recitationDownloads.resumeChapter(reciter, row.surah)
        break
      case 'Pause':
        recitationDownloads.pauseChapter(reciter.id, row.surah.id)
        break
      case 'Delete':
        onConfirm()
        break
    }
  }
  return (
    <div className="download-chapter">
      {/* A rung under the voices' names: chapters belong to the voice above. */}
      <div className="download-chapter-copy">
        <span className="download-chapter-name">{name}</span>
        {confirming ? (
          <FactVerbsLine
            className="download-chapter-line"
            ask
            fact={deletePrompt(row.bytes)}
            verbs={[
              { text: 'Keep', fetch: true, ariaLabel: `Keep ${name}`, onClick: onKeep },
              { text: 'Delete', fetch: false, ariaLabel: `Delete ${name}`, onClick: onDelete },
            ]}
          />
        ) : (
          <FactVerbsLine
            className="download-chapter-line"
            live={downloading || paused || complete}
            fact={facts}
            verbs={labels.map((label) => ({
              text: label,
              fetch: actionIsFetch(label),
              enabled,
              ariaLabel: `${label} ${name}`,
              onClick: () => run(label),
            }))}
          />
        )}
      </div>
      <Gauge fill={fill} />
    </div>
  )
}

/** A gold hairline track, filled in ink to the share that is kept. */
function Gauge({ fill }: { fill: number | null }) {
  return (
    <div className="download-gauge" aria-hidden="true">
      {fill != null && fill > 0 ? <i style={{ transform: `scaleX(${fill})` }} /> : null}
    </div>
  )
}

type LineVerb = { text: string; fetch: boolean; enabled?: boolean; ariaLabel?: string; onClick: () => void }

/** Stands in for a line's verbs while storage settles. */
const SETTLING: LineVerb = { text: '…', fetch: false, enabled: false, onClick: () => undefined }

/**
 * One grammar for the page's storage, each voice and each chapter (Android
 * `FactVerbsLine`): the fact, then its verbs, each after a " · ", in the
 * fact's own size. With no fact, the verbs are the whole line.
 */
function FactVerbsLine({
  fact,
  verbs,
  className,
  live = false,
  ask = false,
  onFact,
}: {
  fact: string | null
  verbs: LineVerb[]
  className?: string
  live?: boolean
  ask?: boolean
  onFact?: () => void
}) {
  return (
    <div
      className={`download-fact-row${className ? ` ${className}` : ''}`}
      data-live={live || undefined}
      data-ask={ask || undefined}
    >
      {fact == null ? null : onFact ? (
        <button type="button" className="download-fact download-fact-open" tabIndex={-1} aria-hidden="true" onClick={onFact}>
          {fact}
        </button>
      ) : (
        <span className="download-fact">{fact}</span>
      )}
      {verbs.map((verb, i) => (
        <Fragment key={verb.text}>
          {fact != null || i > 0 ? (
            <span className="download-sep" aria-hidden="true">
              ·
            </span>
          ) : null}
          <ActionWord
            label={verb.text}
            fetch={verb.fetch}
            enabled={verb.enabled ?? true}
            aria-label={verb.ariaLabel}
            onClick={verb.onClick}
          />
        </Fragment>
      ))}
    </div>
  )
}

/** A verb in its line's size: green fetches, ink lets go. */
function ActionWord({
  label,
  onClick,
  enabled = true,
  fetch = actionIsFetch(label),
  'aria-label': ariaLabel,
}: {
  label: string
  onClick: () => void
  enabled?: boolean
  fetch?: boolean
  'aria-label'?: string
}) {
  return (
    <button
      type="button"
      className="download-action"
      data-fetch={fetch || undefined}
      disabled={!enabled}
      aria-label={ariaLabel}
      onClick={onClick}
    >
      {label}
    </button>
  )
}
