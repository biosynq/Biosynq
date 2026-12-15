// Pagina "Aggiungi stazione": guida l'utente a collegare una stazione nuova e ad attivarla.
// Per ora solo le istruzioni; la ricerca della stazione e il modulo arrivano dopo.
import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router'

// utente = il profilo (undefined = App sta ancora chiedendo, null = nessuno è entrato): serve per la chiave.
function AggiungiStazione({ utente }) {
  const [copiato, setCopiato] = useState('')   // cosa è stato appena copiato: 'indirizzo', 'chiave' o ''
  const [errore, setErrore] = useState('')
  const vaiA = useNavigate()

  // Se nessuno è entrato → al login (come in Profilo).
  useEffect(() => {
    if (utente === null) {
      vaiA('/login')
    }
  }, [utente, vaiA])

  // L'indirizzo a cui la stazione manderà i dati, es. "https://biosynq.onrender.com/api/v1/station".
  // window.location.origin = l'inizio dell'indirizzo del sito che stiamo guardando.
  // Il firmware usa l'indirizzo così com'è, quindi deve essere completo (fino a /api/v1/station).
  const indirizzoServer = window.location.origin + '/api/v1/station'

  // Copia un testo negli appunti; "cosa" dice quale bottone deve scrivere "Copiato".
  async function copia(testo, cosa) {
    try {
      await navigator.clipboard.writeText(testo)
      setCopiato(cosa)
      setTimeout(() => setCopiato(''), 2000)
    } catch {
      setErrore('Copia non riuscita: seleziona il testo e copialo a mano')
    }
  }

  if (!utente) {
    return (
      <section>
        <h2>Aggiungi una stazione</h2>
        <p>Caricamento…</p>
      </section>
    )
  }

  return (
    <section>
      <h2>Aggiungi una stazione</h2>
      <ol>
        <li>
          Accendi la stazione: la luce diventa azzurra. Se era già stata configurata, tieni premuto
          il tasto BOOT per 3 secondi finché la luce diventa viola, poi lascialo
          (non oltre 10 secondi: con la luce rossa la stazione cancella tutto).
        </li>
        <li>
          Collegati alla rete Wi-Fi <strong>Stazione_Meteo_....</strong> (password: indicata sulla stazione).
        </li>
        <li>
          Nella pagina che si apre inserisci il Wi-Fi della tua azienda con la sua password, e poi:
          <p>
            Indirizzo del server: <code>{indirizzoServer}</code>{' '}
            <button type="button" onClick={() => copia(indirizzoServer, 'indirizzo')}>
              {copiato === 'indirizzo' ? 'Copiato' : 'Copia'}
            </button>
          </p>
          <p>
            La tua chiave: <code>{utente.chiaveUtenteStazioni}</code>{' '}
            <button type="button" onClick={() => copia(utente.chiaveUtenteStazioni, 'chiave')}>
              {copiato === 'chiave' ? 'Copiato' : 'Copia'}
            </button>
          </p>
        </li>
        <li>Torna su questa pagina.</li>
      </ol>
      <p>
        Per 1-2 minuti il telefono sarà senza internet: è normale. Se non la usi per 10 minuti,
        la configurazione della stazione si chiude da sola.
      </p>
      {errore && <p className="messaggio-errore">{errore}</p>}
    </section>
  )
}

export default AggiungiStazione
