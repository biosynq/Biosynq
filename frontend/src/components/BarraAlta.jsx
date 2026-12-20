// Barra in alto (sopra ogni pagina della piattaforma): dove sono, che giorno è,
// stato della connessione e chi è entrato. Sul telefono ha anche il bottone del menu.
import { useEffect, useState } from 'react'
import { useLocation } from 'react-router'
import { iniziali } from '../logica/testi.js'
import { SimboloLogo } from './Logo.jsx'
import { IconaMenu, IconaCalendario } from './Icone.jsx'
import './BarraAlta.css'

// Nome della sezione a partire dall'indirizzo, es. "/campi" → "Campi".
// startsWith = "comincia con", endsWith = "finisce con". L'ordine conta: "/stazione/2/modifica" comincia
// anche con "/stazione", quindi i casi più precisi vanno controllati prima di quello generico.
function sezioneDi(percorso) {
  if (percorso === '/') return 'Panoramica'
  if (percorso.startsWith('/mappa')) return 'Mappa'
  if (percorso.startsWith('/campi')) return 'Campi'
  if (percorso.startsWith('/profilo')) return 'Profilo'
  if (percorso.startsWith('/aggiungi-stazione')) return 'Aggiungi stazione'
  if (percorso.endsWith('/modifica')) return 'Modifica stazione'
  if (percorso.endsWith('/attiva')) return 'Attiva stazione'
  if (percorso.startsWith('/stazione')) return 'Dettaglio stazione'
  return 'BIOSYNQ'
}

// utente = chi è entrato (per le iniziali); apriMenu = funzione di App che apre la barra laterale
function BarraAlta({ utente, apriMenu }) {
  // useLocation = l'indirizzo attuale; quando si cambia pagina questo componente si ridisegna da solo.
  const { pathname } = useLocation()

  // Orologio: ogni 30 secondi mettiamo nello stato l'ora attuale, e React ridisegna la barra.
  // useState(() => new Date()) = la data iniziale si calcola una volta sola, non a ogni ridisegno.
  // clearInterval nella pulizia: se la barra sparisce, il timer si ferma.
  const [adesso, setAdesso] = useState(() => new Date())
  useEffect(() => {
    const timer = setInterval(() => setAdesso(new Date()), 30000)
    return () => clearInterval(timer)
  }, [])

  // "domenica 20 dicembre" e "13:50", sempre in ora italiana anche se il computer ha un altro fuso
  const data = adesso.toLocaleDateString('it-IT', {
    timeZone: 'Europe/Rome', weekday: 'long', day: 'numeric', month: 'long',
  })
  const ora = adesso.toLocaleTimeString('it-IT', {
    timeZone: 'Europe/Rome', hour: '2-digit', minute: '2-digit',
  })

  return (
    <header className="barra-alta">
      {/* Le tre lineette: si vedono solo sul telefono (BarraAlta.css). aria-label = nome del bottone per i lettori di schermo */}
      <button type="button" className="barra-alta-menu" aria-label="Apri il menu" onClick={apriMenu}>
        <IconaMenu />
      </button>
      <span className="barra-alta-logo-mobile"><SimboloLogo dimensione={30} /></span>

      <div className="barra-alta-sezione">
        <span>Piattaforma</span>
        <span className="separatore">/</span>
        <strong>{sezioneDi(pathname)}</strong>
      </div>

      <div className="barra-alta-destra">
        {/* Scritta fissa: indica che la piattaforma è aperta, NON controlla la connessione in tempo reale */}
        <span className="pillola-stato" title="Connessione al server attiva">
          <span className="punto-vivo" />
          Sistema operativo
        </span>

        <span className="barra-alta-data">
          <IconaCalendario dimensione={16} />
          <span className="data-lunga">{data}</span>
          <strong>{ora}</strong>
        </span>

        <span className="avatar avatar-piccolo" title={utente.nomeUtente}>
          {iniziali(utente.nomeUtente)}
        </span>
      </div>
    </header>
  )
}

export default BarraAlta
