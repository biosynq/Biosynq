// Il bottone "Misura ora", chiede alla stazione di leggere i sensori subito.
// Il server non può chiamare lui la stazione, quindi la richiesta resta in coda finché la stazione
// non si fa sentire (manda un heartbeat ogni 60 secondi). Intanto qui controlliamo ogni 10 secondi
// se è arrivata una misura nuova
import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router'
import { caricaDettaglio, caricaLettureForzate, misuraOra } from '../api.js'
import { IconaSegnale } from './Icone.jsx'

const OGNI_MS = 10000          // controlliamo ogni 10 secondi
const TENTATIVI_MASSIMI = 18   // 18 volte per 10 secondi sono 3 minuti, poi lasciamo perdere

// Le props che passa la pagina della stazione:
// offline è true se la stazione non si fa sentire, e allora il bottone è spento.
// ultimaRicezione è l'orario dell'ultima misura (undefined se non ce ne sono): se cambia vuol dire che è arrivata quella nuova.
// alArrivo è una funzione della pagina, a cui passiamo il dettaglio aggiornato
function MisuraOra({ idStazione, offline, ultimaRicezione, alArrivo }) {
  const [inAttesa, setInAttesa] = useState(false)
  const [messaggio, setMessaggio] = useState('')
  const [letture, setLetture] = useState(null)   // il contatore { rimaste, limite }, null finché non arriva
  const vaiA = useNavigate()

  // chiede quante letture restano oggi. Lo fa quando si apre la pagina e ogni volta che arriva
  // una misura nuova (cioè cambia ultimaRicezione, che è tra le [] in fondo), perché una lettura è stata usata
  useEffect(() => {
    let annullata = false
    async function conta() {
      try {
        const dati = await caricaLettureForzate(idStazione)
        if (!annullata) setLetture(dati)
      } catch {
        // non facciamo niente: anche senza contatore il bottone funziona (il limite lo controlla il backend)
      }
    }
    conta()
    return () => {
      annullata = true
    }
  }, [idStazione, ultimaRicezione])

  const finite = letture !== null && letture.rimaste === 0

  async function chiedi() {
    setMessaggio('')
    setInAttesa(true)          // spegne il bottone e fa partire i controlli dell'useEffect qui sotto
    try {
      await misuraOra(idStazione)
    } catch (e) {
      setInAttesa(false)
      if (e.stato === 401) {
        vaiA('/login')         // la sessione è scaduta (magari il backend si è riavviato), bisogna rientrare
      } else if (e.stato === 429) {
        setMessaggio('Hai finito le misure immediate di oggi.')
      } else if (e.stato === 409) {
        setMessaggio('La stazione non è collegata.')
      } else {
        setMessaggio(e.message)
      }
    }
  }

  // questo parte solo quando inAttesa diventa true. setInterval ripete il controllo ogni 10 secondi
  // e la pulizia nel return lo ferma quando abbiamo finito o si cambia pagina (come in StatoConnessione)
  useEffect(() => {
    if (!inAttesa) {
      return
    }
    let fermata = false
    let tentativi = 0

    async function controlla() {
      tentativi++
      try {
        const dettaglio = await caricaDettaglio(idStazione)
        if (fermata) return
        // ?. vuol dire: se ultimaMisura è null non andare avanti e dai undefined, invece di dare errore.
        // se l'orario dell'ultima misura è cambiato, la misura nuova è arrivata
        if (dettaglio.carta.ultimaMisura?.dataRicezione !== ultimaRicezione) {
          alArrivo(dettaglio)          // la pagina si ridisegna coi valori nuovi
          setMessaggio('Misura aggiornata.')
          setInAttesa(false)
          return
        }
      } catch (e) {
        if (fermata) return
        if (e.stato === 401) {
          vaiA('/login')
          return
        }
        // gli altri errori (tipo internet che salta un attimo) non sono gravi, riproviamo tra 10 secondi
      }
      if (tentativi >= TENTATIVI_MASSIMI) {
        setMessaggio('La stazione non ha ancora risposto. Riprova tra poco.')
        setInAttesa(false)
      }
    }

    const timer = setInterval(controlla, OGNI_MS)
    return () => {
      fermata = true
      clearInterval(timer)
    }
  }, [inAttesa, idStazione, ultimaRicezione, alArrivo, vaiA])

  return (
    <div className="misura-ora">
      <button type="button" onClick={chiedi} disabled={inAttesa || offline || finite}
              title={offline ? 'Stazione offline' : finite ? 'Letture di oggi finite' : 'Leggi subito i sensori'}>
        {inAttesa
          ? <><span className="rotella" /> In attesa…</>
          : <><IconaSegnale dimensione={17} /> Misura ora</>}
      </button>
      {letture !== null && (
        <span className="misura-ora-nota">{letture.rimaste} su {letture.limite} rimaste oggi</span>
      )}
      {inAttesa && <span className="misura-ora-nota">La stazione risponde di solito entro un minuto o due.</span>}
      {messaggio && <span className="misura-ora-nota">{messaggio}</span>}
    </div>
  )
}

export default MisuraOra
