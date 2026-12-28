// Consigli dell'AI di una stazione (requisiti FE-6 e AI-3), sotto i grafici.
// Il componente chiede i dati da solo, come GraficoStorico: la pagina gli passa solo l'id.
// Ogni consiglio è mostrato con i DATI su cui si basa (promessa dello stato dell'arte).
import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router'
import { caricaSuggerimenti, chiediConsiglio, caricaRichiesteAi } from '../api.js'
import { valore, orarioItaliano } from '../logica/testi.js'
import { IconaAi, IconaFreccia } from './Icone.jsx'
import './ConsigliAi.css'

// Testo da mostrare per l'urgenza decisa dall'AI (nel JSON arriva in maiuscolo)
const testiUrgenza = {
  INFO: 'Informazione',
  ATTENZIONE: 'Attenzione',
  PERICOLO: 'Pericolo',
}

// Quali dati usati mostrare, con nome e unità. "campo" = il nome dentro parametriPassati.
const datiDaMostrare = [
  { campo: 'umiditaSuolo', nome: 'umidità suolo', unita: '%' },
  { campo: 'temperaturaAria', nome: 'temp. aria', unita: ' °C' },
  { campo: 'temperaturaSuolo', nome: 'temp. suolo', unita: ' °C' },
  { campo: 'umiditaAria', nome: 'umidità aria', unita: '%' },
  { campo: 'phSuolo', nome: 'pH', unita: '' },
  { campo: 'ecSuolo', nome: 'EC', unita: ' µS/cm' },
  // pioggia: passata all'AI dal 28/12, i consigli più vecchi non ce l'hanno (vedi il filtro più sotto)
  { campo: 'pioggia24hMm', nome: 'pioggia 24 h', unita: ' mm' },
  { campo: 'pioggiaForzaMax', nome: 'ora più forte', unita: ' mm/h' },
  { campo: 'pioggia7gMm', nome: 'pioggia 7 giorni', unita: ' mm' },
]

// parametriPassati arriva come TESTO che contiene un JSON: '{"umiditaSuolo":12, ...}'.
// JSON.parse lo "riapre" e lo trasforma in un oggetto JavaScript.
// Se il testo è rovinato JSON.parse lancia un errore: in quel caso non mostriamo i dati (null)
// invece di far sparire tutta la pagina.
function leggiDatiUsati(parametriPassati) {
  try {
    return JSON.parse(parametriPassati)
  } catch {
    return null
  }
}

// I consigli PRECEDENTI degli ultimi 7 giorni.
// slice(1) = tutti tranne il primo: l'ultimo consiglio è già mostrato per intero sopra l'elenco.
// getTime() e Date.now() sono millisecondi: 7 giorni × 24 ore × 60 minuti × 60 secondi × 1000.
function precedentiDellaSettimana(consigli) {
  const setteGiorniFa = Date.now() - 7 * 24 * 60 * 60 * 1000
  return consigli.slice(1).filter((c) => new Date(c.dataCreazione).getTime() >= setteGiorniFa)
}

// Testo del consiglio + dati che l'AI aveva davanti (promessa dello stato dell'arte).
// Usato due volte: per l'ultimo consiglio e per quelli dell'elenco.
function CorpoConsiglio({ consiglio }) {
  const datiUsati = leggiDatiUsati(consiglio.parametriPassati)
  return (
    <>
      <p className="consiglio-testo">{consiglio.testo}</p>
      {datiUsati && (
        <div className="consiglio-dati">
          <span className="consiglio-dati-titolo">Dati analizzati</span>
          <div>
            {/* filter: solo i dati che quel consiglio ha davvero (i vecchi non hanno la pioggia, niente trattini inutili) */}
            {datiDaMostrare.filter((d) => d.campo in datiUsati).map((d) => (
              <span key={d.campo}>{d.nome} <strong>{valore(datiUsati[d.campo], d.unita)}</strong></span>
            ))}
          </div>
        </div>
      )}
    </>
  )
}

// offline = true se la stazione non si fa sentire (lo sa la pagina, da carta.offline):
// in quel caso niente analisi, perché l'AI lavorerebbe su dati vecchi.
function ConsigliAi({ idStazione, offline }) {
  const [consigli, setConsigli] = useState(null)   // null = non ancora arrivati
  const [errore, setErrore] = useState('')
  // Stato del bottone "Chiedi un consiglio":
  const [inAttesa, setInAttesa] = useState(false)          // true = stiamo aspettando Gemini
  const [erroreRichiesta, setErroreRichiesta] = useState('') // messaggio sotto il bottone
  const [richieste, setRichieste] = useState(null)         // contatore { rimaste, limite }; null = non arrivato
  const vaiA = useNavigate()

  // Stessa struttura di GraficoStorico: chiedo i consigli quando cambia la stazione.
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
          // 401 = sessione scaduta (es. Render riavviato): al login, come fanno le pagine
          if (e.stato === 401) vaiA('/login')
          else setErrore(e.message)
        }
      }
      // Il contatore lo chiedo DOPO e a parte: se fallisce, i consigli si vedono lo stesso
      // (manca solo la scritta "ti restano N"). Per questo il catch è vuoto.
      try {
        const contatore = await caricaRichiesteAi(idStazione)
        if (!annullata) {
          setRichieste(contatore)
        }
      } catch {
        // niente: senza contatore il bottone funziona comunque (il limite lo controlla il backend)
      }
    }
    carica()
    return () => {
      annullata = true
    }
  }, [idStazione, vaiA])

  // Clic sul bottone: chiede un consiglio nuovo e, se arriva, lo mette in cima all'elenco.
  async function chiedi() {
    setInAttesa(true)        // il bottone si spegne e cambia testo
    setErroreRichiesta('')   // tolgo il messaggio di un tentativo precedente
    try {
      const nuovo = await chiediConsiglio(idStazione)

      // Se Gemini non risponde, il backend ci rimanda un consiglio VECCHIO (id già nell'elenco)
      // oppure uno di ripiego SENZA id. In tutti e due i casi non è un consiglio nuovo.
      // .some() = "almeno un elemento soddisfa la condizione?" → true / false
      const giaPresente = consigli.some((c) => c.idSuggerimento === nuovo.idSuggerimento)
      if (!nuovo.idSuggerimento || giaPresente) {
        setErroreRichiesta("L'AI non è raggiungibile in questo momento. Riprova più tardi.")
      } else {
        // [nuovo, ...consigli] = un array NUOVO con il consiglio nuovo davanti e poi tutti i vecchi.
        // Serve un array nuovo: React ridisegna solo se gli passiamo un valore diverso.
        setConsigli([nuovo, ...consigli])
      }
    } catch (e) {
      // e.stato = il codice HTTP messo da ErroreApi in api.js
      if (e.stato === 401) {
        vaiA('/login')
        return   // si cambia pagina: inutile aggiornare il contatore qui sotto (il finally parte lo stesso)
      } else if (e.stato === 429) {
        setErroreRichiesta('Hai finito le richieste di oggi. Riprova domani.')
      } else if (e.stato === 400) {
        setErroreRichiesta('La stazione non ha ancora inviato misure.')
      } else {
        setErroreRichiesta(e.message)
      }
    } finally {
      // finally = eseguito SEMPRE, sia se va bene sia se va male: il bottone si riaccende.
      setInAttesa(false)
    }

    // Dopo ogni tentativo richiedo il contatore al backend invece di fare "meno 1" qui:
    // se Gemini non ha risposto la richiesta NON è stata consumata, e solo il backend lo sa.
    try {
      setRichieste(await caricaRichiesteAi(idStazione))
    } catch {
      // niente: resta il numero di prima
    }
  }

  // Il bottone è spento se: stiamo aspettando, l'elenco non è arrivato, la stazione è offline,
  // oppure le richieste di oggi sono finite. richieste !== null && ... = controllo solo se il contatore c'è.
  const finite = richieste !== null && richieste.rimaste === 0
  const spento = inAttesa || consigli === null || offline || finite

  // La scritta accanto al bottone: una sola, scelta in ordine di importanza.
  let avviso = ''
  if (offline) {
    avviso = 'Stazione offline: nessun dato recente da analizzare.'
  } else if (finite) {
    avviso = 'Hai finito le richieste di oggi.'
  } else if (richieste !== null) {
    avviso = `Ti restano ${richieste.rimaste} richieste su ${richieste.limite} oggi.`
  }

  // L'ultimo consiglio si vede per intero, anche se è più vecchio di 7 giorni.
  // L'elenco arriva già dal più recente (ordine deciso dal backend), quindi l'ultimo è il primo:
  // slice(0, 1) = un array NUOVO con solo il primo elemento (dalla posizione 0 fino alla 1 esclusa).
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
        {/* Contatore delle richieste rimaste: la barretta si svuota man mano che si usano */}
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

      {/* Consigli precedenti. <details> è un elemento HTML che si apre e si chiude DA SOLO:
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
