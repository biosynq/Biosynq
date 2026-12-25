// Grafici dello storico di una stazione (requisito FE-5), disegnati con Recharts.
// In alto due file di bottoni: le SCHEDE (quale grafico) e i PERIODI (24 ore / 7 giorni / 30 giorni).
// Il componente chiede i dati da solo: la pagina gli passa l'id della stazione e le sue colture (per le soglie).
import { useEffect, useState } from 'react'
import { Link, useNavigate } from 'react-router'
import {
  ResponsiveContainer, ComposedChart, ReferenceArea, Bar, XAxis, YAxis,
  CartesianGrid, Tooltip, Legend, ReferenceLine, Area,
} from 'recharts'
import { IconaCalendario } from './Icone.jsx'
import { caricaMisure } from '../api.js'
import { sogliaComune } from '../logica/soglie.js'
import { scaricaCsv } from '../logica/csv.js'
import './GraficoStorico.css'

// ELENCO DEI GRAFICI: uno per scheda. Aggiungere un grafico = aggiungere un oggetto qui.
//   serie  = le linee (o barre) da disegnare: "campo" è il nome del campo nel JSON del backend
//   soglie = (facoltativo) come leggere min e max dalla coltura → fascia verde della zona ideale
const grafici = [
  {
    titolo: 'Umidità suolo', unita: '%',
    serie: [{ campo: 'umiditaSuolo', nome: 'Umidità suolo', colore: '#059669' }],
    soglie: (c) => [c.umidSuoloMin, c.umidSuoloMax],
  },
  {
    titolo: 'Temperatura', unita: '°C',
    serie: [
      { campo: 'temperaturaAria', nome: 'Aria', colore: '#f59e0b' },
      { campo: 'temperaturaSuolo', nome: 'Suolo', colore: '#0f766e' },
    ],
    soglie: (c) => [c.tempAriaMin, c.tempAriaMax],   // le soglie della coltura sono per l'ARIA
  },
  {
    titolo: 'Pioggia', unita: 'mm',
    serie: [{ campo: 'pioggiaMm', nome: 'Pioggia', colore: '#0ea5e9', barre: true }],
  },
  {
    titolo: 'Umidità aria', unita: '%',
    serie: [{ campo: 'umiditaAria', nome: 'Umidità aria', colore: '#0284c7' }],
  },
  {
    titolo: 'pH', unita: '',
    serie: [{ campo: 'phSuolo', nome: 'pH', colore: '#14b8a6' }],
    soglie: (c) => [c.phMin, c.phMax],
  },
  {
    // valori indicativi: la sonda li stima dalla conducibilità, non li misura davvero
    titolo: 'Nutrienti (indicativi)', unita: 'mg/kg',
    serie: [
      { campo: 'azoto', nome: 'Azoto (N)', colore: '#059669' },
      { campo: 'fosforo', nome: 'Fosforo (P)', colore: '#0ea5e9' },
      { campo: 'potassio', nome: 'Potassio (K)', colore: '#0f766e' },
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

// giorniStorico = quanti giorni permette il piano (undefined = non lo sappiamo: non spegniamo niente)
// nomeStazione = serve solo al nome del file CSV
// ultimaRicezione = orario dell'ultima misura: se cambia ("Misura ora") il grafico richiede i punti
function GraficoStorico({ idStazione, nomeStazione, colture, giorniStorico, ultimaRicezione }) {
  // I punti del grafico: null = non ancora arrivati, [] = nessuna misura nel periodo
  const [punti, setPunti] = useState(null)
  const [errore, setErrore] = useState('')
  const [periodo, setPeriodo] = useState('24h')   // quale bottone del periodo è scelto
  const [scheda, setScheda] = useState(0)         // quale grafico: posizione nell'array "grafici"
  const vaiA = useNavigate()
  // true = l'utente ha toccato un periodo non incluso nel piano: sotto i bottoni compare l'avviso con il link ai piani
  const [avvisoPro, setAvvisoPro] = useState(false)

  // Chiede i punti al backend. Tra le dipendenze c'è "periodo":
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
          // 401 = sessione scaduta (es. Render riavviato): al login, come fanno le pagine
          // 403 = il periodo non è incluso nel piano
          if (e.stato === 401) vaiA('/login')
          else setErrore(e.stato === 403 ? FRASE_PRO : e.message)
        }
      }
    }
    carica()
    // La funzione restituita la chiama React PRIMA di rieseguire l'effetto (cioè al clic
    // successivo) o quando il grafico sparisce: segna la vecchia richiesta come da ignorare (cioè annullata==true)
    return () => {
      annullata = true
    }
  }, [idStazione, periodo, ultimaRicezione, vaiA]) //chiede i dati al backend quando cambia il periodo, la stazione o arriva una misura nuova

  // Clic su un bottone del periodo.
  function cambiaPeriodo(valore) {
    // Stesso periodo già scelto: non parte nessuna richiesta, quindi non tocchiamo niente
    // (altrimenti resterebbe "Caricamento…" per sempre).
    if (valore === periodo) {
      return
    }
    // Periodo non incluso nel piano (bottone "bloccato"): niente richiesta, ma compare l'avviso.
    // Prima il clic non faceva niente e la spiegazione si vedeva solo col mouse sopra (title):
    // su iPad e telefono il mouse non c'è, quindi l'utente non capiva cosa succedeva.
    if (nonIncluso(valore)) {
      setAvvisoPro(true)
      return
    }
    setAvvisoPro(false)
    setErrore('')      // dimentica l'errore di prima, altrimenti il grafico non ricompare più
    setPunti(null)     // butta i punti vecchi: compare "Caricamento…" invece del periodo precedente
    setPeriodo(valore) // fa ripartire lo useEffect qui sopra, che chiede i dati nuovi
  }

  // true se il piano NON include quel periodo (es. Free: '30g' → 30 > 7).
  // giorniStorico sconosciuto (undefined) → false: bottone acceso, ci pensa il backend col 403.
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
    <section className="pannello grafico-storico">
      <div className="pannello-testa grafico-testa">
        <div>
          <h2><span className="icona-tondo azzurro"><IconaCalendario dimensione={18} /></span>Andamento storico</h2>
          <p>
            {periodo === '24h' ? 'Una misura per punto' : 'Medie giornaliere (pioggia: totale del giorno)'}
            {soglia && ' · la fascia verde è la zona ideale'}
          </p>
        </div>
        <div className="grafico-comandi">
          {/* Periodi: tre bottoni uniti. Object.entries trasforma l'oggetto in coppie: [['24h', '24 ore'], ...].
              Un periodo fuori dal piano è "bloccato" (sbiadito, con il
              title "Passa al piano Pro"); niente disabled, così il browser mostra comunque il title. */}
          <div className="segmentato" role="group" aria-label="Periodo">
            {Object.entries(periodi).map(([valore, testo]) => (
              <button
                type="button"
                key={valore}
                className={valore === periodo ? 'scelto' : nonIncluso(valore) ? 'bloccato' : ''}
                onClick={() => cambiaPeriodo(valore)}
                title={nonIncluso(valore) ? FRASE_PRO : undefined}
                aria-disabled={nonIncluso(valore)}
              >
                {testo}
                {nonIncluso(valore) && <span className="etichetta-pro">PRO</span>}
              </button>
            ))}
          </div>

          {/* Esportazione (FE-9): gli stessi punti del grafico, spento finché non ci sono */}
          <button
            type="button"
            className="piccolo"
            onClick={() => scaricaCsv(punti, periodo === '24h', `${nomeStazione} - ${periodi[periodo]}.csv`)}
            disabled={!punti || punti.length === 0}
          >
            Scarica CSV
          </button>
        </div>
      </div>

      {/* Schede: un bottone per grafico. i = posizione nell'array (0, 1, 2...), "scelto" evidenzia quello attivo */}
      <div className="grafico-schede" role="tablist">
        {grafici.map((g, i) => (
          <button type="button" role="tab" aria-selected={i === scheda} key={g.titolo}
                  className={i === scheda ? 'scelto' : ''} onClick={() => setScheda(i)}>
            {g.titolo}
          </button>
        ))}
      </div>

      {/* Tre casi prima del grafico: errore, caricamento (rettangolo grigio), nessun dato */}
      {/* Tocco su un periodo bloccato: spiegazione + link alla pagina dei piani */}
      {avvisoPro && (
        <p className="avviso avviso-azzurro grafico-avviso-pro">
          Il grafico a 30 giorni è incluso nel piano Pro.&nbsp;<Link to="/piani">Vedi i piani</Link>
        </p>
      )}
      {errore && (
        <p className="messaggio-errore">
          {errore}
          {/* 403 dal backend (periodo fuori dal piano): anche qui il link ai piani */}
          {errore === FRASE_PRO && <>&nbsp;· <Link to="/piani">Vedi i piani</Link></>}
        </p>
      )}
      {!errore && punti === null && <div className="scheletro" style={{ height: 300 }} />}
      {!errore && punti !== null && punti.length === 0 && (
        <div className="grafico-vuoto">Nessuna misura in questo periodo.</div>
      )}

      {!errore && punti !== null && punti.length > 0 && (
        <ResponsiveContainer width="100%" height={300}>
          <ComposedChart data={punti} margin={{ top: 10, right: 8, left: 0, bottom: 0 }}>
            {/* Gradienti per riempire le aree sotto le linee: dal colore pieno al trasparente */}
            <defs>
              {grafico.serie.map((s) => (
                <linearGradient key={s.campo} id={`sfumatura-${s.campo}`} x1="0" y1="0" x2="0" y2="1">
                  <stop offset="0%" stopColor={s.colore} stopOpacity={grafico.serie.length > 1 ? 0.12 : 0.28} />
                  <stop offset="100%" stopColor={s.colore} stopOpacity={0} />
                </linearGradient>
              ))}
            </defs>

            {/* La griglia di sfondo, l'asse delle date, l'asse dei valori e il riquadro che compare col mouse.
                allowDecimals: per le barre solo tacche intere (0, 1, 2 mm) */}
            <CartesianGrid strokeDasharray="4 6" vertical={false} stroke="#e6ede9" />
            <XAxis dataKey="orario" tickFormatter={formatoAsse} tickMargin={10}
                   axisLine={false} tickLine={false} tick={{ fill: '#83948c', fontSize: 12 }} minTickGap={24} />
            <YAxis domain={limitiAsse} allowDecimals={!aBarre}
                   unit={grafico.unita ? ` ${grafico.unita}` : ''} width={72}
                   axisLine={false} tickLine={false} tick={{ fill: '#83948c', fontSize: 12 }} />
            <Tooltip
              labelFormatter={formatoAsse}
              formatter={(v) => (v === null ? 'n.d.' : `${v} ${grafico.unita}`)}
              contentStyle={{
                borderRadius: 12, border: '1px solid #e2e9e5',
                boxShadow: '0 10px 30px -10px rgba(15,31,24,0.25)', fontSize: 13,
              }}
              cursor={{ stroke: '#a7f3d0', strokeWidth: 2 }}
            />
            {/* La legenda (i nomi colorati) serve solo se ci sono più linee */}
            {grafico.serie.length > 1 && <Legend iconType="circle" wrapperStyle={{ fontSize: 13, paddingTop: 8 }} />}

            {/* Zona ideale della coltura: fascia verde chiara con due linee tratteggiate su minimo e massimo.
                ifOverflow="extendDomain" = allarga l'asse se serve, così si vede sempre */}
            {soglia && (
              <ReferenceArea y1={soglia.min} y2={soglia.max} fill="#10b981" fillOpacity={0.07}
                             ifOverflow="extendDomain" />
            )}
            {soglia && (
              <ReferenceLine y={soglia.min} stroke="#34d399" strokeDasharray="5 5"
                             label={{ value: 'min', position: 'insideBottomRight', fill: '#059669', fontSize: 11 }}
                             ifOverflow="extendDomain" />
            )}
            {soglia && (
              <ReferenceLine y={soglia.max} stroke="#34d399" strokeDasharray="5 5"
                             label={{ value: 'max', position: 'insideTopRight', fill: '#059669', fontSize: 11 }}
                             ifOverflow="extendDomain" />
            )}

            {/* Una barra o un'area per ogni serie del grafico scelto. name = il nome nel riquadro e nella legenda.
                fill=url(#...) usa la sfumatura preparata sopra.
                Se un sensore era guasto il valore è null e la linea si INTERROMPE: il buco si deve vedere.
                dot = un pallino per ogni misura, solo se i punti sono pochi (altrimenti il grafico si riempie):
                senza, una misura isolata tra due buchi non si vedrebbe */}
            {grafico.serie.map((s) =>
              s.barre ? (
                <Bar key={s.campo} dataKey={s.campo} name={s.nome} fill={s.colore} radius={[6, 6, 0, 0]} maxBarSize={28} />
              ) : (
                <Area key={s.campo} type="monotone" dataKey={s.campo} name={s.nome}
                      stroke={s.colore} strokeWidth={2.5} fill={`url(#sfumatura-${s.campo})`}
                      dot={punti.length <= 40 ? { r: 2.5, fill: s.colore, strokeWidth: 0 } : false}
                      activeDot={{ r: 5, strokeWidth: 2, stroke: '#ffffff' }} />
              ),
            )}
          </ComposedChart>
        </ResponsiveContainer>
      )}
    </section>
  )
}

export default GraficoStorico
