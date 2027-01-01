import { useState } from 'react'
import { useUpdateReady } from '../appUpdate'
import { ReturnPill } from './reader/ReturnPill'

/** "Reload · new version", at the page's foot. Put off, it waits for the next launch. */
export function UpdatePill() {
  const ready = useUpdateReady()
  const [putOff, setPutOff] = useState(false)
  if (!ready || putOff) return null
  return (
    <ReturnPill
      label="Reload"
      detail="new version"
      heading="refresh"
      description="A new version is ready. Reload"
      onClick={() => location.reload()}
      onDismiss={() => setPutOff(true)}
      dismissLabel="Later"
    />
  )
}
