import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import './index.css'
import App from './App.jsx'

// il punto da cui parte tutto il sito: prende il <div id="root"> di index.html e ci disegna dentro App.
// StrictMode serve solo in sviluppo, fa dei controlli in più e segnala gli errori
createRoot(document.getElementById('root')).render(
  <StrictMode>
    <App />
  </StrictMode>,
)
