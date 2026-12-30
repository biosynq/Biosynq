// La pagina che si apre col link dell'email di conferma: /conferma?codice=xxx...
// Appena compare manda il codice al backend (POST /api/v1/auth/conferma) e fa vedere com'è andata
import { useEffect, useState } from 'react'
import CornicePubblica from '../components/CornicePubblica.jsx'
import Logo from '../components/Logo.jsx'
import { IconaAllarme, IconaOk } from '../components/Icone.jsx'
import { Link, useSearchParams } from 'react-router'
import { confermaEmail } from '../api.js'
import RimandaEmail from '../components/RimandaEmail.jsx'

function Conferma() {
  // useSearchParams legge la parte dopo il ? nell'indirizzo (si chiama query string).
  // con /conferma?codice=abc, parametri.get('codice') dà 'abc' (null se manca)
  const [parametri] = useSearchParams()
  const codice = parametri.get('codice')

  // parte da 'attesa' e poi diventa 'ok', 'scaduto' o 'errore'
  const [esito, setEsito] = useState('attesa')

  // parte una volta quando la pagina compare (e se cambia il codice).
  // in sviluppo React fa partire gli useEffect due volte (per lo StrictMode), ma la seconda richiesta
  // trova l'account già confermato e il backend risponde 204 lo stesso, quindi va bene
  useEffect(() => {
    async function conferma() {
      if (!codice) {
        setEsito('errore')   // nell'indirizzo non c'è il codice (link tagliato)
        return
      }
      try {
        await confermaEmail(codice)
        setEsito('ok')
      } catch (e) {
        // 410 se è scaduto o già usato, 400 se il codice è sbagliato: in tutti e due i casi serve un link nuovo.
        // per gli altri errori (server spento) un messaggio generico
        setEsito(e.stato === 410 || e.stato === 400 ? 'scaduto' : 'errore')
      }
    }
    conferma()
  }, [codice])

  // la pagina cambia faccia per ogni esito: attesa, ok, scaduto, errore
  if (esito === 'attesa') {
    return (
      <CornicePubblica>
        <div className="pubblica-logo-mobile"><Logo /></div>
        <p className="sottotitolo">Conferma in corso…</p>
      </CornicePubblica>
    )
  }

  if (esito === 'ok') {
    return (
      <CornicePubblica>
        <div className="pubblica-logo-mobile"><Logo /></div>
        <div className="esito-icona"><IconaOk dimensione={28} /></div>
        <h2>Account confermato!</h2>
        <p className="sottotitolo">Ora puoi entrare con la tua email e la tua password.</p>
        <Link to="/login" className="bottone-link">Accedi</Link>
      </CornicePubblica>
    )
  }

  if (esito === 'scaduto') {
    return (
      <CornicePubblica>
        <div className="pubblica-logo-mobile"><Logo /></div>
        <div className="esito-icona errore"><IconaAllarme dimensione={28} /></div>
        <h2>Link scaduto o non valido</h2>
        {/* qui l'email dell'utente non la sappiamo, e RimandaEmail senza email fa vedere la casella per scriverla */}
        <p className="sottotitolo">Scrivi la tua email e ti mandiamo un link nuovo.</p>
        <RimandaEmail />
      </CornicePubblica>
    )
  }

  return (
    <CornicePubblica>
      <div className="pubblica-logo-mobile"><Logo /></div>
      <div className="esito-icona errore"><IconaAllarme dimensione={28} /></div>
      <h2>Qualcosa è andato storto</h2>
      <p className="messaggio-errore">
        Non è stato possibile confermare l'account. Controlla di aver aperto il link completo, o riprova più tardi.
      </p>
      {/* una via d'uscita, sennò l'utente resterebbe bloccato su questa pagina */}
      <Link to="/login" className="bottone-link">Torna ad Accedi</Link>
    </CornicePubblica>
  )
}

export default Conferma
