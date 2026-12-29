// La targhetta Online / Offline nella pagina della stazione, dice se la stazione è collegata in questo momento.
// Lo decide il backend guardando l'ultimo heartbeat, cioè il segnale "sono viva" che la stazione manda ogni 60 secondi:
// se ne saltano 2 di fila è offline, appena ne arriva uno torna online.
// Qui lo richiediamo ogni 15 secondi, così la targhetta cambia da sola senza ricaricare la pagina
import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router'
import { caricaConnessione } from '../api.js'
import { tempoFa } from '../logica/testi.js'
import { IconaOffline, IconaSegnale } from './Icone.jsx'

const OGNI_MS = 15000

// { idStazione } prende la prop idStazione che passa la pagina (è come scrivere props.idStazione)
function StatoConnessione({ idStazione }) {
  // useState crea una variabile che, quando cambia con setConnessione, fa ridisegnare il componente.
  // dentro ci va { online, ultimoContatto }, all'inizio null perché ancora non lo sappiamo
  const [connessione, setConnessione] = useState(null)
  const vaiA = useNavigate()

  // useEffect fa partire del codice dopo che il componente è stato disegnato, e lo rifà quando cambia
  // qualcosa tra le [] in fondo. Qui chiediamo lo stato subito una volta e poi ogni 15 secondi con setInterval.
  // la funzione nel return è la "pulizia": parte quando si esce dalla pagina e ferma il timer.
  // fermata serve a non aggiornare più niente se la risposta arriva dopo che siamo usciti
  useEffect(() => {
    let fermata = false
    async function controlla() {
      try {
        const dati = await caricaConnessione(idStazione)
        if (!fermata) setConnessione(dati)
      } catch (e) {
        if (fermata) return
        if (e.stato === 401) vaiA('/login')
        // se arriviamo qui è il nostro internet o il server che non va, e della stazione non sappiamo niente.
        // allora nascondiamo la targhetta invece di lasciarci scritto una cosa vecchia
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

  // finché non lo sappiamo non disegniamo niente (return null in React vuol dire "niente")
  if (connessione === null) {
    return null
  }

  const { online, ultimoContatto } = connessione
  return (
    // title è la scritta che compare quando ci si ferma col mouse sopra la targhetta
    <span className={online ? 'connessione connessione-online' : 'connessione'}
          title={ultimoContatto ? `Ultimo segnale: ${tempoFa(ultimoContatto)}` : 'Nessun segnale ricevuto'}>
      {online ? <IconaSegnale dimensione={14} /> : <IconaOffline dimensione={14} />}
      {online ? 'Online' : 'Offline'}
    </span>
  )
}

export default StatoConnessione
