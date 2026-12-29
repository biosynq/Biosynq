// Pagina di registrazione. Dopo "Crea account" l'utente NON entra: l'account va prima confermato
// con il link mandato per email. La pagina cambia faccia e mostra "Controlla la tua email".
import { useState } from 'react'
import { Link } from 'react-router'
import { registrazione } from '../api.js'
import RimandaEmail from '../components/RimandaEmail.jsx'
import CornicePubblica from '../components/CornicePubblica.jsx'
import Logo from '../components/Logo.jsx'
import { IconaAllarme, IconaOk } from '../components/Icone.jsx'

// La forza della password, è solo un aiuto da vedere (la regola vera resta "almeno 8 caratteri").
// Un punto per ogni regola rispettata: 8 caratteri, 12 caratteri, maiuscole e minuscole, numeri e simboli.
// /[A-Z]/.test(password) chiede "c'è almeno una maiuscola?", \d è una cifra, [^A-Za-z0-9] è qualcosa che non è né lettera né cifra
function forza(password) {
  let punti = 0
  if (password.length >= 8) punti++
  if (password.length >= 12) punti++
  if (/[A-Z]/.test(password) && /[a-z]/.test(password)) punti++
  if (/\d/.test(password) && /[^A-Za-z0-9]/.test(password)) punti++
  return punti   // 0..4
}
// la scritta per ogni punteggio, da testiForza[0] che è 'Troppo corta' a testiForza[4] che è 'Ottima'
const testiForza = ['Troppo corta', 'Sufficiente', 'Buona', 'Forte', 'Ottima']

function Registrazione() {
  // quello che ha scritto l'utente nelle tre caselle
  const [nome, setNome] = useState('')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [errore, setErrore] = useState('')
  const [inInvio, setInInvio] = useState(false)
  // true dopo una registrazione riuscita: al posto del modulo compare "Controlla la tua email"
  const [registrato, setRegistrato] = useState(false)

  async function invia(evento) {
    // il modulo non deve ricaricare la pagina, come nel Login
    evento.preventDefault()
    setErrore('')
    setInInvio(true)
    try {
      await registrazione(nome, email, password)
      setRegistrato(true)   // il backend ha già mandato l'email con il link
    } catch (e) {
      // 409 se l'email è già usata, 400 se i dati non vanno bene (succede poco, i campi li controlla già il browser)
      if (e.stato === 409) setErrore('Esiste già un account con questa email')
      else if (e.stato === 400) setErrore('Dati non validi: controlla email e password (almeno 8 caratteri)')
      else setErrore(e.message)
    } finally {
      setInInvio(false)
    }
  }

  // si ricalcola a ogni lettera, perché a ogni lettera la pagina si ridisegna
  const punti = forza(password)
  // Seconda faccia della pagina, dopo la registrazione
  if (registrato) {
    return (
      <CornicePubblica>
        <div className="pubblica-logo-mobile"><Logo /></div>
        <div className="esito-icona"><IconaOk dimensione={28} /></div>
        <h2>Controlla la tua email</h2>
        <p className="sottotitolo">
          Ti abbiamo mandato un link a <strong>{email}</strong>. Aprilo per attivare l'account:
          vale 24 ore. Non lo trovi? Guarda anche nello spam.
        </p>
        <RimandaEmail email={email} />
        <p className="pubblica-cambio">
          Hai già confermato? <Link to="/login">Accedi</Link>
        </p>
      </CornicePubblica>
    )
  }


  return (
    <CornicePubblica>
      <div className="pubblica-logo-mobile"><Logo /></div>
      <h2>Crea il tuo account</h2>
      <p className="sottotitolo">Inizia a collegare le stazioni della tua azienda in pochi minuti.</p>

      <form onSubmit={invia} className="modulo-login">
        <div className="campo-modulo">
          <label htmlFor="nome">Nome e cognome</label>
          <input id="nome" type="text" autoComplete="name" required maxLength={50} placeholder="Mario Rossi"
                 value={nome} onChange={(e) => setNome(e.target.value)} />
        </div>

        <div className="campo-modulo">
          <label htmlFor="email">Email aziendale</label>
          <input id="email" type="email" autoComplete="email" required placeholder="nome@azienda.it"
                 value={email} onChange={(e) => setEmail(e.target.value)} />
        </div>

        {/* gli stessi limiti del backend (da 8 a 72 caratteri), il browser blocca l'invio e avvisa da solo.
            con autoComplete="new-password" il browser capisce che è una password nuova e può proporne una robusta */}
        <div className="campo-modulo">
          <label htmlFor="password">Password</label>
          <input id="password" type="password" autoComplete="new-password" required minLength={8} maxLength={72}
                 placeholder="Almeno 8 caratteri" value={password} onChange={(e) => setPassword(e.target.value)} />
          {/* l'indicatore compare solo dopo la prima lettera, e si colora una barretta per ogni punto */}
          {password && (
            <div className={`forza forza-${punti}`}>
              <span className="forza-barre">{[1, 2, 3, 4].map((n) => <span key={n} className={n <= punti ? 'piena' : ''} />)}</span>
              <span>{testiForza[punti]}</span>
            </div>
          )}
        </div>

        {errore && <p className="messaggio-errore"><IconaAllarme dimensione={18} /> {errore}</p>}

        <button type="submit" disabled={inInvio}>
          {inInvio ? 'Creazione in corso…' : 'Crea account'}
        </button>
      </form>

      <p className="pubblica-cambio">
        Hai già un account? <Link to="/login">Accedi</Link>
      </p>
    </CornicePubblica>
  )
}

export default Registrazione
