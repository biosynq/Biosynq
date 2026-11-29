// Consigli dell'AI di una stazione (requisiti FE-6 e AI-3), sotto i grafici.
// Il componente chiede i dati da solo, come GraficoStorico: la pagina gli passa solo l'id.
// Ogni consiglio è mostrato con i DATI su cui si basa (promessa dello stato dell'arte).
import { useEffect, useState } from 'react'
import { caricaSuggerimenti } from '../api.js'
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

function ConsigliAi({ idStazione }) {
  const [consigli, setConsigli] = useState(null)   // null = non ancora arrivati
  const [errore, setErrore] = useState('')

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
    }
    carica()
    return () => {
      annullata = true
    }
  }, [idStazione])

  return (
    <div className="consigli-ai">
      <h3>Consigli dell'AI</h3>

      {/* Stessi tre casi del grafico: errore, caricamento, nessun consiglio */}
      {errore && <p className="messaggio-errore">{errore}</p>}    {/* se c'è errore da messaggio di errore */}
      {!errore && consigli === null && <p>Caricamento dei consigli…</p>}    {/* se non c'è l'errore ma i consigli sono = null, mostra messaggio di caricamento */}
      {!errore && consigli !== null && consigli.length === 0 && (
        <p>Ancora nessun consiglio: l'AI interviene quando un valore esce dalle soglie.</p>
      )}    {/* se onn c'è errore e nessun consiglio, avverte che non ci sono consigli*/}

      {!errore && consigli !== null && consigli.map((c) => {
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
