// Targhetta Online / Offline nella pagina della stazione: dice se la stazione è collegata ADESSO.
// Lo decide il backend guardando l'ultimo heartbeat (il segnale "sono viva" che manda ogni 60 secondi):
// se ne mancano 2 di fila è offline, appena ne arriva uno torna online.
// Qui lo chiediamo di nuovo ogni 15 secondi, così la targhetta cambia senza ricaricare la pagina.
import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router'
import { caricaConnessione } from '../api.js'
import { tempoFa } from '../logica/testi.js'
import { IconaOffline, IconaSegnale } from './Icone.jsx'

const OGNI_MS = 15000

function StatoConnessione({ idStazione }) {
  const [connessione, setConnessione] = useState(null)   // { online, ultimoContatto }; null = non lo sappiamo
  const vaiA = useNavigate()

  // Stesso schema di "Aggiungi stazione": subito la prima volta, poi a ripetizione,
  // e la pulizia ferma il timer quando si esce dalla pagina.
  useEffect(() => {
    let fermata = false
    async function controlla() {
      try {
        const dati = await caricaConnessione(idStazione)
        if (!fermata) setConnessione(dati)
      } catch (e) {
        if (fermata) return
        if (e.stato === 401) vaiA('/login')
        // Il NOSTRO internet o il server non vanno: della stazione non sappiamo niente,
        // quindi nascondiamo la targhetta invece di lasciare scritta una cosa vecchia.
        else setConnessione(null)
      }
    }
    controlla()
    const timer = setInterval(controlla, OGNI_MS)
    return () => {
      fermata = true
      clearInterval(timer)
    }
  }, [idStazione, vaiA])

  if (connessione === null) {
    return null
  }

  const { online, ultimoContatto } = connessione
  return (
    // title = la scritta che compare fermando il mouse sopra la targhetta
    <span className={online ? 'connessione connessione-online' : 'connessione'}
          title={ultimoContatto ? `Ultimo segnale: ${tempoFa(ultimoContatto)}` : 'Nessun segnale ricevuto'}>
      {online ? <IconaSegnale dimensione={14} /> : <IconaOffline dimensione={14} />}
      {online ? 'Online' : 'Offline'}
    </span>
  )
}

export default StatoConnessione
