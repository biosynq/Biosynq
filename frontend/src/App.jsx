// App = il centralino: decide quale "guscio" mostrare e quale pagina metterci dentro.
//   - utente ancora sconosciuto → schermata d'avvio con il logo
//   - nessuno entrato           → solo Accedi / Registrati (a tutto schermo, senza menu)
//   - utente entrato            → guscio della piattaforma: barra laterale + barra in alto + pagina
import { useEffect, useState } from 'react'
import { BrowserRouter, Routes, Route, Navigate, useNavigate } from 'react-router'

import { chiSonoIo } from './api.js'
import Menu from './components/Menu.jsx'
import BarraAlta from './components/BarraAlta.jsx'
import { SimboloLogo } from './components/Logo.jsx'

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
    chiSonoIo().then(
      () => { if (!annullata) vaiA('/', { replace: true }) },   // sessione valida: alla Home
      () => { if (!annullata) setUtente(null) },               // sessione scaduta: al vero login
    )
    return () => {
      annullata = true
    }
  }, [setUtente, vaiA])
  return <div className="caricamento-pagina">Verifica della sessione…</div>
}

function App() {
  // undefined = non lo sappiamo ancora, null = nessuno, oggetto = profilo dell'utente
  const [utente, setUtente] = useState(undefined)

  // Barra laterale aperta sul telefono
  const [menuAperto, setMenuAperto] = useState(false)

  useEffect(() => {
    async function controlla() {
      try {
        setUtente(await chiSonoIo())
      } catch {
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
  // stanno in un primo livello di rotte, PRIMA di scegliere il guscio.
  const resto = utente === null ? (
    // 2) Nessuno è entrato: solo le pagine di accesso, tutto il resto porta al login
    <Routes>
      <Route path="/login" element={<Login setUtente={setUtente} />} />
      {/* La registrazione non fa più entrare: prima va confermata l'email */}
      <Route path="/registrazione" element={<Registrazione />} />
      <Route path="/password-dimenticata" element={<PasswordDimenticata />} />
      <Route path="*" element={<Navigate to="/login" replace />} />
    </Routes>
  ) : guscio()

  return (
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
          <Menu utente={utente} setUtente={setUtente} aperto={menuAperto} setAperto={setMenuAperto} />

          <div className="shell-contenuto">
            <BarraAlta utente={utente} apriMenu={() => setMenuAperto(true)} />

            <main className="area-pagina">
              <Routes>
                <Route path="/" element={<Home utente={utente} />} />
                {/* Stazione riceve utente per sapere il piano: il grafico a 30 giorni è solo per il Pro */}
                <Route path="/stazione/:id" element={<Stazione utente={utente} />} />
                <Route path="/stazione/:id/modifica" element={<ModificaStazione />} />
                <Route path="/stazione/:id/attiva" element={<ModificaStazione attivazione />} />
                <Route path="/aggiungi-stazione" element={<AggiungiStazione utente={utente} />} />
                <Route path="/profilo" element={<Profilo utente={utente} setUtente={setUtente} />} />
                <Route path="/campi" element={<Campi />} />
                <Route path="/mappa" element={<Mappa />} />
                {/* Una pagina che riceve 401 (sessione scaduta) manda a /login: qui dimentichiamo
                    l'utente, così App mostra il vero modulo di accesso invece di un giro infinito */}
                <Route path="/login" element={<Dimentica setUtente={setUtente} />} />
                <Route path="/registrazione" element={<Navigate to="/" replace />} />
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
