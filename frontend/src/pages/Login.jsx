// Pagina di accesso: modulo con email e password.
// Quando l'utente preme "Accedi" chiama login() di api.js (POST /api/v1/auth/login):
// se va bene il browser riceve il cookie e si va alla Home, altrimenti compare un messaggio.
import { useEffect, useState } from 'react'
import { Link, useNavigate } from 'react-router'
import { login } from '../api.js'
import RimandaEmail from '../components/RimandaEmail.jsx'

// setUtente arriva da App: serve ad avvisarla che qualcuno è entrato (così il menu cambia).
function Login({ setUtente }) {
  // Cosa ha scritto l'utente nelle due caselle (all'inizio vuote).
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')

  // Messaggio di errore da mostrare sotto il modulo ('' = nessun errore).
  const [errore, setErrore] = useState('')

  // true mentre aspettiamo la risposta del backend: serve a disattivare il bottone
  // (così un doppio clic non manda due login).
  const [inInvio, setInInvio] = useState(false)

  // true se il backend ha risposto 403: password giusta, ma email non ancora confermata.
  // Fa comparire il bottone "Rimanda l'email" sotto il messaggio.
  const [nonConfermato, setNonConfermato] = useState(false)

  // useNavigate restituisce una funzione per cambiare pagina DA CODICE
  // (come un <Link>, ma senza che l'utente clicchi un link).
  const vaiA = useNavigate()

  // Chi arriva al login NON è entrato: dopo "Esci", dopo un 401 (sessione scaduta, es. server
  // riavviato) o perché non è mai entrato. Avvisiamo App, così il menu torna "Accedi | Registrati"
  // invece di mostrare ancora "Ciao, Mario". In useEffect perché non si può cambiare lo stato
  // di un ALTRO componente (App) mentre questo si sta disegnando.
  useEffect(() => {
    setUtente(null)
  }, [setUtente])

  // Eseguita quando si preme "Accedi" o Invio dentro il modulo.
  // async perché dentro aspettiamo (await) la risposta del backend.
  async function invia(evento) {
    // Di base un <form> ricarica tutta la pagina quando viene inviato (comportamento dell'HTML vecchio):
    // preventDefault() lo impedisce, perché in una SPA ci pensa React.
    evento.preventDefault()

    setErrore('')
    setNonConfermato(false)
    setInInvio(true)
    try {
      // Il backend risponde con il profilo (ProfiloDto): lo passiamo ad App.
      const profilo = await login(email, password)
      // Arrivati qui il login è andato bene e il browser ha già il cookie.
      setUtente(profilo)
      vaiA('/')
    } catch (e) {
      // 401 = email o password errati; per gli altri casi (server spento...) usiamo il messaggio dell'errore.
      if (e.stato === 401) {
        setErrore('Email o password errati')
      } else if (e.stato === 403) {
        setErrore('Devi prima confermare la tua email: apri il link che ti abbiamo mandato.')
        setNonConfermato(true)
      } else {
        setErrore(e.message)
      }
    } finally {
      // finally = eseguito SEMPRE, sia dopo il try sia dopo il catch (serve per riattivare il pulsante accedi).
      setInInvio(false)
    }
  }

  return (
    // pagina-accesso = blocco al centro sul computer (regola in index.css, uguale per Registrazione)
    <section className="pagina-accesso">
      <h2>Accedi</h2>

      {/* onSubmit = cosa fare quando il modulo viene inviato */}
      <form onSubmit={invia} className="modulo-login">
        {/* <label> = la scritta della casella; htmlFor la collega all'input con lo stesso id
            (cliccando la scritta si attiva la casella, e i lettori di schermo sanno cosa chiede). */}
        <label htmlFor="email">Email</label>
        <input
          id="email"
          type="email"            // il telefono mostra la tastiera con la @
          autoComplete="email"    // il browser può proporre l'email salvata
          required                // il browser non invia il modulo se è vuota
          // "Input controllato": la casella mostra SEMPRE il valore dello stato,
          // e a ogni tasto premuto onChange aggiorna lo stato con il nuovo testo.
          value={email}
          onChange={(e) => setEmail(e.target.value)}
        />

        <label htmlFor="password">Password</label>
        <input
          id="password"
          type="password"         // i caratteri compaiono come puntini
          autoComplete="current-password"
          required
          value={password}
          onChange={(e) => setPassword(e.target.value)}
        />

        {/* && = mostra il paragrafo SOLO se errore non è vuoto */}
        {errore && <p className="messaggio-errore">{errore}</p>}

        {/* type="submit" = premendolo si invia il modulo (e parte onSubmit) */}
        <button type="submit" disabled={inInvio}>
          {inInvio ? 'Accesso in corso…' : 'Accedi'}
        </button>
      </form>

      <p>
        <Link to="/password-dimenticata">Password dimenticata?</Link>
      </p>

      {/* Fuori dal modulo del login: RimandaEmail ha il SUO <form> (un form dentro un form non è permesso). */}
      {nonConfermato && <RimandaEmail email={email} />}

      <p>
        Non hai un account? <Link to="/registrazione">Registrati</Link>
      </p>
    </section>
  )
}

export default Login
