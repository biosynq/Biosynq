// La pagina che si apre col link dell'email "Nuova password": /nuova-password?codice=xxx...
// Diversamente da Conferma.jsx non parte da sola: prima l'utente sceglie la password e poi preme Salva
import { useState } from 'react'
import CornicePubblica from '../components/CornicePubblica.jsx'
import Logo from '../components/Logo.jsx'
import { IconaAllarme, IconaOk, IconaChiave } from '../components/Icone.jsx'
import { Link, useSearchParams } from 'react-router'
import { nuovaPassword } from '../api.js'

function NuovaPassword() {
  // il codice segreto sta nell'indirizzo dopo ?codice=, e useSearchParams legge proprio quella parte
  const [parametri] = useSearchParams()
  const codice = parametri.get('codice')

  // le due caselle, il messaggio di errore e inInvio (il bottone è spento mentre aspettiamo il backend)
  const [password, setPassword] = useState('')
  const [ripeti, setRipeti] = useState('')
  const [errore, setErrore] = useState('')
  const [inInvio, setInInvio] = useState(false)
  // parte da 'modulo' e poi diventa 'ok' oppure 'scaduto'
  const [esito, setEsito] = useState('modulo')

  async function salva(evento) {
    evento.preventDefault()
    setErrore('')

    // questo controllo lo fa solo il sito: al backend arriva una password sola, il "ripeti" serve solo contro gli errori di battitura
    if (password !== ripeti) {
      setErrore('Le due password non coincidono')
      return
    }

    setInInvio(true)
    try {
      await nuovaPassword(codice, password)
      setEsito('ok')
    } catch (e) {
      // 410 se è scaduto o già usato, 400 se il link è sbagliato (la password la controlla già il browser con minLength).
      // in tutti e due i casi serve un link nuovo
      if (e.stato === 410 || e.stato === 400) {
        setEsito('scaduto')
      } else {
        setErrore(e.message)
      }
    } finally {
      setInInvio(false)
    }
  }

  // un link senza codice (tagliato) lo trattiamo come un link scaduto
  if (!codice || esito === 'scaduto') {
    return (
      <CornicePubblica>
        <div className="pubblica-logo-mobile"><Logo /></div>
        <div className="esito-icona errore"><IconaAllarme dimensione={28} /></div>
        <h2>Link scaduto o non valido</h2>
        <p className="sottotitolo">Il link vale 30 minuti e si può usare una volta sola. Chiedine uno nuovo.</p>
        <Link to="/password-dimenticata" className="bottone-link">Chiedi un nuovo link</Link>
      </CornicePubblica>
    )
  }

  if (esito === 'ok') {
    return (
      <CornicePubblica>
        <div className="pubblica-logo-mobile"><Logo /></div>
        <div className="esito-icona"><IconaOk dimensione={28} /></div>
        <h2>Password cambiata!</h2>
        <p className="sottotitolo">Ora puoi entrare con la nuova password.</p>
        <Link to="/login" className="bottone-link">Accedi</Link>
      </CornicePubblica>
    )
  }

  return (
    <CornicePubblica>
        <div className="pubblica-logo-mobile"><Logo /></div>
      <div className="esito-icona azzurro"><IconaChiave dimensione={28} /></div>
      <h2>Scegli una nuova password</h2>

      <form onSubmit={salva} className="modulo-login">
        <label htmlFor="password">Nuova password (almeno 8 caratteri)</label>
        <input
          id="password"
          type="password"
          autoComplete="new-password"
          required
          minLength={8}
          maxLength={72}
          value={password}
          onChange={(e) => setPassword(e.target.value)}
        />

        <label htmlFor="ripeti">Ripeti la password</label>
        <input
          id="ripeti"
          type="password"
          autoComplete="new-password"
          required
          value={ripeti}
          onChange={(e) => setRipeti(e.target.value)}
        />

        {errore && <p className="messaggio-errore"><IconaAllarme dimensione={18} /> {errore}</p>}

        <button type="submit" disabled={inInvio}>
          {inInvio ? 'Salvataggio…' : 'Salva'}
        </button>
      </form>
    </CornicePubblica>
  )
}

export default NuovaPassword
