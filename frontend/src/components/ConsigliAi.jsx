// I consigli dell'AI per una stazione (requisiti FE-6 e AI-3), stanno sotto i grafici.
// I dati se li chiede da solo, come GraficoStorico: la pagina gli passa solo l'id.
// Ogni consiglio si vede insieme ai dati su cui si basa, come avevamo promesso nello stato dell'arte
import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router'
import { caricaSuggerimenti, chiediConsiglio, caricaRichiesteAi } from '../api.js'
import { valore, orarioItaliano } from '../logica/testi.js'
import { IconaAi, IconaFreccia } from './Icone.jsx'
import './ConsigliAi.css'

// il testo da far vedere per l'urgenza che decide l'AI (nel JSON arriva in maiuscolo)
const testiUrgenza = {
  INFO: 'Informazione',
  ATTENZIONE: 'Attenzione',
  PERICOLO: 'Pericolo',
}

// quali dati usati far vedere, con nome e unità. campo è il nome che hanno dentro parametriPassati
const datiDaMostrare = [
  { campo: 'umiditaSuolo', nome: 'umidità suolo', unita: '%' },
  { campo: 'temperaturaAria', nome: 'temp. aria', unita: ' °C' },
  { campo: 'temperaturaSuolo', nome: 'temp. suolo', unita: ' °C' },
  { campo: 'umiditaAria', nome: 'umidità aria', unita: '%' },
  { campo: 'phSuolo', nome: 'pH', unita: '' },
  { campo: 'ecSuolo', nome: 'EC', unita: ' µS/cm' },
  // la pioggia la passiamo all'AI solo da fine dicembre, i consigli più vecchi non ce l'hanno (vedi il filtro più sotto)
  { campo: 'pioggia24hMm', nome: 'pioggia 24 h', unita: ' mm' },
  { campo: 'pioggiaForzaMax', nome: 'ora più forte', unita: ' mm/h' },
  { campo: 'pioggia7gMm', nome: 'pioggia 7 giorni', unita: ' mm' },
]

// parametriPassati arriva come testo con dentro un JSON, tipo '{"umiditaSuolo":12, ...}'.
// JSON.parse lo riapre e lo trasforma in un oggetto JavaScript.
// Se il testo è rovinato JSON.parse lancia un errore, e allora non facciamo vedere i dati (null)
// invece di far saltare tutta la pagina
function leggiDatiUsati(parametriPassati) {
  try {
    return JSON.parse(parametriPassati)
  } catch {
    return null
  }
}

// i consigli di prima, degli ultimi 7 giorni.
// slice(1) prende tutti tranne il primo, perché l'ultimo consiglio si vede già per intero sopra l'elenco.
// getTime() e Date.now() sono in millisecondi, quindi 7 giorni sono 7 × 24 × 60 × 60 × 1000
function precedentiDellaSettimana(consigli) {
  const setteGiorniFa = Date.now() - 7 * 24 * 60 * 60 * 1000
  return consigli.slice(1).filter((c) => new Date(c.dataCreazione).getTime() >= setteGiorniFa)
}

// il testo del consiglio e i dati che l'AI aveva davanti (come promesso nello stato dell'arte).
// lo usiamo due volte, per l'ultimo consiglio e per quelli dell'elenco
function CorpoConsiglio({ consiglio }) {
  const datiUsati = leggiDatiUsati(consiglio.parametriPassati)
  return (
    <>
      <p className="consiglio-testo">{consiglio.testo}</p>
      {datiUsati && (
        <div className="consiglio-dati">
          <span className="consiglio-dati-titolo">Dati analizzati</span>
          <div>
            {/* filter tiene solo i dati che quel consiglio ha davvero (i vecchi non hanno la pioggia), così niente trattini inutili */}
            {datiDaMostrare.filter((d) => d.campo in datiUsati).map((d) => (
              <span key={d.campo}>{d.nome} <strong>{valore(datiUsati[d.campo], d.unita)}</strong></span>
            ))}
          </div>
        </div>
      )}
    </>
  )
}

// la prop offline è true se la stazione non si fa sentire (la pagina lo sa da carta.offline).
// in quel caso niente analisi, perché l'AI lavorerebbe su dati vecchi
function ConsigliAi({ idStazione, offline }) {
  const [consigli, setConsigli] = useState(null)   // null finché non arrivano
  const [errore, setErrore] = useState('')
  // lo stato del bottone "Chiedi un consiglio"
  const [inAttesa, setInAttesa] = useState(false)          // true mentre aspettiamo Gemini
  const [erroreRichiesta, setErroreRichiesta] = useState('') // il messaggio sotto il bottone
  const [richieste, setRichieste] = useState(null)         // il contatore { rimaste, limite }, null finché non arriva
  const vaiA = useNavigate()

  // come in GraficoStorico: chiedo i consigli all'inizio e quando cambia la stazione
  useEffect(() => {
    let annullata = false
    async function carica() {
      try {
        const dati = await caricaSuggerimenti(idStazione)
        if (!annullata) {
          setConsigli(dati)
        }
      } catch (e) {
        if (!annullata) {
          // 401 vuol dire sessione scaduta (magari Render si è riavviato), quindi al login come fanno le pagine
          if (e.stato === 401) vaiA('/login')
          else setErrore(e.message)
        }
      }
      // il contatore lo chiedo dopo e a parte, così se fallisce i consigli si vedono lo stesso
      // (manca solo la scritta "ti restano N"). Per questo il catch è vuoto
      try {
        const contatore = await caricaRichiesteAi(idStazione)
        if (!annullata) {
          setRichieste(contatore)
        }
      } catch {
        // non facciamo niente, anche senza contatore il bottone funziona (il limite lo controlla il backend)
      }
    }
    carica()
    return () => {
      annullata = true
    }
  }, [idStazione, vaiA])

  // quando si clicca il bottone: chiede un consiglio nuovo e, se arriva, lo mette in cima all'elenco
  async function chiedi() {
    setInAttesa(true)        // il bottone si spegne e cambia testo
    setErroreRichiesta('')   // tolgo il messaggio del tentativo di prima
    try {
      const nuovo = await chiediConsiglio(idStazione)

      // se Gemini non risponde il backend ci rimanda un consiglio vecchio (con un id che è già nell'elenco)
      // oppure uno di ripiego senza id. In tutti e due i casi non è un consiglio nuovo.
      // .some() risponde true se almeno un elemento rispetta la condizione
      const giaPresente = consigli.some((c) => c.idSuggerimento === nuovo.idSuggerimento)
      if (!nuovo.idSuggerimento || giaPresente) {
        setErroreRichiesta("L'AI non è raggiungibile in questo momento. Riprova più tardi.")
      } else {
        // [nuovo, ...consigli] crea un array nuovo col consiglio nuovo davanti e poi tutti i vecchi.
        // deve essere un array nuovo perché React ridisegna solo se gli passiamo un valore diverso
        setConsigli([nuovo, ...consigli])
      }
    } catch (e) {
      // e.stato è il codice HTTP che mette ErroreApi in api.js
      if (e.stato === 401) {
        vaiA('/login')
        return   // cambiamo pagina, è inutile aggiornare il contatore qui sotto (il finally parte lo stesso)
      } else if (e.stato === 429) {
        setErroreRichiesta('Hai finito le richieste di oggi. Riprova domani.')
      } else if (e.stato === 400) {
        setErroreRichiesta('La stazione non ha ancora inviato misure.')
      } else {
        setErroreRichiesta(e.message)
      }
    } finally {
      // il finally parte sempre, sia se va bene sia se va male, e riaccende il bottone
      setInAttesa(false)
    }

    // dopo ogni tentativo richiedo il contatore al backend invece di fare meno 1 qui,
    // perché se Gemini non ha risposto la richiesta non è stata usata, e questo lo sa solo il backend
    try {
      setRichieste(await caricaRichiesteAi(idStazione))
    } catch {
      // non facciamo niente, resta il numero di prima
    }
  }

  // il bottone è spento se stiamo aspettando, se l'elenco non è arrivato, se la stazione è offline
  // o se le richieste di oggi sono finite. Con richieste !== null && ... controlliamo solo se il contatore c'è
  const finite = richieste !== null && richieste.rimaste === 0
  const spento = inAttesa || consigli === null || offline || finite

  // la scritta vicino al bottone: una sola, scelta in ordine di importanza
  let avviso = ''
  if (offline) {
    avviso = 'Stazione offline: nessun dato recente da analizzare.'
  } else if (finite) {
    avviso = 'Hai finito le richieste di oggi.'
  } else if (richieste !== null) {
    avviso = `Ti restano ${richieste.rimaste} richieste su ${richieste.limite} oggi.`
  }

  // l'ultimo consiglio si vede per intero anche se ha più di 7 giorni.
  // l'elenco arriva già dal più recente (l'ordine lo decide il backend), quindi l'ultimo è il primo.
  // slice(0, 1) crea un array nuovo con solo il primo elemento (dalla posizione 0 fino alla 1 esclusa)
  const daMostrare = consigli === null ? [] : consigli.slice(0, 1)
  const precedenti = consigli === null ? [] : precedentiDellaSettimana(consigli)

  return (
    <section className="pannello consigli-ai">
      <div className="consigli-testa">
        <span className="consigli-icona"><IconaAi dimensione={22} /></span>
        <div>
          <h2>Assistente agronomico</h2>
          <p>Analisi AI delle ultime misure</p>
        </div>
      </div>

      {/* L'ultimo consiglio (o i messaggi di stato) */}
      {errore && <p className="messaggio-errore">{errore}</p>}
      {!errore && consigli === null && <div className="scheletro" style={{ height: 140 }} />}
      {!errore && consigli !== null && consigli.length === 0 && (
        <div className="consigli-vuoto">
          <IconaAi dimensione={26} />
          <p>Ancora nessun consiglio: l'AI interviene da sola quando un valore esce dalle soglie, oppure puoi chiederne uno.</p>
        </div>
      )}

      {!errore && daMostrare.map((c) => (
        <article key={c.idSuggerimento} className={`consiglio urgenza-${c.urgenza.toLowerCase()}`}>
          <div className="consiglio-info">
            <span className="consiglio-urgenza">{testiUrgenza[c.urgenza] ?? c.urgenza}</span>
            <span>{c.tipoAnalisi === 'MANUALE' ? 'Richiesto da te' : 'Automatico'} · {orarioItaliano(c.dataCreazione)}</span>
          </div>
          <h4>{c.titolo}</h4>
          <CorpoConsiglio consiglio={c} />
        </article>
      ))}

      {/* Bottone e contatore delle richieste di oggi */}
      <div className="consigli-azione">
        <button onClick={chiedi} disabled={spento}>
          {inAttesa ? <><span className="rotella" /> Analisi in corso…</> : <><IconaAi dimensione={18} /> Chiedi un nuovo consiglio</>}
        </button>
        {/* il contatore delle richieste rimaste, la barretta si svuota man mano che si usano */}
        {richieste !== null && !offline && (
          <div className="contatore" title={avviso}>
            <span className="contatore-barra">
              <span style={{ width: `${(richieste.rimaste / richieste.limite) * 100}%` }} />
            </span>
            <span>{richieste.rimaste}/{richieste.limite} oggi</span>
          </div>
        )}
      </div>
      {avviso && (offline || finite) && <p className="consigli-avviso">{avviso}</p>}
      {erroreRichiesta && <p className="messaggio-errore">{erroreRichiesta}</p>}

      {/* i consigli di prima. <details> è un elemento HTML che si apre e si chiude da solo:
          <summary> è la riga sempre visibile, il resto compare al clic. Non serve nessuno useState. */}
      {!errore && precedenti.length > 0 && (
        <div className="consigli-precedenti">
          <h3>Ultimi 7 giorni <span>{precedenti.length}</span></h3>
          <ul>
            {precedenti.map((c) => (
              <li key={c.idSuggerimento}>
                <details className={`precedente urgenza-${c.urgenza.toLowerCase()}`}>
                  <summary>
                    <IconaFreccia dimensione={14} />
                    <span className="precedente-testo">
                      <strong>{c.titolo}</strong>
                      <span>{c.tipoAnalisi === 'MANUALE' ? 'Richiesto da te' : 'Automatico'} · {orarioItaliano(c.dataCreazione)}</span>
                    </span>
                    <span className="consiglio-urgenza">{testiUrgenza[c.urgenza] ?? c.urgenza}</span>
                  </summary>
                  <CorpoConsiglio consiglio={c} />
                </details>
              </li>
            ))}
          </ul>
        </div>
      )}
    </section>
  )
}

export default ConsigliAi
