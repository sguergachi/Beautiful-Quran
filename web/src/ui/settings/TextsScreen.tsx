import { useEffect, useState, useSyncExternalStore } from 'react'
import { appStore, useAppSelector } from '../../store/appStore'
import type { Settings } from '../../data/settings'
import type { QfTextCache } from '../../data/qfText'
import { applyAyahTranslation } from '../../data/customizePolicy'
import { tafsirOf } from '../../data/tafsir'
import { keepText, tafsirChoice, translationChoice, wantsText, withoutText } from '../../data/texts'
import { translationOf } from '../../data/translations'
import { TAFSIR_SOURCES } from '../../shared/Tafsir'
import { TEXT_WITHDRAWN, textProgress } from '../../shared/TextParts'
import { TRANSLATION_SOURCES } from '../../shared/Translation'
import { BackChevron } from '../kit/BackChevron'
import type { BrushCheckParams } from '../kit/brushCheck'
import { PaperChoiceList, type PaperChoiceOption } from '../kit/PaperChoiceList'
import { PaperSwitch } from '../kit/PaperSwitch'

/** Redrawn with each part that lands, without the page around it. */
function Progress({ cache }: { cache: QfTextCache }) {
  const share = useSyncExternalStore(cache.watch, cache.share)
  return textProgress(share, cache.status === 'waiting', null)
}

/** Android `TextsPage`: every English translation and tafsir, to switch on, choose, download or delete. */
export function TextsScreen({
  settings,
  checkParams,
  checkPaintToken,
  onBack,
}: {
  settings: Settings
  checkParams: BrushCheckParams
  checkPaintToken: number
  onBack: () => void
}) {
  // The caches' standing is read as the page draws; this redraws it when any of them moves.
  useAppSelector((s) => s.textsRevision)
  // The one whose Delete is asking, by Quran Foundation id. Left alone, it stops.
  const [asking, setAsking] = useState<number | null>(null)
  useEffect(() => {
    if (asking == null) return
    const timer = window.setTimeout(() => setAsking(null), 6_000)
    return () => window.clearTimeout(timer)
  }, [asking])

  const option = <T extends string>(
    value: T, label: string, about: string, id: number, cache: QfTextCache | undefined,
  ): PaperChoiceOption<T> => {
    if (!cache) return { value, label, description: about }
    const kept = cache.status === 'kept'
    const withdrawn = cache.status === 'withdrawn' && wantsText(settings, id)
    const coming = !kept && !withdrawn && wantsText(settings, id)
    const action = (text: string, onClick: () => void, fetch = false) => (
      <button type="button" className="download-action" data-fetch={fetch || undefined} aria-label={`${text} ${label}`} onClick={onClick}>
        {text}
      </button>
    )
    return {
      value,
      label,
      description: asking === id ? 'Delete it from this device?'
        : withdrawn ? TEXT_WITHDRAWN : coming ? <Progress cache={cache} /> : about,
      trailing: (
        <span className="texts-actions">
          {asking === id ? (
            <>
              {action('Keep', () => setAsking(null), true)}
              {action('Delete', () => {
                setAsking(null)
                appStore.updateSettings(withoutText(settings, id))
                void cache.clear()
              })}
            </>
          ) : kept ? action('Delete', () => setAsking(id))
            // What has come of it stays, so asking again goes on from there.
            : coming ? action('Stop', () => appStore.updateSettings(withoutText(settings, id))) : action('Download', () => appStore.updateSettings(keepText(settings, id)), true)}
        </span>
      ),
    }
  }

  return (
    <div className="texts-settings">
      <button type="button" className="back settings-back" aria-label="Back" onClick={onBack}>
        <BackChevron />
      </button>
      <h1>Translations &amp; tafsir</h1>
      <p className="settings-caption reciters-caption">
        Switch on what is read under the verses. Choose a work to read it; each downloads once, then opens offline.
      </p>
      <section className="settings-section">
        <h2>Translations</h2>
        <PaperSwitch
          id="setting-texts-translation"
          label="Ayah translation"
          checked={settings.showTranslation}
          checkParams={checkParams}
          paintToken={checkPaintToken}
          onChange={(checked) => appStore.updateSettings(applyAyahTranslation(settings, checked))}
        />
        <PaperChoiceList
          aria-label="Translation"
          value={settings.showTranslation ? settings.translationEdition : 'none'}
          options={TRANSLATION_SOURCES.map(({ edition, name, about, resourceId }) =>
            option<typeof edition | 'none'>(edition, name, about, resourceId, translationOf(edition)))}
          onChange={(edition) => {
            if (edition !== 'none') appStore.updateSettings(translationChoice(settings, edition))
          }}
        />
      </section>
      <section className="settings-section">
        <h2>Tafsir</h2>
        <PaperSwitch
          id="setting-texts-tafsir"
          label="Tafsir"
          checked={settings.tafsirEnabled}
          checkParams={checkParams}
          paintToken={checkPaintToken}
          onChange={(checked) => appStore.updateSettings({ tafsirEnabled: checked })}
        />
        <PaperChoiceList
          aria-label="Tafsir"
          value={settings.tafsirEnabled ? settings.tafsirEdition : 'none'}
          options={TAFSIR_SOURCES.map(({ edition, scholar, work, resourceId }) =>
            option<typeof edition | 'none'>(edition, scholar, work, resourceId, tafsirOf(edition)))}
          onChange={(edition) => {
            if (edition !== 'none') appStore.updateSettings(tafsirChoice(settings, edition))
          }}
        />
      </section>
    </div>
  )
}
