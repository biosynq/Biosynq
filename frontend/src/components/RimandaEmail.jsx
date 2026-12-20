// Bottone "Rimanda l'email" con il link di conferma. Usato in 3 posti:
// dopo la registrazione, nel Login (account non confermato) e nella pagina /conferma (link scaduto).
// email = l'indirizzo a cui rimandare. Se non lo conosciamo (pagina /conferma), mostra una casella per scriverlo.
import { useState } from 'react'
import { rimandaConferma } from '../api.js'
import { IconaAllarme } from './Icone.jsx'

function RimandaEmail({ email }) {
  // Se la pagina ci passa l'email usiamo quella; altrimenti la scrive l'utente nella casella.
  const [emailScritta, setEmailScritta] = useState('')
  const destinatario = email ?? emailScritta

  // 'pronto' → 'invio' → 'inviata' oppure 'errore'. Una sola variabile al posto di tre true/false.
  const [stato, setStato] = useState('pronto')

  async function rimanda(evento) {
    evento.preventDefault()
    setStato('invio')
    try {
      await rimandaConferma(destinatario)
      setStato('inviata')
    } catch {
      setStato('errore')   // 503 (Brevo non risponde) o server spento
    }
  }

  // Dopo l'invio il bottone sparisce: niente raffiche di email (il piano Free di Brevo ne ha 300 al giorno).
  if (stato === 'inviata') {
    return <p className="messaggio-ok">Email inviata: controlla la casella (anche lo spam).</p>
  }

  return (
    // È un <form> anche se a volte c'è solo il bottone: così Invio nella casella funziona.
    <form onSubmit={rimanda} className="modulo-login">
      {/* La casella compare solo se la pagina non ci ha passato l'email (email == null) */}
      {email == null && (
        <>
          <label htmlFor="email-rimanda">La tua email</label>
          <input
            id="email-rimanda"
            type="email"
            autoComplete="email"
            required
            value={emailScritta}
            onChange={(e) => setEmailScritta(e.target.value)}
          />
        </>
      )}
      {stato === 'errore' && (
        <p className="messaggio-errore"><IconaAllarme dimensione={18} /> Email non inviata, riprova tra qualche minuto.</p>
      )}
      <button type="submit" disabled={stato === 'invio'}>
        {stato === 'invio' ? 'Invio in corso…' : "Rimanda l'email"}
      </button>
    </form>
  )
}

export default RimandaEmail
