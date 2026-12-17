// Pagina "Aggiungi stazione": guida l'utente a collegare una stazione nuova e ad attivarla.
// Istruzioni + ricerca automatica della stazione in attesa; il modulo per attivarla arriva dopo.
import { useEffect, useState } from 'react'
import { Link, useNavigate } from 'react-router'
import { caricaStazioni, caricaStazioniInAttesa } from '../api.js'
import './AggiungiStazione.css'

// Il nome del Wi-Fi della stazione, come lo crea il firmware:
// "AA:BB:CC:DD:EE:01" → tolgo i ":" → "AABBCCDDEE01" → ultime 4 → "Stazione_Meteo_EE01"
function nomeWifi(mac) {
  return 'Stazione_Meteo_' + mac.replaceAll(':', '').slice(-4)
}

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

  // Cosa sappiamo dalla ricerca:
  const [stazioni, setStazioni] = useState([])    // stazioni in attesa trovate ([] = ancora nessuna)
  const [offline, setOffline] = useState(false)   // true = internet assente (telefono sul Wi-Fi della stazione)
  const [tentativi, setTentativi] = useState(0)   // risposte "niente" ricevute: 120 × 5 s = 10 minuti

  // LIMITE DEL PIANO: quante stazioni ha già attivato (null = non lo sappiamo ancora).
  // Si chiede UNA volta all'apertura con la stessa richiesta della Home (GET /api/v1/stazioni).
  const [attivate, setAttivate] = useState(null)

  useEffect(() => {
    async function contaAttivate() {
      try {
        const carte = await caricaStazioni()
        setAttivate(carte.length)
      } catch {
        // Se la richiesta fallisce non blocchiamo la procedura: in ogni caso il backend
        // rifiuta l'attivazione oltre il limite (403).
        setAttivate(0)
      }
    }
    contaAttivate()
  }, [])

  // pieno = il piano non permette altre stazioni (Free: 1, Pro: 10).
  //   null  = non lo sappiamo ancora (conteggio non arrivato) → "Caricamento…"
  //   true  = avviso al posto della procedura
  //   false = procedura normale
  // ?. perché utente all'inizio è undefined; senza piano (non dovrebbe succedere) nessun blocco.
  const limite = utente?.piano?.maxStazioni
  const pieno = attivate === null ? null : limite !== undefined && attivate >= limite

  // Ricerca automatica: ogni 5 secondi chiediamo al server se è arrivata una stazione.
  // Parte solo quando sappiamo che il piano permette un'altra stazione (pieno === false):
  // se il limite è raggiunto non ha senso cercare. "pieno" tra le dipendenze: quando cambia,
  // React ferma la ricerca vecchia (pulizia qui sotto) e riesegue questa funzione.
  useEffect(() => {
    if (pieno !== false) {
      return
    }
    let fermata = false                       // diventa true quando si esce dalla pagina

    async function cerca() {
      try {
        const elenco = await caricaStazioniInAttesa()
        if (fermata) return                   // nel frattempo siamo usciti: ignoriamo la risposta
        setOffline(false)                     // una risposta è arrivata: internet c'è
        if (elenco.length > 0) {
          setStazioni(elenco)
          clearInterval(timer)                // trovata: smettiamo di chiedere
        } else {
          setTentativi((t) => t + 1)
        }
      } catch (e) {
        if (fermata) return
        if (e.stato === 401) {
          vaiA('/login')                      // sessione scaduta
        } else if (e.stato === 0) {
          setOffline(true)                    // la richiesta non è proprio partita: niente internet
        }
        // altri errori: niente, si riprova al giro dopo
      }
    }

    const timer = setInterval(cerca, 5000)    // da adesso: cerca() ogni 5 secondi
    cerca()                                   // e la prima volta subito, senza aspettare
    return () => {                            // pulizia: React la chiama quando si esce dalla pagina
      fermata = true
      clearInterval(timer)
    }
  }, [vaiA, pieno])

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

  // Caricamento finché non sappiamo chi è entrato e quante stazioni ha già attivato
  // (così non compaiono per un attimo le istruzioni che poi spariscono).
  if (!utente || pieno === null) {
    return (
      <section className="aggiungi">
        <h2>Aggiungi una stazione</h2>
        <p>Caricamento…</p>
      </section>
    )
  }

  // Limite del piano raggiunto: avviso PRIMA della procedura, così l'utente non configura
  // una stazione che poi non potrebbe attivare.
  if (pieno) {
    return (
      <section className="aggiungi">
        <h2>Aggiungi una stazione</h2>
        <p>Hai già attivato tutte le stazioni incluse nel tuo piano.</p>
        <p>Passa al piano Pro per attivarne fino a 10.</p>
        <Link to="/">← Torna alle tue stazioni</Link>
      </section>
    )
  }

  // Prima "offline" e poi "trovata": senza internet non si potrebbe comunque attivare la stazione.
  if (offline) {
    return (
      <section className="aggiungi">
        <h2>Aggiungi una stazione</h2>
        <p>Sei collegato alla stazione.</p>
        <p>Completa la configurazione nella sua pagina, poi torna qui.</p>
      </section>
    )
  }

  // Elenco perché in attesa potrebbero essercene più di una. "Configura" apre il modulo di attivazione:
  // c'è sempre, anche con una stazione sola (andarci da soli impedirebbe di tornare indietro con Annulla).
  if (stazioni.length > 0) {
    return (
      <section className="aggiungi">
        <h2>Aggiungi una stazione</h2>
        <p>Stazione trovata!</p>
        <ul>
          {stazioni.map((s) => (
            <li key={s.idStazione}>
              {nomeWifi(s.mac)}{' '}
              <button onClick={() => vaiA(`/stazione/${s.idStazione}/attiva`)}>Configura</button>
            </li>
          ))}
        </ul>
      </section>
    )
  }

  return (
    <section className="aggiungi">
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
      {/* La pagina lavora da sola: l'utente non deve ricaricarla */}
      <p className="aggiungi-attesa">In attesa della stazione…</p>
      {tentativi >= 120 && (
        <p className="messaggio-errore">
          La stazione non arriva? Controlla la password del Wi-Fi della tua azienda e riprova dal punto 1.
        </p>
      )}
      {errore && <p className="messaggio-errore">{errore}</p>}
    </section>
  )
}

export default AggiungiStazione
