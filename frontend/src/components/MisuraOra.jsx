// Bottone "Misura ora": chiede alla stazione una lettura immediata dei sensori.
// Il server non può chiamare la stazione: la richiesta resta in coda finché la stazione si fa sentire
// (heartbeat ogni 60 secondi). Intanto qui controlliamo ogni 10 secondi se è arrivata una misura nuova.
import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router'
import { caricaDettaglio, caricaLettureForzate, misuraOra } from '../api.js'
import { IconaSegnale } from './Icone.jsx'

const OGNI_MS = 10000          // un controllo ogni 10 secondi
const TENTATIVI_MASSIMI = 18   // 18 × 10 s = 3 minuti, poi ci arrendiamo

// offline         = true se la stazione non si fa sentire: bottone spento
// ultimaRicezione = orario dell'ultima misura (undefined se non ce ne sono): se cambia, è arrivata quella nuova
// alArrivo        = funzione della pagina a cui passare il dettaglio aggiornato
function MisuraOra({ idStazione, offline, ultimaRicezione, alArrivo }) {
  const [inAttesa, setInAttesa] = useState(false)
  const [messaggio, setMessaggio] = useState('')
  const [letture, setLetture] = useState(null)   // contatore { rimaste, limite }; null = non ancora arrivato
  const vaiA = useNavigate()

  // Chiede quante letture restano oggi: all'apertura e ogni volta che arriva una misura nuova
  // (ultimaRicezione cambia), perché una lettura è stata consumata.
  useEffect(() => {
    let annullata = false
    async function conta() {
      try {
        const dati = await caricaLettureForzate(idStazione)
        if (!annullata) setLetture(dati)
      } catch {
        // niente: senza contatore il bottone funziona comunque (il limite lo controlla il backend)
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
    setInAttesa(true)          // bottone spento e, qui sotto, partono i controlli
    try {
      await misuraOra(idStazione)
    } catch (e) {
      setInAttesa(false)
      if (e.stato === 401) {
        vaiA('/login')         // sessione scaduta (es. backend riavviato): bisogna rientrare
      } else if (e.stato === 429) {
        setMessaggio('Hai finito le misure immediate di oggi.')
      } else if (e.stato === 409) {
        setMessaggio('La stazione non è collegata.')
      } else {
        setMessaggio(e.message)
      }
    }
  }

  // Parte solo quando inAttesa diventa true. Stesso schema di "Aggiungi stazione":
  // setInterval per ripetere, e la pulizia lo ferma quando si finisce o si cambia pagina.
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
        if (dettaglio.carta.ultimaMisura?.dataRicezione !== ultimaRicezione) {
          alArrivo(dettaglio)          // la pagina si ridisegna con i valori nuovi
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
        // Altri errori (es. rete assente per un attimo) non sono gravi: riproviamo tra 10 secondi.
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
