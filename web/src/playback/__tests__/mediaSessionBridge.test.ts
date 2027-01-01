import { existsSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { describe, expect, it, vi } from 'vitest'
import {
  LOCK_SCREEN_ARTWORK,
  MediaSessionBridge,
  type MediaSessionActions,
  type MediaSessionTrack,
} from '../mediaSessionBridge'

function actions(): MediaSessionActions {
  return {
    play: vi.fn(),
    pause: vi.fn(),
    previous: vi.fn(),
    next: vi.fn(),
  }
}

describe('MediaSessionBridge', () => {
  it('is inert when Media Session is unavailable', () => {
    const createMetadata = vi.fn()
    const bridge = new MediaSessionBridge(actions(), null, createMetadata)

    bridge.update({ title: 'Al-Fatihah 1', artist: 'Alafasy', album: 'Beautiful Quran' })

    expect(createMetadata).not.toHaveBeenCalled()
  })

  it('binds the four transport actions and takes the skip buttons away', () => {
    const handlers = new Map<string, () => void>()
    const session = {
      metadata: null,
      setActionHandler: vi.fn((name: string, handler: () => void) => {
        handlers.set(name, handler)
      }),
    }
    const bound = actions()

    new MediaSessionBridge(
      bound,
      session as unknown as MediaSession,
      vi.fn(),
    )

    expect(session.setActionHandler).toHaveBeenCalledTimes(6)
    handlers.get('play')?.()
    handlers.get('pause')?.()
    handlers.get('previoustrack')?.()
    handlers.get('nexttrack')?.()
    expect(bound.play).toHaveBeenCalledOnce()
    expect(bound.pause).toHaveBeenCalledOnce()
    expect(bound.previous).toHaveBeenCalledOnce()
    expect(bound.next).toHaveBeenCalledOnce()
  })

  it('publishes lock-screen artwork that exists in the public icons', () => {
    expect(LOCK_SCREEN_ARTWORK.map((image) => image.src)).toEqual([
      '/icons/app-192.png',
      '/icons/app-512.png',
    ])
    for (const image of LOCK_SCREEN_ARTWORK) {
      expect(
        existsSync(
          fileURLToPath(new URL(`../../../public${image.src}`, import.meta.url)),
        ),
      ).toBe(true)
    }
  })

  it('publishes track metadata without rebinding actions', () => {
    const session = {
      metadata: null as MediaMetadata | null,
      setActionHandler: vi.fn(),
    }
    const createMetadata = vi.fn((track: MediaSessionTrack) => track as unknown as MediaMetadata)
    const bridge = new MediaSessionBridge(
      actions(),
      session as unknown as MediaSession,
      createMetadata,
    )
    const track = {
      title: 'Al-Baqarah — Basmalah',
      artist: 'Al-Husary',
      album: 'Beautiful Quran',
      artwork: LOCK_SCREEN_ARTWORK,
    }

    bridge.update(track)

    expect(createMetadata).toHaveBeenCalledWith(track)
    expect(session.metadata).toBe(track)
    expect(session.setActionHandler).toHaveBeenCalledTimes(6)
  })
})
