// Menu in alto, uguale in tutte le pagine. Cambia a seconda di chi è entrato:
//   nessuno  →  (niente)
//   utente "Mario"   →  Home | Mappa | Campi | Profilo | Ciao, Mario | Esci
// Sul TELEFONO i link stanno in una barra laterale che si apre con il bottone ≡ (deciso il 9/12);
// sul computer resta tutto nella barra in alto. Chi decide cosa si vede dove è Menu.css.
// Non chiede niente al backend: riceve da App chi è entrato (prop utente).
import { useState } from 'react'
import { Link, useNavigate } from 'react-router'
import { logout } from '../api.js'
import './Menu.css'

// utente    = il profilo di chi è entrato (null = nessuno, undefined = non lo sappiamo ancora)
// setUtente = la funzione di App per cambiarlo (serve all'uscita)
function Menu({ utente, setUtente }) {
  // Qui useNavigate funziona perché Menu sta DENTRO <BrowserRouter> (vedi App.jsx).
  const vaiA = useNavigate()

  // La barra laterale del telefono è aperta? All'inizio no.
  const [aperto, setAperto] = useState(false)

  // Chiude la barra laterale: la usano lo sfondo scuro e ogni link.
  function chiudi() {
    setAperto(false)
  }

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
      {/* Bottone ≡ per aprire la barra laterale (si vede SOLO sul telefono, vedi Menu.css).
          Le tre lineette sono tre <span> vuoti disegnati dal CSS (niente emoji).
          aria-label = il nome del bottone per i lettori di schermo, visto che non ha testo. */}
      <button type="button" className="menu-apri" aria-label="Apri il menu" onClick={() => setAperto(true)}>
        <span />
        <span />
        <span />
      </button>

      {/* Sfondo scuro dietro la barra laterale: c'è solo quando è aperta.
          Toccarlo chiude la barra (come toccare "fuori" in un'app). */}
      {aperto && <div className="menu-sfondo" onClick={chiudi} />}

      {/* I link. Sul computer stanno in fila nella barra in alto; sul telefono questo stesso
          contenitore diventa la barra laterale. La classe "aperto" la fa entrare nello schermo. */}
      <div className={aperto ? 'menu-laterale aperto' : 'menu-laterale'}>
        {/* Saluto in cima alla barra laterale: si vede SOLO sul telefono */}
        <span className="menu-saluto-laterale">Ciao, {utente.nomeUtente}</span>
        {/* onClick={chiudi}: dopo aver scelto una pagina la barra laterale si richiude */}
        <Link to="/" onClick={chiudi}>Home</Link>
        <Link to="/mappa" onClick={chiudi}>Mappa</Link>
        <Link to="/campi" onClick={chiudi}>Campi</Link>
        <Link to="/profilo" onClick={chiudi}>Profilo</Link>
      </div>

      {/* Saluto nella barra in alto: si vede SOLO sul computer.
          <span> = contenitore "neutro" per un pezzo di testo */}
      <span className="menu-saluto">Ciao, {utente.nomeUtente}</span>
      {/* type="button": è un bottone normale, non l'invio di un modulo */}
      <button type="button" className="menu-esci" onClick={esci}>Esci</button>
    </nav>
  )
}

export default Menu
