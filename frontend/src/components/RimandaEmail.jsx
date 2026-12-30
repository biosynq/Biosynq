// Il bottone "Rimanda l'email" per rimandare il link di conferma. Lo usiamo in 3 posti:
// dopo la registrazione, nel Login (quando l'account non è confermato) e nella pagina /conferma (link scaduto).
// La prop email è l'indirizzo a cui rimandarla. Se non lo sappiamo (nella pagina /conferma)
// facciamo vedere una casella dove scriverlo
import { useState } from 'react'
import { rimandaConferma } from '../api.js'
import { IconaAllarme } from './Icone.jsx'

function RimandaEmail({ email }) {
  // se la pagina ci ha passato l'email usiamo quella, sennò quella scritta nella casella.
  // ?? vuol dire "se quello a sinistra è null o undefined, usa quello a destra"
  const [emailScritta, setEmailScritta] = useState('')
  const destinatario = email ?? emailScritta

  // lo stato va da 'pronto' a 'invio' e poi a 'inviata' o 'errore'.
  // una variabile sola invece di tre true/false
  const [stato, setStato] = useState('pronto')

  async function rimanda(evento) {
    evento.preventDefault()   // sennò il form ricaricherebbe la pagina
    setStato('invio')
    try {
      await rimandaConferma(destinatario)
      setStato('inviata')
    } catch {
      setStato('errore')   // 503 (Brevo non risponde) oppure server spento
    }
  }

  // dopo l'invio il bottone sparisce, così niente raffiche di email (Brevo gratis ne manda 300 al giorno)
  if (stato === 'inviata') {
    return <p className="messaggio-ok">Email inviata: controlla la casella (anche lo spam).</p>
  }

  return (
    // è un <form> anche quando c'è solo il bottone, così premendo Invio nella casella funziona
    <form onSubmit={rimanda} className="modulo-login">
      {/* la casella compare solo se la pagina non ci ha passato l'email.
          condizione && <...> disegna la parte dopo solo se la condizione è vera, <> </> raggruppa senza aggiungere tag */}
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
