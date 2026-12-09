// Pagina di registrazione: modulo con nome, email e password.
// È costruita come Login.jsx; la differenza è che quando l'utente preme "Registrati"
// partono DUE richieste una dopo l'altra:
//   1) registrazione() → il backend crea l'utente (ma non lo fa entrare);
//   2) login() con la stessa email e password → il browser riceve il cookie.
// Così per l'utente è un solo clic e finisce direttamente nella Home.
import { useState } from 'react'
import { Link, useNavigate } from 'react-router'
import { registrazione, login } from '../api.js'

// setUtente arriva da App: serve ad avvisarla che qualcuno è entrato (così il menu cambia).
function Registrazione({ setUtente }) {
  // Cosa ha scritto l'utente nelle tre caselle.
  const [nome, setNome] = useState('')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')

  const [errore, setErrore] = useState('')
  const [inInvio, setInInvio] = useState(false)

  const vaiA = useNavigate()

  async function invia(evento) {
    evento.preventDefault()

    setErrore('')
    setInInvio(true)
    try {
      // Il primo await aspetta che l'utente sia creato; solo dopo parte il login.
      // Se la registrazione fallisce si salta direttamente al catch e il login non parte.
      await registrazione(nome, email, password)
      const profilo = await login(email, password)
      setUtente(profilo)
      vaiA('/')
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
