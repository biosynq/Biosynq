// Strumenti di React
import { useEffect, useState } from 'react'
// Strumenti di React Router
import { BrowserRouter, Routes, Route } from 'react-router'

import { chiSonoIo } from './api.js'
import Menu from './components/Menu.jsx'

// Le pagine dell'app
import Home from './pages/Home.jsx'
import Stazione from './pages/Stazione.jsx'
import Login from './pages/Login.jsx'
import Registrazione from './pages/Registrazione.jsx'
import Conferma from './pages/Conferma.jsx'
import PasswordDimenticata from './pages/PasswordDimenticata.jsx'
import NuovaPassword from './pages/NuovaPassword.jsx'
import Profilo from './pages/Profilo.jsx'
import Campi from './pages/Campi.jsx'
import ModificaStazione from './pages/ModificaStazione.jsx'
import AggiungiStazione from './pages/AggiungiStazione.jsx'
import Mappa from './pages/Mappa.jsx'
import NonTrovata from './pages/NonTrovata.jsx'

// App = fa da centralino e sceglie quale pagina mostrare
function App() {
  // Chi è entrato. Tre valori possibili:
  //   undefined = non lo sappiamo ancora (aspettiamo la risposta del backend)
  //   null      = nessuno è entrato
  //   oggetto   = il profilo dell'utente ({ idUtente, nomeUtente, email, ... })
  // Sta qui in App perché serve a più parti: al Menu (per i link) e a Login/Registrazione (per avvisare).
  const [utente, setUtente] = useState(undefined)

  // All'apertura del sito chiediamo al backend "chi sono io?" (GET /api/v1/auth/me).
  // Il JavaScript non può leggere il cookie (è HttpOnly): solo il backend sa se è valido.
  // [] = una volta sola, quando App compare.
  useEffect(() => {
    async function controlla() {
      try {
        setUtente(await chiSonoIo())   // 200 → c'è qualcuno
      } catch {
        setUtente(null)                // 401 (o server spento) → nessuno
      }
    }
    controlla()
  }, [])

  return (
    // BrowserRouter tiene d'occhio l'indirizzo nella barra del browser
    <BrowserRouter>
      <main>
        {/* Parte fissa: si vede in TUTTE le pagine.
            <header> = tag HTML per la testata del sito (come <nav> e <footer>, da solo non fa nulla:
            l'aspetto di barra glielo dà la classe "testata" in index.css). */}
        <header className="testata">
          <h1>BIOSYNQ</h1>
          <Menu utente={utente} setUtente={setUtente} />
        </header>

        {/* Parte che cambia: Routes mostra solo la Route che corrisponde all'indirizzo */}
        <Routes>
          <Route path="/" element={<Home />} />
          {/* :id = parte variabile dell'indirizzo (/stazione/1, /stazione/2, ...) */}
          {/* Stazione riceve utente per sapere il piano: il grafico a 30 giorni è solo per il Pro */}
          <Route path="/stazione/:id" element={<Stazione utente={utente} />} />
          <Route path="/stazione/:id/modifica" element={<ModificaStazione />} />
          {/* Stessa pagina della modifica, ma per ATTIVARE una stazione in attesa (ultimo passo di "Aggiungi stazione") */}
          <Route path="/stazione/:id/attiva" element={<ModificaStazione attivazione />} />
          <Route path="/aggiungi-stazione" element={<AggiungiStazione utente={utente} />} />
          {/* Login riceve setUtente per avvisare App quando qualcuno entra (la Registrazione non fa più entrare: prima la conferma) */}
          <Route path="/login" element={<Login setUtente={setUtente} />} />
          <Route path="/registrazione" element={<Registrazione />} />
          {/* Pagina aperta dal link dell'email: /conferma?codice=... */}
          <Route path="/conferma" element={<Conferma />} />
          {/* Password dimenticata: la richiesta del link, poi la pagina aperta dal link (/nuova-password?codice=...) */}
          <Route path="/password-dimenticata" element={<PasswordDimenticata />} />
          <Route path="/nuova-password" element={<NuovaPassword />} />
          {/* Profilo riceve anche utente: lo mostra senza richiederlo al backend */}
          <Route path="/profilo" element={<Profilo utente={utente} setUtente={setUtente} />} />
          <Route path="/campi" element={<Campi />} />
          <Route path="/mappa" element={<Mappa />} />
          {/* * = "qualsiasi altro indirizzo": vale solo se nessuna Route sopra corrisponde (pagina 404) */}
          <Route path="*" element={<NonTrovata />} />
        </Routes>

        <footer>
          <p>Progetto BIOSYNQ - Politecnico di Bari</p>
        </footer>
      </main>
    </BrowserRouter>
  )
}

export default App
