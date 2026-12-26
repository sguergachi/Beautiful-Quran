import { describe, expect, it, vi } from 'vitest'

vi.mock('../../store/appStore', () => ({
  appStore: { setSheet: vi.fn() },
}))

import { appStore } from '../../store/appStore'
import { openReciters } from './openReciters'
import { openSettingsPage, takeSettingsPageRequest } from './openSettingsPage'

describe('openSettingsPage / openReciters', () => {
  it('shares one request slot so the newest request wins with no stale flag', () => {
    takeSettingsPageRequest()
    openReciters()
    openSettingsPage('customize')
    expect(takeSettingsPageRequest()).toBe('customize')
    expect(takeSettingsPageRequest()).toBeNull()

    openSettingsPage('playback')
    openReciters()
    expect(takeSettingsPageRequest()).toBe('reciters')
    expect(takeSettingsPageRequest()).toBeNull()
    expect(appStore.setSheet).toHaveBeenCalledWith('settings')
  })
})
