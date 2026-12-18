// Pagina aperta dal link dell'email di conferma: /conferma?codice=kQ8x...
// Appena compare, manda il codice al backend (POST /api/v1/auth/conferma) e mostra com'è andata.
import { useEffect, useState } from 'react'
import { Link, useSearchParams } from 'react-router'
import { confermaEmail } from '../api.js'
import RimandaEmail from '../components/RimandaEmail.jsx'

function Conferma() {
  // useSearchParams legge la parte dopo il "?" dell'indirizzo (la "query string").
  // Con /conferma?codice=abc → parametri.get('codice') = 'abc' (null se manca).
  const [parametri] = useSearchParams()
  const codice = parametri.get('codice')

  // 'attesa' → 'ok' | 'scaduto' | 'errore'
  const [esito, setEsito] = useState('attesa')

  // Una volta sola quando la pagina compare (e se cambia il codice).
  // In sviluppo React esegue gli useEffect DUE volte (StrictMode): la seconda richiesta
  // trova l'account già confermato e il backend risponde comunque 204, quindi va bene.
  useEffect(() => {
    async function conferma() {
      if (!codice) {
        setEsito('errore')   // indirizzo senza codice (link tagliato)
        return
      }
      try {
        await confermaEmail(codice)
        setEsito('ok')
      } catch (e) {
        // 410 = scaduto o già usato; 400 = codice sbagliato: in tutti e due i casi serve un link nuovo.
        // Altri errori (server spento) → messaggio generico.
        setEsito(e.stato === 410 || e.stato === 400 ? 'scaduto' : 'errore')
      }
    }
    conferma()
  }, [codice])

  if (esito === 'attesa') {
    return (
      <section className="pagina-accesso">
        <p>Conferma in corso…</p>
      </section>
    )
  }

  if (esito === 'ok') {
    return (
      <section className="pagina-accesso">
        <h2>Account confermato!</h2>
        <p>Ora puoi entrare con la tua email e la tua password.</p>
        <Link to="/login">Accedi</Link>
      </section>
    )
  }

  if (esito === 'scaduto') {
    return (
      <section className="pagina-accesso">
        <h2>Link scaduto o non valido</h2>
        {/* Qui non sappiamo l'email dell'utente: RimandaEmail senza "email" mostra la casella per scriverla. */}
        <p>Scrivi la tua email e ti mandiamo un link nuovo.</p>
        <RimandaEmail />
      </section>
    )
  }

  return (
    <section className="pagina-accesso">
      <h2>Qualcosa è andato storto</h2>
      <p className="messaggio-errore">
        Non è stato possibile confermare l'account. Controlla di aver aperto il link completo, o riprova più tardi.
      </p>
    </section>
  )
}

export default Conferma
