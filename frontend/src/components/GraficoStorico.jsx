// Grafici dello storico di una stazione (requisito FE-5), disegnati con Recharts.
// In alto due file di bottoni: le SCHEDE (quale grafico) e i PERIODI (24 ore / 7 giorni / 30 giorni).
// Il componente chiede i dati da solo: la pagina gli passa l'id della stazione e le sue colture (per le soglie).
import { useEffect, useState } from 'react'
import {
  ResponsiveContainer, ComposedChart, Line, Bar, XAxis, YAxis,
  CartesianGrid, Tooltip, Legend, ReferenceLine,
} from 'recharts'
import { caricaMisure } from '../api.js'
import { sogliaComune } from '../logica/soglie.js'
import { scaricaCsv } from '../logica/csv.js'
import './GraficoStorico.css'

// ELENCO DEI GRAFICI: uno per scheda. Aggiungere un grafico = aggiungere un oggetto qui.
//   serie  = le linee (o barre) da disegnare: "campo" è il nome del campo nel JSON del backend
//   soglie = (facoltativo) come leggere min e max dalla coltura → linee tratteggiate
const grafici = [
  {
    titolo: 'Umidità suolo', unita: '%',
    serie: [{ campo: 'umiditaSuolo', nome: 'Umidità suolo', colore: '#2e7d32' }],
    soglie: (c) => [c.umidSuoloMin, c.umidSuoloMax],
  },
  {
    titolo: 'Temperatura', unita: '°C',
    serie: [
      { campo: 'temperaturaAria', nome: 'Aria', colore: '#e65100' },
      { campo: 'temperaturaSuolo', nome: 'Suolo', colore: '#6d4c41' },
    ],
    soglie: (c) => [c.tempAriaMin, c.tempAriaMax],   // le soglie della coltura sono per l'ARIA
  },
  {
    titolo: 'Pioggia', unita: 'mm',
    serie: [{ campo: 'pioggiaMm', nome: 'Pioggia', colore: '#1565c0', barre: true }],
  },
  {
    titolo: 'Umidità aria', unita: '%',
    serie: [{ campo: 'umiditaAria', nome: 'Umidità aria', colore: '#00838f' }],
  },
  {
    titolo: 'pH', unita: '',
    serie: [{ campo: 'phSuolo', nome: 'pH', colore: '#6a1b9a' }],
    soglie: (c) => [c.phMin, c.phMax],
  },
  {
    titolo: 'Nutrienti (indicativi)', unita: 'mg/kg',
    serie: [
      { campo: 'azoto', nome: 'Azoto (N)', colore: '#2e7d32' },
      { campo: 'fosforo', nome: 'Fosforo (P)', colore: '#f9a825' },
      { campo: 'potassio', nome: 'Potassio (K)', colore: '#c62828' },
    ],
  },
]

// I tre periodi: il valore da mandare al backend → il testo del bottone
const periodi = { '24h': '24 ore', '7g': '7 giorni', '30g': '30 giorni' }

// Quanti giorni di storico servono per ogni periodo: si confrontano con giorniStorico del piano
// (Free = 7 → "30 giorni" spento; Pro = 30 → tutti accesi).
const giorniDelPeriodo = { '24h': 1, '7g': 7, '30g': 30 }

// La frase per chi non ha il periodo nel piano: compare passando il mouse sul bottone (e in caso di 403)
const FRASE_PRO = 'Passa al piano Pro per vedere il grafico a 30 giorni'

// Orario del JSON (UTC) → "16:00" in ora italiana (per le 24 ore)
function ora(orarioUtc) {
  return new Date(orarioUtc).toLocaleTimeString('it-IT', {
    timeZone: 'Europe/Rome', hour: '2-digit', minute: '2-digit',
  })
}

// Orario del JSON (UTC) → "26 nov" (per 7 e 30 giorni, dove ogni punto è un giorno)
function giorno(orarioUtc) {
  return new Date(orarioUtc).toLocaleDateString('it-IT', {
    timeZone: 'Europe/Rome', day: 'numeric', month: 'short',
  })
}

// sogliaComune (le linee tratteggiate con più colture) ora sta in logica/soglie.js,
// perché la usano anche i tachimetri.

// giorniStorico = quanti giorni permette il piano dell'utente (undefined = non lo sappiamo ancora:
// allora non spegniamo niente e, se serve, ci pensa il backend con il 403).
// nomeStazione = serve solo al nome del file CSV
function GraficoStorico({ idStazione, nomeStazione, colture, giorniStorico }) {
  const [punti, setPunti] = useState(null)
  const [errore, setErrore] = useState('')
  const [periodo, setPeriodo] = useState('24h')   // quale bottone del periodo è scelto
  const [scheda, setScheda] = useState(0)         // quale grafico: posizione nell'array "grafici"

  // Come prima, ma ora tra le dipendenze c'è anche "periodo":
  // quando l'utente clicca "7 giorni", setPeriodo cambia periodo → React riesegue questa funzione.
  useEffect(() => {
    // Se l'utente clicca due bottoni in fretta partono due richieste: la risposta della PRIMA
    // potrebbe arrivare DOPO e mostrare il periodo sbagliato. "annullata" serve a ignorarla.
    let annullata = false
    async function carica() {
      try {
        const dati = await caricaMisure(idStazione, periodo)
        if (!annullata) {
          setPunti(dati)
        }
      } catch (e) {
        if (!annullata) {
          // 403 = il periodo non è incluso nel piano (il bottone è spento, ma il backend controlla comunque)
          setErrore(e.stato === 403 ? FRASE_PRO : e.message)
        }
      }
    }
    carica()
    // La funzione restituita la chiama React PRIMA di rieseguire l'effetto (cioè al clic
    // successivo) o quando il grafico sparisce: segna la vecchia richiesta come da ignorare (cioè annullata==true)
    return () => {
      annullata = true
    }
  }, [idStazione, periodo]) //chiede i dati al backend quando cambia il periodo o la stazione

  // Clic su un bottone del periodo.
  function cambiaPeriodo(valore) {
    // Stesso periodo già scelto: non parte nessuna richiesta, quindi non tocchiamo niente
    // (altrimenti resterebbe "Caricamento…" per sempre).
    if (valore === periodo) {
      return
    }
    // Periodo non incluso nel piano (bottone "bloccato"): il clic non fa niente
    if (nonIncluso(valore)) {
      return
    }
    setErrore('')      // dimentica l'errore di prima, altrimenti il grafico non ricompare più
    setPunti(null)     // butta i punti vecchi: compare "Caricamento…" invece del periodo precedente
    setPeriodo(valore) // fa ripartire lo useEffect qui sopra, che chiede i dati nuovi
  }

  // true se il piano NON include quel periodo (es. Free: '30g' → 30 > 7 → true → bottone spento).
  // Se giorniStorico non lo sappiamo (undefined) → false: bottone acceso.
  function nonIncluso(valore) {
    return giorniStorico !== undefined && giorniDelPeriodo[valore] > giorniStorico
  }

  // Il grafico della scheda scelta e le sue soglie (null se non ne ha)
  const grafico = grafici[scheda]
  const soglia = sogliaComune(colture, grafico.soglie)

  // Sotto il grafico: ore per le 24 ore, date per 7 e 30 giorni
  const formatoAsse = periodo === '24h' ? ora : giorno

  // Limiti dell'asse verticale.
  // Barre (pioggia): da 0 a un numero intero (es. 2.5 mm → 0–3), così le tacche sono 0, 1, 2, 3
  //   e non 0.65, 1.3... ; Math.max(1, ...) evita un asse 0–0 quando non piove mai.
  // Linee: 'auto' = li sceglie Recharts guardando i valori, così una salita da 15 a 33 si vede bene.
  const aBarre = grafico.serie.some((s) => s.barre)
  const limitiAsse = aBarre ? [0, (massimo) => Math.max(1, Math.ceil(massimo))] : ['auto', 'auto']

  return (
    <div className="grafico-storico">
      <h3>Storico</h3>

      {/* Schede: un bottone per grafico. i = posizione nell'array (0, 1, 2...).
          La classe "scelto" evidenzia il bottone attivo. */}
      <div className="grafico-bottoni">
        {grafici.map((g, i) => (
          <button key={g.titolo} className={i === scheda ? 'scelto' : ''} onClick={() => setScheda(i)}>
            {g.titolo}
          </button>
        ))}
      </div>

      {/* Riga dei periodi: a sinistra i periodi, a destra "Scarica CSV" (vedi .grafico-riga-periodi nel CSS) */}
      <div className="grafico-riga-periodi">
        {/* Periodi. Object.entries trasforma l'oggetto "periodi" in coppie [valore, testo]:
            [['24h', '24 ore'], ['7g', '7 giorni'], ['30g', '30 giorni']] */}
        <div className="grafico-bottoni">
          {Object.entries(periodi).map(([valore, testo]) => (
            // Periodo non incluso nel piano: classe "bloccato" (sbiadito, vedi CSS) e "title" =
            // la scritta che il browser mostra quando il mouse resta fermo sul bottone.
            // Niente "disabled": su un bottone disabled alcuni browser non mostrano il title.
            // Il clic lo ignora cambiaPeriodo. aria-disabled dice ai lettori di schermo che è spento.
            <button
              key={valore}
              className={valore === periodo ? 'scelto' : nonIncluso(valore) ? 'bloccato' : ''}
              onClick={() => cambiaPeriodo(valore)}
              title={nonIncluso(valore) ? FRASE_PRO : undefined}
              aria-disabled={nonIncluso(valore)}
            >
              {testo}
            </button>
          ))}
        </div>

        {/* Esportazione (FE-9): tutti i valori del periodo scelto, gli stessi punti del grafico.
            Spento finché i punti non sono arrivati o se non ce ne sono (file vuoto inutile).
            Nome del file: "Oliveto di prova - 7 giorni.csv" (periodi[periodo] = il testo del bottone). */}
        <button
          type="button"
          onClick={() => scaricaCsv(punti, periodo === '24h', `${nomeStazione} - ${periodi[periodo]}.csv`)}
          disabled={!punti || punti.length === 0}
        >
          Scarica CSV
        </button>
      </div>

      {/* 7 e 30 giorni: ogni punto è la MEDIA di un giorno (pioggia = totale del giorno) */}
      {periodo !== '24h' && <p className="grafico-nota">Medie giornaliere (pioggia: totale del giorno)</p>}

      {/* Tre casi prima del grafico: errore, caricamento, nessun dato */}
      {errore && <p className="messaggio-errore">{errore}</p>}    {/* se l'errore c'è, mostra l'errore */}
      {!errore && punti === null && <p>Caricamento del grafico…</p>}    {/* se l'errore non c'è ma i dati sono null, mostra la scritta di caricamento dati*/}
      {!errore && punti !== null && punti.length === 0 && <p>Nessuna misura in questo periodo.</p>}   {/* se l'errore non c'è, i dati non sono null, ma non ci sono, cioè lenght=0, mostra messaggio di assenza dati */}

      {!errore && punti !== null && punti.length > 0 && (
        <ResponsiveContainer width="100%" height={280}>   
          {/* ComposedChart = grafico che accetta sia linee sia barre (la pioggia è a barre) */}
          <ComposedChart data={punti}>
            <CartesianGrid strokeDasharray="3 3" />
            {/* tickMargin = spazio tra l'asse e le date, così la prima non tocca il numero dell'asse verticale */}
            <XAxis dataKey="orario" tickFormatter={formatoAsse} tickMargin={8} />
            {/* allowDecimals: per le barre solo tacche intere (0, 1, 2, 3 mm), altrimenti Recharts
                divide l'asse in 4 parti uguali e scrive 0.75, 2.25... */}
            <YAxis domain={limitiAsse} allowDecimals={!aBarre}
                   unit={grafico.unita ? ` ${grafico.unita}` : ''} width={70} />
            <Tooltip
              labelFormatter={formatoAsse}
              formatter={(v) => (v === null ? 'n.d.' : `${v} ${grafico.unita}`)}
            />
            {/* La legenda (i nomi colorati) serve solo se ci sono più linee */}
            {grafico.serie.length > 1 && <Legend />}

            {/* Linee tratteggiate del minimo e del massimo della coltura, calcolate con la funzione sogliaComune
                ifOverflow="extendDomain" = allarga l'asse se serve, così si vedono sempre.
                position = dove scrivere "min"/"max": a destra, appena SOPRA il minimo e appena
                SOTTO il massimo (cioè dentro la zona buona), così non si sovrappone alle date. */}
            {soglia && (
              <ReferenceLine y={soglia.min} stroke="#9e9e9e" strokeDasharray="6 4"
                             label={{ value: 'min', position: 'insideBottomRight', fill: '#757575' }}
                             ifOverflow="extendDomain" />
            )}
            {soglia && (
              <ReferenceLine y={soglia.max} stroke="#9e9e9e" strokeDasharray="6 4"
                             label={{ value: 'max', position: 'insideTopRight', fill: '#757575' }}
                             ifOverflow="extendDomain" />
            )}

            {/* Una linea (o una barra) per ogni serie del grafico scelto.
                name = il nome mostrato nel tooltip e nella legenda. */}
            {grafico.serie.map((s) =>
              s.barre ? (
                <Bar key={s.campo} dataKey={s.campo} name={s.nome} fill={s.colore} />
              ) : (
                <Line key={s.campo} dataKey={s.campo} name={s.nome} stroke={s.colore} strokeWidth={2} />
              ),
            )}
          </ComposedChart>
        </ResponsiveContainer>
      )}
    </div>
  )
}

export default GraficoStorico
