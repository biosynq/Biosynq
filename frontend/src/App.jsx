// App = il centralino: decide quale "guscio" mostrare e quale pagina metterci dentro.
//   - utente ancora sconosciuto → schermata d'avvio con il logo
//   - nessuno entrato           → solo Accedi / Registrati (a tutto schermo, senza menu)
//   - utente entrato            → guscio della piattaforma: barra laterale + barra in alto + pagina
import { useEffect, useState } from 'react'
// BrowserRouter tiene d'occhio l'indirizzo nella barra del browser, Routes e Route dicono quale pagina far vedere
// per ogni indirizzo. Navigate vuol dire "appena ti disegno, manda a un'altra pagina", useNavigate fa lo stesso ma da codice
import { BrowserRouter, Routes, Route, Navigate, useNavigate } from 'react-router'

import { chiSonoIo } from './api.js'
import Menu from './components/Menu.jsx'
import BarraAlta from './components/BarraAlta.jsx'
import { SimboloLogo } from './components/Logo.jsx'

// le pagine del sito
import Home from './pages/Home.jsx'
import Stazione from './pages/Stazione.jsx'
import Login from './pages/Login.jsx'
import Registrazione from './pages/Registrazione.jsx'
import Profilo from './pages/Profilo.jsx'
import Campi from './pages/Campi.jsx'
import ModificaStazione from './pages/ModificaStazione.jsx'
import AggiungiStazione from './pages/AggiungiStazione.jsx'
import Mappa from './pages/Mappa.jsx'
import NonTrovata from './pages/NonTrovata.jsx'
import Conferma from './pages/Conferma.jsx'
import PasswordDimenticata from './pages/PasswordDimenticata.jsx'
import NuovaPassword from './pages/NuovaPassword.jsx'
import PianiAcquisti from './pages/PianiAcquisti.jsx'
import ContattaVendite from './pages/ContattaVendite.jsx'

// Componente "di servizio" montato su /login quando l'utente RISULTA entrato.
// Ci si arriva in due casi:
//   1) una pagina ha ricevuto 401 (sessione scaduta) e ha mandato a /login → va dimenticato l'utente;
//   2) il login è appena riuscito: App mostra già il guscio ma l'indirizzo è ancora /login per un attimo
//      (il cambio di pagina arriva subito dopo) → NON va dimenticato, altrimenti si torna al modulo.
// Per distinguerli chiediamo al backend se la sessione è valida (GET /api/v1/auth/me).
function Dimentica({ setUtente }) {
  const vaiA = useNavigate()
  useEffect(() => {
    let annullata = false   // se nel frattempo si è già cambiata pagina, la risposta va ignorata
    // .then(seVaBene, seVaMale): la prima funzione parte se la richiesta va bene, la seconda se fallisce.
    // è un altro modo di scrivere try / await / catch.
    // con replace: true la pagina /login non resta nella cronologia, quindi col tasto indietro non ci si torna
    chiSonoIo().then(
      () => { if (!annullata) vaiA('/', { replace: true }) },   // sessione valida: alla Home
      () => { if (!annullata) setUtente(null) },               // sessione scaduta: al vero login
    )
    // la pulizia, React la chiama quando questo componente sparisce dallo schermo
    return () => {
      annullata = true
    }
  }, [setUtente, vaiA])
  // quello che si vede per un attimo mentre aspettiamo la risposta del backend
  return <div className="caricamento-pagina">Verifica della sessione…</div>
}

function App() {
  // Chi è entrato. Può valere tre cose: undefined se ancora non lo sappiamo (aspettiamo il backend),
  // null se non è entrato nessuno, oppure il profilo dell'utente ({ idUtente, nomeUtente, email, piano, ... }).
  // Lo teniamo qui in App perché serve a tante parti: al menu, alla barra in alto e a molte pagine
  const [utente, setUtente] = useState(undefined)

  // la barra laterale è aperta? conta solo sul telefono, sul computer si vede sempre.
  // sta in App perché la apre un componente (BarraAlta) e la disegna un altro (Menu)
  const [menuAperto, setMenuAperto] = useState(false)

  // quando si apre il sito chiediamo al backend "chi sono io?" (GET /api/v1/auth/me).
  // il JavaScript non può leggere il cookie del login (è HttpOnly), quindi solo il backend sa se è ancora valido.
  // con [] in fondo l'effetto parte una volta sola, quando App compare
  useEffect(() => {
    async function controlla() {
      try {
        // se risponde 200 il cookie è valido e c'è qualcuno
        setUtente(await chiSonoIo())
      } catch {
        // con 401 (o col server spento) non c'è nessuno
        setUtente(null)
      }
    }
    controlla()
  }, [])

  // 1) Aspettiamo il backend: logo che "respira"
  if (utente === undefined) {
    return (
      <div className="avvio">
        <SimboloLogo dimensione={56} />
        Connessione alla piattaforma…
      </div>
    )
  }

  // Le pagine aperte dai link delle email valgono per tutti, entrati o no:
  // stanno in un primo livello di rotte (nel return qui sotto), prima di scegliere il guscio.
  // resto è cosa far vedere per tutti gli altri indirizzi, e dipende da chi è entrato (col ? :)
  const resto = utente === null ? (
    // 2) Nessuno è entrato: solo le pagine di accesso, tutto il resto porta al login
    <Routes>
      <Route path="/login" element={<Login setUtente={setUtente} />} />
      {/* La registrazione non fa più entrare: prima va confermata l'email */}
      <Route path="/registrazione" element={<Registrazione />} />
      <Route path="/password-dimenticata" element={<PasswordDimenticata />} />
      {/* * vuol dire "qualsiasi altro indirizzo": chi non è entrato e scrive /campi finisce al login */}
      <Route path="*" element={<Navigate to="/login" replace />} />
    </Routes>
  ) : guscio()

  return (
    // il primo livello: i due link delle email, e poi tutto il resto
    <BrowserRouter>
      <Routes>
        {/* Link dell'email di conferma: /conferma?codice=... */}
        <Route path="/conferma" element={<Conferma />} />
        {/* Link dell'email di reset: /nuova-password?codice=... */}
        <Route path="/nuova-password" element={<NuovaPassword />} />
        <Route path="*" element={resto} />
      </Routes>
    </BrowserRouter>
  )

  // 3) Guscio della piattaforma (funzione interna: usa utente, menuAperto... di App)
  function guscio() {
    return (
        <div className="shell">
          {/* la barra laterale: riceve chi è entrato (per il nome e per "Esci") e se è aperta sul telefono */}
          <Menu utente={utente} setUtente={setUtente} aperto={menuAperto} setAperto={setMenuAperto} />

          <div className="shell-contenuto">
            {/* il bottone del menu sta nella barra in alto, e premendolo menuAperto diventa true */}
            <BarraAlta utente={utente} apriMenu={() => setMenuAperto(true)} />

            {/* la parte che cambia: Routes fa vedere solo la pagina che corrisponde all'indirizzo */}
            <main className="area-pagina">
              <Routes>
                <Route path="/" element={<Home utente={utente} />} />
                {/* :id è la parte che cambia nell'indirizzo (/stazione/1, /stazione/2...), la pagina la legge con useParams */}
                {/* a Stazione passiamo utente per sapere il piano, perché il grafico a 30 giorni è solo per il Pro */}
                <Route path="/stazione/:id" element={<Stazione utente={utente} />} />
                <Route path="/stazione/:id/modifica" element={<ModificaStazione />} />
                {/* la stessa pagina della modifica, ma per attivare una stazione in attesa (l'ultimo passo di "Aggiungi stazione") */}
                <Route path="/stazione/:id/attiva" element={<ModificaStazione attivazione />} />
                <Route path="/aggiungi-stazione" element={<AggiungiStazione utente={utente} />} />
                {/* a Profilo passiamo anche setUtente, così dopo "Genera nuova chiave" aggiorna il profilo in App */}
                <Route path="/profilo" element={<Profilo utente={utente} setUtente={setUtente} />} />
                <Route path="/campi" element={<Campi />} />
                <Route path="/mappa" element={<Mappa />} />
                {/* i piani Free e Pro e l'acquisto di una stazione, per ora si passa dal team vendite (/contatta?tipo=...) */}
                <Route path="/piani" element={<PianiAcquisti utente={utente} />} />
                <Route path="/contatta" element={<ContattaVendite utente={utente} />} />
                {/* Una pagina che riceve 401 (sessione scaduta) manda a /login: qui dimentichiamo
                    l'utente, così App mostra il vero modulo di accesso invece di un giro infinito */}
                <Route path="/login" element={<Dimentica setUtente={setUtente} />} />
                {/* chi è già entrato non ha bisogno di registrarsi, lo rimandiamo alla Home */}
                <Route path="/registrazione" element={<Navigate to="/" replace />} />
                {/* se nessuna Route sopra corrisponde, pagina 404 */}
                <Route path="*" element={<NonTrovata />} />
              </Routes>
            </main>

            <footer className="piede">
              <span>© {new Date().getFullYear()} BIOSYNQ · Smart Agriculture Platform</span>
              <span>Progetto BIOSYNQ — Politecnico di Bari</span>
            </footer>
          </div>
        </div>
    )
  }
}

export default App
