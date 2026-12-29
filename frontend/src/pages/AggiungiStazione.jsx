// Aggiungi stazione: guida l'utente in 4 passi a collegare una stazione nuova, e intanto la cerca da sola
// chiedendo al backend ogni 5 secondi se è arrivata una stazione in attesa.
// Quando la trova, "Configura" apre il modulo per attivarla (ModificaStazione con la prop attivazione)
import { useEffect, useState } from 'react'
import { Link, useNavigate } from 'react-router'
import { caricaStazioni, caricaStazioniInAttesa } from '../api.js'
import { tempoFa } from '../logica/testi.js'
import {
  IconaFulmine, IconaSegnale, IconaChiave, IconaFreccia, IconaCopia, IconaOk, IconaStazione, IconaAllarme,
} from '../components/Icone.jsx'
import './AggiungiStazione.css'

// il nome del Wi-Fi della stazione, fatto come lo fa il firmware: dal MAC "AA:BB:CC:DD:EE:01" togliamo i ":"
// e viene "AABBCCDDEE01", poi prendiamo le ultime 4 lettere e viene "Stazione_Meteo_EE01"
function nomeWifi(mac) {
  return 'Stazione_Meteo_' + mac.replaceAll(':', '').slice(-4)
}

// la prop utente è il profilo, serve per la chiave da copiare e per il limite del piano
function AggiungiStazione({ utente }) {
  // copiato dice cosa è stato appena copiato: 'indirizzo', 'chiave' oppure ''
  const [copiato, setCopiato] = useState('')
  const [errore, setErrore] = useState('')
  // quello che sappiamo dalla ricerca. stazioni sono quelle in attesa trovate ([] se ancora nessuna),
  // offline è true se non c'è internet (succede quando il telefono è collegato al Wi-Fi della stazione),
  // tentativi è quante volte la risposta è stata "niente" (120 volte per 5 secondi fanno 10 minuti)
  const [stazioni, setStazioni] = useState([])
  const [offline, setOffline] = useState(false)
  const [tentativi, setTentativi] = useState(0)
  const vaiA = useNavigate()

  // il limite del piano: quante stazioni ha già attivato (null se non lo sappiamo ancora).
  // lo chiediamo una volta quando si apre la pagina, con la stessa richiesta della Home (GET /api/v1/stazioni)
  const [attivate, setAttivate] = useState(null)

  useEffect(() => {
    async function contaAttivate() {
      try {
        const carte = await caricaStazioni()
        setAttivate(carte.length)
      } catch {
        // Se fallisce non blocchiamo la procedura: il backend rifiuta comunque oltre il limite (403)
        setAttivate(0)
      }
    }
    contaAttivate()
  }, [])

  // pieno: null = non lo sappiamo ancora, true = limite raggiunto, false = procedura normale.
  // Senza piano (non dovrebbe succedere) nessun blocco.
  const limite = utente?.piano?.maxStazioni
  const pieno = attivate === null ? null : limite !== undefined && attivate >= limite

  useEffect(() => {
    // Parte solo quando sappiamo che il piano permette un'altra stazione: se il limite è raggiunto
    // non ha senso cercare. Quando "pieno" cambia React ferma la ricerca vecchia e riesegue questa funzione.
    if (pieno !== false) {
      return
    }
    // diventa true quando si esce dalla pagina: da quel momento le risposte in arrivo vanno ignorate
    let fermata = false

    async function cerca() {
      try {
        const elenco = await caricaStazioniInAttesa()
        if (fermata) return
        // una risposta è arrivata, quindi internet c'è
        setOffline(false)
        if (elenco.length > 0) {
          setStazioni(elenco)
          // trovata: smettiamo di chiedere
          clearInterval(timer)
        } else {
          setTentativi((t) => t + 1)
        }
      } catch (e) {
        if (fermata) return
        // 401 è la sessione scaduta, 0 vuol dire che la richiesta non è proprio partita, quindi niente internet.
        // con gli altri errori non facciamo niente e riproviamo al giro dopo
        if (e.stato === 401) vaiA('/login')
        else if (e.stato === 0) setOffline(true)
      }
    }

    // da adesso cerca() parte ogni 5 secondi, e la prima volta subito senza aspettare
    const timer = setInterval(cerca, 5000)
    cerca()
    // la pulizia, React la chiama quando si esce dalla pagina
    return () => {
      fermata = true
      clearInterval(timer)
    }
  }, [vaiA, pieno])

  // l'indirizzo a cui la stazione manderà i dati. window.location.origin è l'inizio dell'indirizzo del sito.
  // il firmware lo usa così com'è, quindi deve essere completo fino a /api/v1/station
  const indirizzoServer = window.location.origin + '/api/v1/station'

  // copia un testo negli appunti, e cosa dice quale bottone deve scrivere "Copiato" per 2 secondi
  async function copia(testo, cosa) {
    try {
      await navigator.clipboard.writeText(testo)
      setCopiato(cosa)
      setTimeout(() => setCopiato(''), 2000)
    } catch {
      setErrore('Copia non riuscita: seleziona il testo e copialo a mano')
    }
  }

  // Il titolo della pagina, in una variabile perché serve uguale in tutti i casi qui sotto
  const intestazione = (
    <div className="pagina-testa">
      <div>
        <span className="occhiello">Gestione</span>
        <h1>Aggiungi una stazione</h1>
        <p>Collega una nuova stazione al tuo account in circa 5 minuti.</p>
      </div>
    </div>
  )

  // Ancora non sappiamo quante stazioni ha: scheletro (così le istruzioni non compaiono e poi spariscono)
  if (pieno === null) {
    return <>{intestazione}<div className="scheletro" style={{ height: 420 }} /></>
  }

  // limite del piano raggiunto: l'avviso lo diamo prima della procedura, così l'utente non configura
  // una stazione che poi non potrebbe attivare
  if (pieno) {
    return (
      <>
        {intestazione}
        <div className="pannello vuoto">
          <span className="icona-grande"><IconaStazione dimensione={32} /></span>
          <h3>Hai già attivato tutte le stazioni del tuo piano</h3>
          <p>
            Il piano {utente.piano.nome} include {limite} {limite === 1 ? 'stazione' : 'stazioni'}.
            Passa al piano Pro per attivarne fino a 10.
          </p>
          <div className="vuoto-azioni">
            <button type="button" onClick={() => vaiA('/piani')}>Vedi i piani</button>
            <button type="submit" onClick={() => vaiA('/')}>Torna alle stazioni</button>
          </div>
        </div>
      </>
    )
  }

  // Il telefono è sul Wi-Fi della stazione (niente internet): messaggio dedicato
  if (offline) {
    return (
      <>
        {intestazione}
        <div className="pannello vuoto">
          <span className="icona-grande"><IconaSegnale dimensione={32} /></span>
          <h3>Sei collegato alla stazione</h3>
          <p>Completa la configurazione nella sua pagina, poi ricollegati a internet e torna qui.</p>
        </div>
      </>
    )
  }

  // trovata! è un elenco perché in attesa potrebbero essercene più di una.
  // "Configura" c'è sempre, anche se ce n'è una sola: andarci in automatico non farebbe più tornare indietro
  if (stazioni.length > 0) {
    return (
      <>
        {intestazione}
        <section className="pannello trovata">
          <span className="trovata-icona"><IconaOk dimensione={34} /></span>
          <h2>Stazione trovata!</h2>
          <p>Ultimo passo: dalle un nome, scegli il campo, le colture e la posizione.</p>
          <ul className="trovate">
            {stazioni.map((s) => (
              <li key={s.idStazione}>
                <span className="icona-tondo"><IconaStazione dimensione={18} /></span>
                <div>
                  <strong>{nomeWifi(s.mac)}</strong>
                  <span>MAC {s.mac} · firmware {s.firmwareVersion ?? '—'} · contatto {tempoFa(s.ultimoContatto)}</span>
                </div>
                <button onClick={() => vaiA(`/stazione/${s.idStazione}/attiva`)}>
                  Configura <IconaFreccia dimensione={16} />
                </button>
              </li>
            ))}
          </ul>
        </section>
      </>
    )
  }

  // il caso normale: a sinistra i 4 passi, a destra la ricerca in corso
  return (
    <>
      {intestazione}

      {/* per chi è arrivato qui senza avere ancora una stazione */}
      <p className="avviso avviso-azzurro aggiungi-acquista">
        Non hai ancora una stazione?&nbsp;<Link to="/contatta?tipo=stazione">Contatta il team vendite</Link>
      </p>

      <div className="aggiungi-layout">
        <ol className="passi">
          <li className="passo">
            <span className="passo-numero">1</span>
            <div className="passo-corpo">
              <h3><IconaFulmine dimensione={18} /> Accendi la stazione</h3>
              <p>
                La luce diventa <b className="luce azzurra">azzurra</b>. Se era già stata configurata, tieni premuto
                il tasto BOOT per 3 secondi finché la luce diventa <b className="luce viola">viola</b>, poi lascialo.
              </p>
              <p className="passo-nota">Non oltre 10 secondi: con la luce <b className="luce rossa">rossa</b> la stazione cancella tutto.</p>
            </div>
          </li>

          <li className="passo">
            <span className="passo-numero">2</span>
            <div className="passo-corpo">
              <h3><IconaSegnale dimensione={18} /> Collegati al suo Wi-Fi</h3>
              <p>Dal telefono, collegati alla rete <code className="codice-chiaro">Stazione_Meteo_....</code> (password indicata sulla stazione).</p>
            </div>
          </li>

          <li className="passo">
            <span className="passo-numero">3</span>
            <div className="passo-corpo">
              <h3><IconaChiave dimensione={18} /> Inserisci i dati del server</h3>
              <p>Nella pagina che si apre, inserisci il Wi-Fi della tua azienda con la sua password, e poi:</p>
              <div className="da-copiare">
                <span>Indirizzo del server</span>
                <code>{indirizzoServer}</code>
                <button type="button" className="piccolo" onClick={() => copia(indirizzoServer, 'indirizzo')}>
                  {copiato === 'indirizzo' ? <><IconaOk dimensione={15} /> Copiato</> : <><IconaCopia dimensione={15} /> Copia</>}
                </button>
              </div>
              <div className="da-copiare">
                <span>La tua chiave</span>
                <code>{utente.chiaveUtenteStazioni}</code>
                <button type="button" className="piccolo" onClick={() => copia(utente.chiaveUtenteStazioni, 'chiave')}>
                  {copiato === 'chiave' ? <><IconaOk dimensione={15} /> Copiata</> : <><IconaCopia dimensione={15} /> Copia</>}
                </button>
              </div>
            </div>
          </li>

          <li className="passo">
            <span className="passo-numero">4</span>
            <div className="passo-corpo">
              <h3><IconaFreccia dimensione={18} /> Torna su questa pagina</h3>
              <p>
                Per 1-2 minuti il telefono sarà senza internet: è normale. Se non la usi per 10 minuti,
                la configurazione della stazione si chiude da sola.
              </p>
            </div>
          </li>
        </ol>

        {/* Pannello di ricerca: radar animato */}
        <aside className="pannello ricerca">
          <div className="radar" aria-hidden="true">
            <span className="radar-fascio" />
            <span className="radar-anello r1" />
            <span className="radar-anello r2" />
            <span className="radar-centro"><IconaStazione dimensione={22} /></span>
          </div>
          <h3>In attesa della stazione…</h3>
          <p>La pagina controlla da sola ogni 5 secondi. Appena la stazione si collega, comparirà qui.</p>
          <span className="ricerca-tentativi">{tentativi} controll{tentativi === 1 ? 'o' : 'i'} eseguit{tentativi === 1 ? 'o' : 'i'}</span>

          {/* dopo 10 minuti senza risposta suggeriamo cosa controllare */}
          {tentativi >= 120 && (
            <p className="messaggio-errore">
              <IconaAllarme dimensione={18} /> La stazione non arriva? Controlla la password del Wi-Fi della tua azienda e riprova dal punto 1.
            </p>
          )}
          {errore && <p className="messaggio-errore">{errore}</p>}
        </aside>
      </div>
    </>
  )
}

export default AggiungiStazione
