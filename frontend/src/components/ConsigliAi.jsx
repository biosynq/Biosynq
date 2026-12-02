// Consigli dell'AI di una stazione (requisiti FE-6 e AI-3), sotto i grafici.
// Il componente chiede i dati da solo, come GraficoStorico: la pagina gli passa solo l'id.
// Ogni consiglio è mostrato con i DATI su cui si basa (promessa dello stato dell'arte).
import { useEffect, useState } from 'react'
import { caricaSuggerimenti, chiediConsiglio, caricaRichiesteAi } from '../api.js'
import { valore, orarioItaliano } from '../logica/testi.js'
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

// offline = true se la stazione non si fa sentire (lo sa la pagina, da carta.offline):
// in quel caso niente analisi, perché l'AI lavorerebbe su dati vecchi.
function ConsigliAi({ idStazione, offline }) {
  const [consigli, setConsigli] = useState(null)   // null = non ancora arrivati
  const [errore, setErrore] = useState('')
  // Stato del bottone "Chiedi un consiglio":
  const [inAttesa, setInAttesa] = useState(false)          // true = stiamo aspettando Gemini
  const [erroreRichiesta, setErroreRichiesta] = useState('') // messaggio sotto il bottone
  const [richieste, setRichieste] = useState(null)         // contatore { rimaste, limite }; null = non arrivato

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
          setErrore(e.message)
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
  }, [idStazione])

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
      if (e.stato === 429) {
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

  // Si mostra SOLO l'ultimo consiglio (deciso da Francesco il 2/12: i vecchi non servono all'agricoltore).
  // L'elenco arriva già dal più recente (ordine deciso dal backend).
  // slice(0, 1) = un array NUOVO con solo il primo elemento (dalla posizione 0 fino alla 1 esclusa).
  const daMostrare = consigli === null ? [] : consigli.slice(0, 1)

  return (
    <div className="consigli-ai">
      <h3>Consigli dell'AI</h3>

      {/* disabled = bottone spento (le condizioni sono in "spento", sopra). Il testo cambia con un ternario. */}
      <button onClick={chiedi} disabled={spento}>
        {inAttesa ? "L'AI sta analizzando…" : 'Chiedi un consiglio'}
      </button>
      {avviso && <p className="consigli-avviso">{avviso}</p>}
      {erroreRichiesta && <p className="messaggio-errore">{erroreRichiesta}</p>}

      {/* Stessi tre casi del grafico: errore, caricamento, nessun consiglio */}
      {errore && <p className="messaggio-errore">{errore}</p>}    {/* se c'è errore da messaggio di errore */}
      {!errore && consigli === null && <p>Caricamento dei consigli…</p>}    {/* se non c'è l'errore ma i consigli sono = null, mostra messaggio di caricamento */}
      {!errore && consigli !== null && consigli.length === 0 && (
        <p>Ancora nessun consiglio: l'AI interviene quando un valore esce dalle soglie.</p>
      )}    {/* se onn c'è errore e nessun consiglio, avverte che non ci sono consigli*/}

      {!errore && daMostrare.map((c) => {
        const datiUsati = leggiDatiUsati(c.parametriPassati)
        return (
          // La classe con l'urgenza in minuscolo colora il bordo (urgenza-attenzione, ...)
          <article key={c.idSuggerimento} className={`consiglio urgenza-${c.urgenza.toLowerCase()}`}>
            {/* Riga piccola in alto: urgenza · chi l'ha chiesto · quando */}
            <p className="consiglio-info">
              <strong>{testiUrgenza[c.urgenza] ?? c.urgenza}</strong>
              {' · '}
              {c.tipoAnalisi === 'MANUALE' ? 'richiesto da te' : 'automatico'}
              {' · '}
              {orarioItaliano(c.dataCreazione)}
            </p>

            <h4>{c.titolo}</h4>
            <p>{c.testo}</p>

            {/* I dati che l'AI aveva davanti. Ogni voce diventa "umidità suolo 12%";
                join(', ') le unisce in una sola riga separata da virgole. */}
            {datiUsati && (
              <p className="consiglio-dati">
                Dati usati:{' '}
                {datiDaMostrare.map((d) => `${d.nome} ${valore(datiUsati[d.campo], d.unita)}`).join(', ')}
              </p>
            )}
          </article>
        )
      })}
    </div>
  )
}

export default ConsigliAi
