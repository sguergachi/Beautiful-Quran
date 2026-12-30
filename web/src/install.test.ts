import { describe, expect, it } from 'vitest'
import { installWay } from './install'

describe('installWay', () => {
  it('uses the browser’s own offer when it makes one', () => {
    expect(installWay(true, false, false)).toBe('prompt')
  })

  it('points to the Share menu on iOS, which makes no offer', () => {
    expect(installWay(false, false, true)).toBe('share')
  })

  it('says nothing once installed, or where there is no way', () => {
    expect(installWay(true, true, false)).toBeNull()
    expect(installWay(false, true, true)).toBeNull()
    expect(installWay(false, false, false)).toBeNull()
  })
})
