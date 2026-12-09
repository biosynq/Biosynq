// Menu in alto, uguale in tutte le pagine. Cambia a seconda di chi è entrato:
//   nessuno  →  Accedi | Registrati
//   Mario    →  Home | Mappa | Campi | Profilo | Ciao, Mario | Esci
// Non chiede niente al backend: riceve da App chi è entrato (prop utente).
import { Link, useNavigate } from 'react-router'
import { logout } from '../api.js'
import './Menu.css'

// utente    = il profilo di chi è entrato (null = nessuno, undefined = non lo sappiamo ancora)
// setUtente = la funzione di App per cambiarlo (serve all'uscita)
function Menu({ utente, setUtente }) {
  // Qui useNavigate funziona perché Menu sta DENTRO <BrowserRouter> (vedi App.jsx).
  const vaiA = useNavigate()

  async function esci() {
    try {
      // Il backend butta la sessione: il cookie non vale più.
      await logout()
    } catch {
      // Server spento o internet assente: la sessione sul server non la possiamo cancellare,
      // ma l'utente vuole uscire lo stesso. Senza questo catch l'errore finirebbe "non gestito"
      // nella console del browser (il finally sotto non lo ferma, lo lascia passare).
    } finally {
      // In ogni caso (anche con il server spento) il sito dimentica l'utente e va al login.
      setUtente(null)
      vaiA('/login')
    }
  }

  // Finché App non ha ricevuto la risposta di "chi sono io?" non mostriamo nessun link:
  // altrimenti per un attimo comparirebbe "Accedi" anche a chi è già entrato.
  if (utente === undefined) {
    return <nav className="menu" />
  }

  // Nessuno è entrato.
  if (utente === null) {
    return (
      <nav className="menu">
        <Link to="/login">Accedi</Link>
        <Link to="/registrazione">Registrati</Link>
      </nav>
    )
  }

  // Qualcuno è entrato: utente è il ProfiloDto del backend (idUtente, nomeUtente, email...).
  return (
    <nav className="menu">
      <Link to="/">Home</Link>
      <Link to="/mappa">Mappa</Link>
      <Link to="/campi">Campi</Link>
      <Link to="/profilo">Profilo</Link>
      {/* Il saluto è solo testo (non cliccabile): <span> = contenitore "neutro" per un pezzo di testo */}
      <span className="menu-saluto">Ciao, {utente.nomeUtente}</span>
      {/* type="button": è un bottone normale, non l'invio di un modulo */}
      <button type="button" onClick={esci}>Esci</button>
    </nav>
  )
}

export default Menu
