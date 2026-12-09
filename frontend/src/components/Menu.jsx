// Menu in alto, uguale in tutte le pagine. Cambia a seconda di chi è entrato:
//   nessuno  →  (niente)
//   utente "Mario"   →  Home | Mappa | Campi | Profilo | Ciao, Mario | Esci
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

  // Menu vuoto in due casi (!utente vale per tutti e due):
  //   undefined = App sta ancora chiedendo "chi sono io?" al backend;
  //   null      = nessuno è entrato. Niente "Accedi | Registrati" (deciso il 9/12): il login e la
  //               registrazione hanno già il link l'uno verso l'altro, e ogni altra pagina manda al login da sola.
  if (!utente) {
    return <nav className="menu" />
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
