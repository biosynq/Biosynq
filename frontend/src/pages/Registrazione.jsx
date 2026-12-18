// Pagina di registrazione: modulo con nome, email e password.
// È costruita come Login.jsx. Dopo "Registrati" l'utente NON entra: l'account va prima confermato
// con il link mandato per email (18/12). La pagina cambia faccia e mostra "Controlla la tua email".
import { useState } from 'react'
import { Link } from 'react-router'
import { registrazione } from '../api.js'
import RimandaEmail from '../components/RimandaEmail.jsx'

function Registrazione() {
  // Cosa ha scritto l'utente nelle tre caselle.
  const [nome, setNome] = useState('')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')

  const [errore, setErrore] = useState('')
  const [inInvio, setInInvio] = useState(false)
  // true dopo una registrazione riuscita: la pagina mostra "Controlla la tua email" al posto del modulo.
  const [registrato, setRegistrato] = useState(false)

  async function invia(evento) {
    evento.preventDefault()

    setErrore('')
    setInInvio(true)
    try {
      await registrazione(nome, email, password)
      setRegistrato(true)   // il backend ha già mandato l'email con il link
    } catch (e) {
      if (e.stato === 409) {
        setErrore('Esiste già un account con questa email')
      } else if (e.stato === 400) {
        // Il browser controlla già i campi (required, minLength...): qui si arriva di rado.
        setErrore('Dati non validi: controlla email e password (almeno 8 caratteri)')
      } else {
        setErrore(e.message)
      }
    } finally {
      setInInvio(false)
    }
  }

  // Seconda faccia della pagina, dopo la registrazione.
  if (registrato) {
    return (
      <section className="pagina-accesso">
        <h2>Controlla la tua email</h2>
        <p>
          Ti abbiamo mandato un link a <strong>{email}</strong>. Aprilo per attivare l'account:
          vale 24 ore. Non lo trovi? Guarda anche nello spam.
        </p>
        <RimandaEmail email={email} />
        <p>
          Hai già confermato? <Link to="/login">Accedi</Link>
        </p>
      </section>
    )
  }

  return (
    // pagina-accesso = blocco al centro sul computer (regola in index.css, uguale per Login)
    <section className="pagina-accesso">
      <h2>Crea un account</h2>

      {/* Stessa classe del modulo di login: avranno lo stesso aspetto */}
      <form onSubmit={invia} className="modulo-login">
        <label htmlFor="nome">Nome</label>
        <input
          id="nome"
          type="text"
          autoComplete="name"
          required
          maxLength={50}          // stesso limite del backend (@Size max = 50)
          value={nome}
          onChange={(e) => setNome(e.target.value)}
        />

        <label htmlFor="email">Email</label>
        <input
          id="email"
          type="email"
          autoComplete="email"
          required
          value={email}
          onChange={(e) => setEmail(e.target.value)}
        />

        <label htmlFor="password">Password (almeno 8 caratteri)</label>
        <input
          id="password"
          type="password"
          // "new-password" = il browser capisce che è una password NUOVA e può proporne una robusta.
          autoComplete="new-password"
          required
          // Stessi limiti del backend (@Size min = 8, max = 72): il browser blocca l'invio
          // e mostra lui l'avviso, senza nemmeno chiamare il backend.
          minLength={8}
          maxLength={72}
          value={password}
          onChange={(e) => setPassword(e.target.value)}
        />

        {errore && <p className="messaggio-errore">{errore}</p>}

        <button type="submit" disabled={inInvio}>
          {inInvio ? 'Registrazione in corso…' : 'Registrati'}
        </button>
      </form>

      <p>
        Hai già un account? <Link to="/login">Accedi</Link>
      </p>
    </section>
  )
}

export default Registrazione
