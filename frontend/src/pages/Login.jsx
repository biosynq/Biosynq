// Pagina di accesso (POST /api/v1/auth/login), nella cornice pubblica.
// 403 = password giusta ma email non ancora confermata: compare "Rimanda l'email".
import { useState } from 'react'
import { Link, useNavigate } from 'react-router'
import { login } from '../api.js'
import CornicePubblica from '../components/CornicePubblica.jsx'
import RimandaEmail from '../components/RimandaEmail.jsx'
import Logo from '../components/Logo.jsx'
import { IconaAllarme, IconaScudo } from '../components/Icone.jsx'

// setUtente arriva da App: serve ad avvisarla che qualcuno è entrato (così mostra il sito al posto del login)
function Login({ setUtente }) {
  // Cosa ha scritto l'utente nelle due caselle, il messaggio di errore ('' = nessuno)
  // e inInvio: true mentre aspettiamo il backend, per spegnere il bottone ed evitare due login
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [errore, setErrore] = useState('')
  const [inInvio, setInInvio] = useState(false)
  // true se il backend ha risposto 403: fa comparire il bottone "Rimanda l'email" sotto il modulo
  const [nonConfermato, setNonConfermato] = useState(false)
  const vaiA = useNavigate()

  // Eseguita quando si preme "Accedi" o Invio dentro il modulo. async perché dentro aspettiamo il backend (await).
  async function invia(evento) {
    // Di base un <form> ricarica tutta la pagina quando viene inviato: preventDefault lo impedisce
    evento.preventDefault()
    setErrore('')
    setNonConfermato(false)
    setInInvio(true)
    try {
      // Se i dati sono giusti il browser riceve il cookie e il backend risponde con il profilo
      const profilo = await login(email, password)
      setUtente(profilo)   // App passa al guscio della piattaforma
      vaiA('/')
    } catch (e) {
      // 401 = email o password errati; 403 = password giusta ma email da confermare;
      // 429 = troppi tentativi; altro = es. server spento
      if (e.stato === 401) {
        setErrore('Email o password errati')
      } else if (e.stato === 403) {
        setErrore('Devi prima confermare la tua email: apri il link che ti abbiamo mandato.')
        setNonConfermato(true)
      } else if (e.stato === 429) {
        // 5 password sbagliate di fila su questo account: il backend lo blocca per 15 minuti
        setErrore('Troppi tentativi sbagliati: riprova tra 15 minuti, oppure usa "Password dimenticata?".')
      } else {
        setErrore(e.message)
      }
    } finally {
      // finally = eseguito SEMPRE, sia se va bene sia se va male: riaccende il bottone
      setInInvio(false)
    }
  }

  return (
    // Tutto quello che sta qui dentro è il "children" della cornice: il modulo, a destra dello schermo
    <CornicePubblica>
      <div className="pubblica-logo-mobile"><Logo /></div>
      <h2>Bentornato</h2>
      <p className="sottotitolo">Accedi per monitorare le tue stazioni e i tuoi campi.</p>

      <form onSubmit={invia} className="modulo-login">
        {/* htmlFor collega la scritta alla casella con lo stesso id.
            "Input controllato": la casella mostra SEMPRE il valore dello stato, e a ogni tasto onChange lo aggiorna. */}
        <div className="campo-modulo">
          <label htmlFor="email">Email aziendale</label>
          <input id="email" type="email" autoComplete="email" required placeholder="nome@azienda.it"
                 value={email} onChange={(e) => setEmail(e.target.value)} />
        </div>

        <div className="campo-modulo">
          <div className="etichetta-riga">
            <label htmlFor="password">Password</label>
            <Link to="/password-dimenticata" className="link-piccolo">Password dimenticata?</Link>
          </div>
          <input id="password" type="password" autoComplete="current-password" required placeholder="••••••••"
                 value={password} onChange={(e) => setPassword(e.target.value)} />
        </div>

        {/* && = mostra il messaggio SOLO se errore non è vuoto */}
        {errore && <p className="messaggio-errore"><IconaAllarme dimensione={18} /> {errore}</p>}

        <button type="submit" disabled={inInvio}>
          {inInvio ? 'Accesso in corso…' : 'Accedi alla piattaforma'}
        </button>
      </form>

      {/* Fuori dal modulo del login: RimandaEmail ha il SUO <form> (un form dentro un form non è permesso) */}
      {nonConfermato && <RimandaEmail email={email} />}

      <p className="pubblica-cambio">
        Non hai un account? <Link to="/registrazione">Crea un account</Link>
      </p>
      <p className="pubblica-sicuro"><IconaScudo dimensione={14} /> Connessione protetta · sessione su cookie sicuro</p>
    </CornicePubblica>
  )
}

export default Login

