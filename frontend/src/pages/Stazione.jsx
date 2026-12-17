// Pagina di dettaglio di UNA stazione (es. /stazione/2): valori attuali e colture una per una.
// I dati arrivano dal backend: GET /api/v1/stazioni/{id} (vedi DettaglioStazioneDto).
// Tachimetri, grafici e consigli dell'AI sono componenti a parte (cartella components/).
import { useEffect, useState } from 'react'
import { useParams, useNavigate, Link } from 'react-router'
import { caricaDettaglio } from '../api.js'
import { etichette, valore, testoOffline, orarioItaliano } from '../logica/testi.js'
import { sogliaComune } from '../logica/soglie.js'
import Tachimetro from '../components/Tachimetro.jsx'
import GraficoStorico from '../components/GraficoStorico.jsx'
import ConsigliAi from '../components/ConsigliAi.jsx'
import './Stazione.css'

// utente = il profilo che arriva da App (serve solo a passare il piano ai grafici)
function Stazione({ utente }) {
  // useParams legge le parti variabili dell'indirizzo: per /stazione/2 → { id: '2' }
  const { id } = useParams()

  // Il JSON ricevuto: { carta, colture }. null = non è ancora arrivato.
  const [dettaglio, setDettaglio] = useState(null)

  // true se il backend ha risposto 404 (stazione inesistente o di un altro utente).
  const [nonTrovata, setNonTrovata] = useState(false)

  // Altri errori (es. "Server non raggiungibile"); '' = nessun errore.
  const [errore, setErrore] = useState('')

  const vaiA = useNavigate()

  // Come nella Home: chiedo i dati DOPO che la pagina è stata disegnata.
  // Qui tra le dipendenze c'è anche id: se l'indirizzo passa da /stazione/2 a /stazione/3
  // la richiesta riparte con il nuovo id.
  useEffect(() => {
    async function carica() {
      try {
        setDettaglio(await caricaDettaglio(id))
      } catch (e) {
        if (e.stato === 401) {
          vaiA('/login')        // non loggato → al login
        } else if (e.stato === 404) {
          setNonTrovata(true)   // stazione che non esiste o non è sua
        } else {
          setErrore(e.message)
        }
      }
    }
    carica()
  }, [id, vaiA])

  // Return anticipati, uno per situazione (come nella Home)
  if (nonTrovata) {
    return (
      <section>
        <h2>Stazione non trovata</h2>
        <Link to="/">Torna alle tue stazioni</Link>
      </section>
    )
  }

  if (errore) {
    return (
      <section>
        <Link to="/">← Tutte le stazioni</Link>
        <p className="messaggio-errore">{errore}</p>
      </section>
    )
  }

  if (dettaglio === null) {
    return <p>Caricamento…</p>
  }

  // Da qui in poi i dati ci sono. Variabili di comodo per scrivere meno nel JSX.
  const carta = dettaglio.carta
  const misura = carta.ultimaMisura   // null se la stazione non ha ancora mandato misure

  // Stesso ragionamento della carta: se è offline vince il grigio.
  const stato = carta.offline ? 'offline' : carta.stato.toLowerCase()

  // "Altri valori": SOLO quelli che non hanno un tachimetro (D7: ogni valore compare una volta sola).
  // Ognuno diventa un pezzo di testo, es. "umidità aria 64.3%"; nel JSX li uniamo con " · ".
  const altriValori = misura === null ? [] : [
    `temp. suolo ${valore(misura.temperaturaSuolo, ' °C')}`,
    `umidità aria ${valore(misura.umiditaAria, '%')}`,
    `EC ${valore(misura.ecSuolo, ' µS/cm')}`,
    `pioggia 24 h ${carta.pioggia24hMm} mm${carta.staPiovendo ? ' (sta piovendo)' : ''}`,
  ]

  // I 3 tachimetri: solo i valori che hanno un minimo e un massimo nelle colture.
  // sogliaComune = la zona che va bene per TUTTE le colture (la stessa dei grafici).
  const colture = dettaglio.colture
  const tachimetri = misura === null ? [] : [
    { nome: 'Umidità suolo', valore: misura.umiditaSuolo, unita: '%',
      soglia: sogliaComune(colture, (c) => [c.umidSuoloMin, c.umidSuoloMax]) },
    { nome: 'Temperatura aria', valore: misura.temperaturaAria, unita: ' °C',
      soglia: sogliaComune(colture, (c) => [c.tempAriaMin, c.tempAriaMax]) },
    { nome: 'pH', valore: misura.phSuolo, unita: '',
      soglia: sogliaComune(colture, (c) => [c.phMin, c.phMax]) },
  ]

  return (
    <section>
      <Link to="/">← Tutte le stazioni</Link>

      {/* Intestazione: nome, colore, campo e da quando sono i dati */}
      <div className={`stazione-testa stazione-${stato}`}>
        <span className="stazione-etichetta">{etichette[stato]}</span>
        {/* Nome a sinistra, "Modifica" a destra (vedi .stazione-titolo nel CSS) */}
        <div className="stazione-titolo">
          <h2>{carta.nome}</h2>
          <Link to={`/stazione/${id}/modifica`}>Modifica</Link>
        </div>
        <p className="stazione-secondario">
          {[carta.colture.join(', '), carta.nomeCampo].filter(Boolean).join(' · ')}
          {misura && ` · aggiornata il ${orarioItaliano(misura.dataRicezione)}`}
        </p>

        {/* Perché è di quel colore (come nella carta) */}
        {carta.offline && <p>{testoOffline(carta.ultimoContatto)}</p>}
        {!carta.offline && carta.causaStato && <p>{carta.causaStato}</p>}

        {/* Requisito FE-10: segnalare i malfunzionamenti. === false e non !misura.dhtOk:
            se il campo è null (informazione assente) non vogliamo dire "guasto". */}
        {misura && misura.dhtOk === false && <p>Sensore dell'aria non disponibile</p>}
        {misura && misura.npkOk === false && <p>Sonda del suolo non disponibile</p>}
      </div>

      {/* DUE COLONNE (D7): a sinistra valori e grafici, a destra l'AI.
          Le colonne le crea il CSS (.stazione-griglia); qui il JSX dice solo cosa va in quale colonna. */}
      <div className="stazione-griglia">

        {/* Colonna di sinistra */}
        <div>
          {misura === null ? (
            <p>Questa stazione non ha ancora inviato misure.</p>
          ) : (
            <>
              {/* Lo stesso componente usato 3 volte, come le carte della Home.
                  spento = stazione offline → tachimetri grigi (i valori sono vecchi, non attuali). */}
              <div className="stazione-tachimetri">
                {tachimetri.map((t) => (
                  <Tachimetro key={t.nome} nome={t.nome} valore={t.valore} unita={t.unita}
                    soglia={t.soglia} spento={carta.offline} />
                ))}
              </div>

              {/* join(' · ') unisce i pezzi in una sola riga: "temp. suolo 12.8 °C · umidità aria 64.3% · ..." */}
              <p className="stazione-altri-valori">
                <strong>Altri valori:</strong> {altriValori.join(' · ')}
              </p>
            </>
          )}

          {/* Grafici dello storico: il componente chiede da solo le misure al backend.
              Le colture gli servono per le linee tratteggiate di minimo e massimo,
              i giorni di storico del piano per spegnere i periodi non inclusi.
              ?. = "se utente o piano non ci sono, non dare errore: vale undefined". */}
          <GraficoStorico
            idStazione={id}
            nomeStazione={carta.nome}
            colture={dettaglio.colture}
            giorniStorico={utente?.piano?.giorniStorico}
          />

          {/* Nutrienti e colture stanno ANCHE LORO a sinistra, sotto i grafici: così la colonna di
              sinistra si allunga e non resta un buco quando il consiglio dell'AI è lungo. */}

          {/* Impegno dello stato dell'arte: NPK presentato come indicativo
              (la sonda li stima dalla conducibilità, non li misura davvero) */}
          {misura !== null && (
            <>
              <h3>Nutrienti (valori indicativi)</h3>
              <ul className="stazione-valori">
                <li><span>Azoto (N)</span><strong>{valore(misura.azoto, ' mg/kg')}</strong></li>
                <li><span>Fosforo (P)</span><strong>{valore(misura.fosforo, ' mg/kg')}</strong></li>
                <li><span>Potassio (K)</span><strong>{valore(misura.potassio, ' mg/kg')}</strong></li>
              </ul>
            </>
          )}

          {/* Le colture una per una (D4): ognuna con il suo colore, la causa e i valori ideali */}
          <h3>Colture</h3>
          <ul className="stazione-colture">
            {dettaglio.colture.map((c) => {
              // Senza misure non c'è un colore da mostrare: SCONOSCIUTO → "Stato non disponibile"
              const statoColtura = c.stato.toLowerCase()
              return (
                <li key={c.coltura.idColtura} className={`stazione-coltura stazione-${statoColtura}`}>
                  <strong>{c.coltura.nomeColtura}</strong>
                  <span className="stazione-etichetta">{etichette[statoColtura]}</span>
                  {c.causa && <p>{c.causa}</p>}
                  <p className="stazione-secondario">
                    Ideale: umidità suolo {c.coltura.umidSuoloMin}–{c.coltura.umidSuoloMax}%,
                    pH {c.coltura.phMin}–{c.coltura.phMax},
                    aria {c.coltura.tempAriaMin}–{c.coltura.tempAriaMax} °C
                  </p>
                </li>
              )
            })}
          </ul>
        </div>

        {/* Colonna di destra. <aside> = tag HTML per un contenuto "a lato" (come <nav>, non fa nulla da solo) */}
        <aside>
          {/* Consigli dell'AI: anche questo componente chiede da solo i dati al backend */}
          {/* offline: se la stazione non si fa sentire, il bottone "Chiedi un consiglio" è spento */}
          <ConsigliAi idStazione={id} offline={carta.offline} />
        </aside>
      </div>
    </section>
  )
}

export default Stazione
