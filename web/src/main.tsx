import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { listenForInstall } from './install'
import { App } from './ui/App'
import './ui/theme/styles.css'

listenForInstall()

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <App />
  </StrictMode>,
)
