// Pagina "Password dimenticata": l'utente scrive la sua email e riceve un link (valido 30 minuti)
// per sceglierne una nuova. Stesso schema di RimandaEmail.
import { useState } from 'react'
import CornicePubblica from '../components/CornicePubblica.jsx'
import Logo from '../components/Logo.jsx'
import { IconaAllarme, IconaOk, IconaChiave } from '../components/Icone.jsx'
import { Link } from 'react-router'
import { passwordDimenticata } from '../api.js'

function PasswordDimenticata() {
  const [email, setEmail] = useState('')
  // 'pronto' → 'invio' → 'inviata' oppure 'errore' (come in RimandaEmail)
  const [stato, setStato] = useState('pronto')

  async function invia(evento) {
    evento.preventDefault()
    setStato('invio')
    try {
      // Il backend manda l'email con il link; se non ci riesce finiamo nel catch
      await passwordDimenticata(email)
      setStato('inviata')
    } catch {
      setStato('errore')
    }
  }

  // Stessa frase sia se l'email esiste sia se non esiste: il backend risponde 204 in tutti e due i casi,
  // così nessuno può usare questa pagina per scoprire chi è registrato.
  if (stato === 'inviata') {
    return (
      <CornicePubblica>
        <div className="pubblica-logo-mobile"><Logo /></div>
        <div className="esito-icona"><IconaOk dimensione={28} /></div>
        <h2>Controlla la tua email</h2>
        <p className="sottotitolo">
          Se <strong>{email}</strong> è registrata, ti abbiamo mandato un link per scegliere
          una nuova password. Vale 30 minuti. Non lo trovi? Guarda anche nello spam.
        </p>
        <p className="pubblica-cambio"><Link to="/login">← Torna ad Accedi</Link></p>
      </CornicePubblica>
    )
  }

  return (
    <CornicePubblica>
        <div className="pubblica-logo-mobile"><Logo /></div>
      <div className="esito-icona azzurro"><IconaChiave dimensione={28} /></div>
      <h2>Password dimenticata</h2>
      <p className="sottotitolo">Scrivi l'email del tuo account: ti mandiamo un link per sceglierne una nuova.</p>

      <form onSubmit={invia} className="modulo-login">
        <label htmlFor="email">Email</label>
        <input
          id="email"
          type="email"
          autoComplete="email"
          required
          value={email}
          onChange={(e) => setEmail(e.target.value)}
        />

        {stato === 'errore' && (
          <p className="messaggio-errore"><IconaAllarme dimensione={18} /> Email non inviata, riprova tra qualche minuto.</p>
        )}

        <button type="submit" disabled={stato === 'invio'}>
          {stato === 'invio' ? 'Invio in corso…' : 'Mandami il link'}
        </button>
      </form>

      <p className="pubblica-cambio">
        <p className="pubblica-cambio"><Link to="/login">← Torna ad Accedi</Link></p>
      </p>
    </CornicePubblica>
  )
}

export default PasswordDimenticata
