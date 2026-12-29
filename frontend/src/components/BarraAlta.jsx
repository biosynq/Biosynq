// La barra in alto, sopra ogni pagina della piattaforma: dice dove sei, che giorno è
// e chi è entrato. Sul telefono c'è anche il bottone del menu
import { useEffect, useState } from 'react'
import { useLocation } from 'react-router'
import { iniziali } from '../logica/testi.js'
import { SimboloLogo } from './Logo.jsx'
import { IconaMenu, IconaCalendario } from './Icone.jsx'
import './BarraAlta.css'

// il nome della sezione preso dall'indirizzo, tipo "/campi" diventa "Campi".
// startsWith vuol dire "comincia con", endsWith "finisce con". L'ordine conta, perché "/stazione/2/modifica"
// comincia anche con "/stazione", quindi i casi più precisi vanno controllati prima di quello generico
function sezioneDi(percorso) {
  if (percorso === '/') return 'Panoramica'
  if (percorso.startsWith('/mappa')) return 'Mappa'
  if (percorso.startsWith('/campi')) return 'Campi'
  if (percorso.startsWith('/profilo')) return 'Profilo'
  if (percorso.startsWith('/piani')) return 'Piani e acquisti'
  if (percorso.startsWith('/contatta')) return 'Team vendite'
  if (percorso.startsWith('/aggiungi-stazione')) return 'Aggiungi stazione'
  if (percorso.endsWith('/modifica')) return 'Modifica stazione'
  if (percorso.endsWith('/attiva')) return 'Attiva stazione'
  if (percorso.startsWith('/stazione')) return 'Dettaglio stazione'
  return 'BIOSYNQ'
}

// le props: utente è chi è entrato (ci servono le iniziali), apriMenu è la funzione di App che apre la barra laterale
function BarraAlta({ utente, apriMenu }) {
  // useLocation dà l'indirizzo di adesso, e quando si cambia pagina il componente si ridisegna da solo
  const { pathname } = useLocation()

  // l'orologio: ogni 30 secondi mettiamo nello stato l'ora di adesso e React ridisegna la barra.
  // con useState(() => new Date()) la data iniziale si calcola una volta sola, non a ogni ridisegno.
  // clearInterval nella pulizia ferma il timer se la barra sparisce
  const [adesso, setAdesso] = useState(() => new Date())
  useEffect(() => {
    const timer = setInterval(() => setAdesso(new Date()), 30000)
    return () => clearInterval(timer)
  }, [])

  // tipo "domenica 20 dicembre" e "13:50", sempre in ora italiana anche se il computer ha un altro fuso
  const data = adesso.toLocaleDateString('it-IT', {
    timeZone: 'Europe/Rome', weekday: 'long', day: 'numeric', month: 'long',
  })
  const ora = adesso.toLocaleTimeString('it-IT', {
    timeZone: 'Europe/Rome', hour: '2-digit', minute: '2-digit',
  })

  return (
    <header className="barra-alta">
      {/* le tre lineette si vedono solo sul telefono (BarraAlta.css). aria-label è il nome del bottone per chi usa un lettore di schermo */}
      <button type="button" className="barra-alta-menu" aria-label="Apri il menu" onClick={apriMenu}>
        <IconaMenu />
      </button>
      <span className="barra-alta-logo-mobile"><SimboloLogo dimensione={30} /></span>

      {/* solo il nome della pagina, abbiamo tolto "Piattaforma /" perché non si cliccava e non diceva niente */}
      <div className="barra-alta-sezione">
        <strong>{sezioneDi(pathname)}</strong>
      </div>

      <div className="barra-alta-destra">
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
