// Pagina aperta dal link dell'email "Nuova password": /nuova-password?codice=kQ8x...
// A differenza di Conferma.jsx NON parte da sola: prima l'utente sceglie la password, poi preme Salva.
import { useState } from 'react'
import { Link, useSearchParams } from 'react-router'
import { nuovaPassword } from '../api.js'

function NuovaPassword() {
  const [parametri] = useSearchParams()
  const codice = parametri.get('codice')

  const [password, setPassword] = useState('')
  const [ripeti, setRipeti] = useState('')
  const [errore, setErrore] = useState('')
  const [inInvio, setInInvio] = useState(false)
  // 'modulo' → 'ok' oppure 'scaduto'
  const [esito, setEsito] = useState('modulo')

  async function salva(evento) {
    evento.preventDefault()
    setErrore('')

    // Controllo solo del sito: il backend riceve UNA password, il "ripeti" serve a evitare errori di battitura.
    if (password !== ripeti) {
      setErrore('Le due password non coincidono')
      return
    }

    setInInvio(true)
    try {
      await nuovaPassword(codice, password)
      setEsito('ok')
    } catch (e) {
      // 410 = scaduto o già usato, 400 = link sbagliato (la password la controlla già il browser con minLength):
      // in tutti e due i casi serve un link nuovo.
      if (e.stato === 410 || e.stato === 400) {
        setEsito('scaduto')
      } else {
        setErrore(e.message)
      }
    } finally {
      setInInvio(false)
    }
  }

  // Link senza codice (tagliato) = come un link scaduto.
  if (!codice || esito === 'scaduto') {
    return (
      <section className="pagina-accesso">
        <h2>Link scaduto o non valido</h2>
        <p>Il link vale 30 minuti e si può usare una volta sola. Chiedine uno nuovo.</p>
        <Link to="/password-dimenticata">Chiedi un nuovo link</Link>
      </section>
    )
  }

  if (esito === 'ok') {
    return (
      <section className="pagina-accesso">
        <h2>Password cambiata!</h2>
        <p>Ora puoi entrare con la nuova password.</p>
        <Link to="/login">Accedi</Link>
      </section>
    )
  }

  return (
    <section className="pagina-accesso">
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

        {errore && <p className="messaggio-errore">{errore}</p>}

        <button type="submit" disabled={inInvio}>
          {inInvio ? 'Salvataggio…' : 'Salva'}
        </button>
      </form>
    </section>
  )
}

export default NuovaPassword
