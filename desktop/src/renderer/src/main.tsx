import '@fontsource-variable/bricolage-grotesque'
import '@fontsource-variable/geist'
import './styles/global.css'
import './styles/components.css'
import './styles/app.css'
import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { App } from './App'

document.documentElement.dataset.platform = window.platform

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <App />
  </StrictMode>
)
