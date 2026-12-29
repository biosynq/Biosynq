// I grafici dello storico di una stazione (requisito FE-5), disegnati con Recharts.
// In alto ci sono due file di bottoni: le schede (quale grafico) e i periodi (24 ore, 7 giorni, 30 giorni).
// I dati se li chiede da solo, la pagina gli passa l'id della stazione e le sue colture (che servono per le soglie)
import { useEffect, useState } from 'react'
import { Link, useNavigate } from 'react-router'
import {
  ResponsiveContainer, ComposedChart, ReferenceArea, Bar, XAxis, YAxis,
  CartesianGrid, Tooltip, Legend, ReferenceLine, Area, Cell, LabelList,
} from 'recharts'
import { IconaCalendario } from './Icone.jsx'
import { caricaMisure } from '../api.js'
import { sogliaComune } from '../logica/soglie.js'
import { scaricaCsv } from '../logica/csv.js'
import './GraficoStorico.css'

// L'elenco dei grafici, uno per scheda. Per aggiungere un grafico basta aggiungere un oggetto qui.
// serie sono le linee (o le barre) da disegnare, e campo è il nome del valore nel JSON del backend.
// soglie (se c'è) dice come prendere min e max dalla coltura, per disegnare la fascia verde della zona ideale.
// spiegazione (se c'è) è la frase sotto le schede che dice come leggere il grafico. È una funzione
// che riceve il periodo, perché per la pioggia la frase cambia tra 24 ore e giorni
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
    soglie: (c) => [c.tempAriaMin, c.tempAriaMax],   // occhio, le soglie della coltura sono per l'aria
  },
  {
    titolo: 'Pioggia', unita: 'mm',
    serie: [{ campo: 'pioggiaMm', nome: 'Pioggia', colore: '#0ea5e9', barre: true }],
    // 1 mm = 1 litro d'acqua caduto su ogni metro quadro: il paragone aiuta chi non è del mestiere
    spiegazione: (periodo) => periodo === '24h'
      ? "Ogni barra è la pioggia caduta in un'ora; il colore dice con che forza è caduta. 1 mm = 1 litro d'acqua per metro quadro."
      : "Ogni barra è la pioggia totale del giorno; il colore dice la forza dell'ora più piovosa. 1 mm = 1 litro d'acqua per metro quadro.",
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
    // Conducibilità elettrica del suolo (EC): niente soglie, le colture non ne hanno una nel database
    titolo: 'Conducibilità', unita: 'µS/cm',
    serie: [{ campo: 'ecSuolo', nome: 'Conducibilità', colore: '#7c3aed' }],
    spiegazione: () => 'Indica quanti sali (compresi i concimi) sono sciolti nel terreno. '
      + 'Sale quando il terreno è bagnato e scende quando è secco: conta più l\'andamento del singolo numero.',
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

// La forza della pioggia in mm all'ora (il backend la manda in pioggiaForzaMmOra).
// Sono fasce indicative come nei bollettini meteo, dalla più debole alla più forte.
// avviso è la frase da far vedere quando la pioggia può fare danni
const classiForza = [
  { nome: 'Debole', fino: 4, colore: '#7dd3fc', testo: 'sotto 4 mm/h' },
  { nome: 'Moderata', fino: 10, colore: '#0284c7', testo: '4–10 mm/h' },
  { nome: 'Forte', fino: 30, colore: '#ea580c', testo: '10–30 mm/h',
    avviso: 'Possibile dilavamento dei nutrienti e danni alle foglie tenere' },
  { nome: 'Nubifragio', fino: Infinity, colore: '#dc2626', testo: 'oltre 30 mm/h',
    avviso: 'Possibile dilavamento dei nutrienti e danni alle foglie tenere' },
]

// la fascia di una forza: la prima che ha il limite "fino" più alto del valore.
// find scorre l'array e restituisce il primo elemento per cui la condizione è vera
function classeForza(mmOra) {
  return classiForza.find((c) => mmOra < c.fino)
}

// un numero con la virgola all'italiana e al massimo un decimale, tipo 4.25 diventa "4,3"
function num(valore) {
  return valore.toLocaleString('it-IT', { maximumFractionDigits: 1 })
}

// il riquadro che compare quando si tocca una barra della pioggia.
// Recharts gli passa active (se il mouse è sopra), payload (i dati della barra) e label (l'orario)
function TooltipPioggia({ active, payload, label, formatoAsse, giornaliero }) {
  if (!active || !payload || payload.length === 0) {
    return null
  }
  const p = payload[0].payload       // il punto intero, con tutti i valori
  const classe = p.pioggiaMm > 0 ? classeForza(p.pioggiaForzaMmOra) : null
  return (
    <div className="tooltip-pioggia">
      <strong>{formatoAsse(label)}</strong>
      {p.pioggiaMm > 0 ? (
        <>
          <span>Caduti: <b>{num(p.pioggiaMm)} mm</b></span>
          {giornaliero && <span>Pioggia per: <b>{p.orePioggia} {p.orePioggia === 1 ? 'ora' : 'ore'}</b></span>}
          <span>
            {giornaliero ? 'Ora più forte: ' : 'Forza: '}
            <b>{num(p.pioggiaForzaMmOra)} mm/h</b>
            {' · '}<b style={{ color: classe.colore }}>{classe.nome}</b>
          </span>
          {classe.avviso && <span className="tooltip-avviso">{classe.avviso}</span>}
        </>
      ) : (
        <span>Nessuna pioggia</span>
      )}
    </div>
  )
}

// il "!" sopra le barre di pioggia forte, per farle notare.
// LabelList lo chiama per ogni barra: x, y e width sono la posizione della barra, value è la sua forza
function SegnaleForte({ x, y, width, value }) {
  if (value === null || value === undefined || value < classiForza[1].fino) {
    return null
  }
  const centro = x + width / 2
  return (
    <g>
      <circle cx={centro} cy={y - 11} r={8} fill={classeForza(value).colore} />
      <text x={centro} y={y - 7} textAnchor="middle" fill="#ffffff" fontSize={11} fontWeight={700}>!</text>
    </g>
  )
}

// i tre periodi: a sinistra quello che mandiamo al backend, a destra il testo del bottone
const periodi = { '24h': '24 ore', '7g': '7 giorni', '30g': '30 giorni' }

// quanti giorni di storico servono per ogni periodo, da confrontare con giorniStorico del piano
// (col Free sono 7 e "30 giorni" è spento, col Pro sono 30 e sono tutti accesi)
const giorniDelPeriodo = { '24h': 1, '7g': 7, '30g': 30 }

// La frase per chi non ha il periodo nel piano: compare passando il mouse sul bottone (e in caso di 403)
const FRASE_PRO = 'Passa al piano Pro per vedere il grafico a 30 giorni'

// l'orario del JSON (in UTC) scritto tipo "16:00" in ora italiana, per le 24 ore
function ora(orarioUtc) {
  return new Date(orarioUtc).toLocaleTimeString('it-IT', {
    timeZone: 'Europe/Rome', hour: '2-digit', minute: '2-digit',
  })
}

// l'orario del JSON (in UTC) scritto tipo "26 nov", per 7 e 30 giorni dove ogni punto è un giorno
function giorno(orarioUtc) {
  return new Date(orarioUtc).toLocaleDateString('it-IT', {
    timeZone: 'Europe/Rome', day: 'numeric', month: 'short',
  })
}

// giorniStorico = quanti giorni permette il piano (undefined = non lo sappiamo: non spegniamo niente)
// nomeStazione serve solo per il nome del file CSV.
// ultimaRicezione è l'orario dell'ultima misura: se cambia (con "Misura ora") il grafico richiede i punti
function GraficoStorico({ idStazione, nomeStazione, colture, giorniStorico, ultimaRicezione }) {
  // i punti del grafico: null se non sono ancora arrivati, [] se nel periodo non ci sono misure
  const [punti, setPunti] = useState(null)
  const [errore, setErrore] = useState('')
  const [periodo, setPeriodo] = useState('24h')   // quale bottone del periodo è scelto
  const [scheda, setScheda] = useState(0)         // quale grafico, è la posizione nell'array grafici
  const vaiA = useNavigate()
  // diventa true se l'utente tocca un periodo che il suo piano non ha, e sotto i bottoni compare l'avviso col link ai piani
  const [avvisoPro, setAvvisoPro] = useState(false)

  // chiede i punti al backend. Tra le dipendenze (le [] in fondo) c'è periodo, quindi quando
  // l'utente clicca "7 giorni" setPeriodo cambia periodo e React rifà partire questa funzione
  useEffect(() => {
    // se l'utente clicca due bottoni di fila partono due richieste, e la risposta della prima
    // potrebbe arrivare dopo e far vedere il periodo sbagliato. annullata serve a ignorarla
    let annullata = false
    async function carica() {
      try {
        const dati = await caricaMisure(idStazione, periodo)
        if (!annullata) {
          setPunti(dati)
        }
      } catch (e) {
        if (!annullata) {
          // 401 vuol dire sessione scaduta (magari Render si è riavviato), quindi al login come fanno le pagine
          // 403 = il periodo non è incluso nel piano
          if (e.stato === 401) vaiA('/login')
          else setErrore(e.stato === 403 ? FRASE_PRO : e.message)
        }
      }
    }
    carica()
    // la funzione nel return React la chiama prima di rifare l'effetto (quindi al clic dopo)
    // o quando il grafico sparisce, e segna la richiesta vecchia come da ignorare (annullata = true)
    return () => {
      annullata = true
    }
  }, [idStazione, periodo, ultimaRicezione, vaiA]) // richiede i dati quando cambia il periodo, la stazione o arriva una misura nuova

  // quando si clicca un bottone del periodo
  function cambiaPeriodo(valore) {
    // se il periodo è quello già scelto non parte nessuna richiesta, quindi non tocchiamo niente
    // (sennò resterebbe scritto "Caricamento…" per sempre)
    if (valore === periodo) {
      return
    }
    // periodo che il piano non ha (bottone bloccato): niente richiesta, però compare l'avviso.
    // prima il clic non faceva niente e la spiegazione si vedeva solo col mouse sopra (title),
    // ma su iPad e telefono il mouse non c'è e l'utente non capiva cosa succedeva
    if (nonIncluso(valore)) {
      setAvvisoPro(true)
      return
    }
    setAvvisoPro(false)
    setErrore('')      // togliamo l'errore di prima, sennò il grafico non ricompare più
    setPunti(null)     // buttiamo i punti vecchi così compare "Caricamento…" invece del periodo di prima
    setPeriodo(valore) // questo fa ripartire lo useEffect qui sopra, che chiede i dati nuovi
  }

  // true se il piano NON include quel periodo (es. Free: '30g' → 30 > 7).
  // giorniStorico sconosciuto (undefined) → false: bottone acceso, ci pensa il backend col 403.
  function nonIncluso(valore) {
    return giorniStorico !== undefined && giorniDelPeriodo[valore] > giorniStorico
  }

  // il grafico della scheda scelta e le sue soglie (null se non ne ha)
  const grafico = grafici[scheda]
  const soglia = sogliaComune(colture, grafico.soglie)

  // sotto il grafico le ore per le 24 ore, le date per 7 e 30 giorni
  const formatoAsse = periodo === '24h' ? ora : giorno

  // i limiti dell'asse verticale.
  // per le barre della pioggia va da 0 a un numero intero (con 2.5 mm va da 0 a 3), così le tacche sono
  // 0, 1, 2, 3 e non 0.65, 1.3... Math.max(1, ...) evita un asse da 0 a 0 quando non piove mai.
  // per le linee mettiamo 'auto' e li sceglie Recharts guardando i valori, così una salita da 15 a 33 si vede bene
  const aBarre = grafico.serie.some((s) => s.barre)
  const limitiAsse = aBarre ? [0, (massimo) => Math.max(1, Math.ceil(massimo))] : ['auto', 'auto']

  // solo per la pioggia, i tre numeri del riepilogo sopra il grafico.
  // totale è la somma di tutte le barre (reduce scorre i punti e accumula, partendo da 0),
  // conPioggia è quante barre non sono vuote (giorni con 7 e 30 giorni, ore con le 24 ore),
  // picco è il punto con la forza più alta (reduce si tiene il più grande man mano)
  const giornaliero = periodo !== '24h'
  const piovosi = aBarre && punti ? punti.filter((p) => p.pioggiaMm > 0) : []
  const totale = piovosi.reduce((somma, p) => somma + p.pioggiaMm, 0)
  const picco = piovosi.reduce((max, p) => (max === null || p.pioggiaForzaMmOra > max.pioggiaForzaMmOra ? p : max), null)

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
          {/* i periodi, tre bottoni attaccati. Object.entries trasforma l'oggetto in coppie, tipo [['24h', '24 ore'], ...].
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

      {/* le schede, un bottone per grafico. i è la posizione nell'array (0, 1, 2...), la classe scelto evidenzia quello attivo */}
      <div className="grafico-schede" role="tablist">
        {grafici.map((g, i) => (
          <button type="button" role="tab" aria-selected={i === scheda} key={g.titolo}
                  className={i === scheda ? 'scelto' : ''} onClick={() => setScheda(i)}>
            {g.titolo}
          </button>
        ))}
      </div>

      {/* come leggere il grafico, solo per quelli che hanno una spiegazione */}
      {grafico.spiegazione && <p className="grafico-spiegazione">{grafico.spiegazione(periodo)}</p>}

      {/* per la pioggia tre riquadri col riepilogo del periodo, così non serve leggere le barre a occhio */}
      {aBarre && !errore && punti !== null && punti.length > 0 && (
        totale > 0 ? (
          <div className="pioggia-riepilogo">
            <div><span>Totale nel periodo</span><strong>{num(totale)} mm</strong></div>
            <div>
              <span>{giornaliero ? 'Giorni di pioggia' : 'Ore di pioggia'}</span>
              <strong>{piovosi.length}</strong>
            </div>
            <div>
              <span>Ora più forte</span>
              <strong style={{ color: classeForza(picco.pioggiaForzaMmOra).colore }}>
                {num(picco.pioggiaForzaMmOra)} mm/h
              </strong>
              <small>{classeForza(picco.pioggiaForzaMmOra).nome} · {formatoAsse(picco.orario)}</small>
            </div>
          </div>
        ) : (
          <p className="pioggia-nessuna">Nessuna pioggia in questo periodo.</p>
        )
      )}

      {/* prima del grafico ci sono tre casi: errore, caricamento (il rettangolo grigio) e nessun dato */}
      {/* se si tocca un periodo bloccato: la spiegazione e il link alla pagina dei piani */}
      {avvisoPro && (
        <p className="avviso avviso-azzurro grafico-avviso-pro">
          Il grafico a 30 giorni è incluso nel piano Pro.&nbsp;<Link to="/piani">Vedi i piani</Link>
        </p>
      )}
      {errore && (
        <p className="messaggio-errore">
          {errore}
          {/* se il backend risponde 403 (periodo fuori dal piano) mettiamo anche qui il link ai piani */}
          {errore === FRASE_PRO && <>&nbsp;· <Link to="/piani">Vedi i piani</Link></>}
        </p>
      )}
      {!errore && punti === null && <div className="scheletro" style={{ height: 300 }} />}
      {!errore && punti !== null && punti.length === 0 && (
        <div className="grafico-vuoto">Nessuna misura in questo periodo.</div>
      )}

      {!errore && punti !== null && punti.length > 0 && (
        <ResponsiveContainer width="100%" height={300}>
          {/* per la pioggia top è più alto, perché sopra la barra più alta ci deve stare il "!" */}
          <ComposedChart data={punti} margin={{ top: aBarre ? 24 : 10, right: 8, left: 0, bottom: 0 }}>
            {/* Gradienti per riempire le aree sotto le linee: dal colore pieno al trasparente */}
            <defs>
              {grafico.serie.map((s) => (
                <linearGradient key={s.campo} id={`sfumatura-${s.campo}`} x1="0" y1="0" x2="0" y2="1">
                  <stop offset="0%" stopColor={s.colore} stopOpacity={grafico.serie.length > 1 ? 0.12 : 0.28} />
                  <stop offset="100%" stopColor={s.colore} stopOpacity={0} />
                </linearGradient>
              ))}
            </defs>

            {/* la griglia di sfondo, l'asse delle date, l'asse dei valori e il riquadro che compare col mouse.
                con allowDecimals le barre hanno solo tacche intere (0, 1, 2 mm) */}
            <CartesianGrid strokeDasharray="4 6" vertical={false} stroke="#e6ede9" />
            <XAxis dataKey="orario" tickFormatter={formatoAsse} tickMargin={10}
                   axisLine={false} tickLine={false} tick={{ fill: '#83948c', fontSize: 12 }} minTickGap={24} />
            <YAxis domain={limitiAsse} allowDecimals={!aBarre}
                   unit={grafico.unita ? ` ${grafico.unita}` : ''} width={72}
                   axisLine={false} tickLine={false} tick={{ fill: '#83948c', fontSize: 12 }} />
            {/* la pioggia ha un riquadro fatto da noi (forza, ore, avviso), gli altri grafici quello normale di Recharts */}
            {aBarre ? (
              <Tooltip content={<TooltipPioggia formatoAsse={formatoAsse} giornaliero={giornaliero} />}
                       cursor={{ fill: '#e0f2fe', opacity: 0.6 }} />
            ) : (
            <Tooltip
              labelFormatter={formatoAsse}
              // le medie giornaliere (7 e 30 giorni) possono avere tante cifre, tipo 45.7777777.
              // toFixed(2) le taglia a 2 cifre ("45.78", ma come testo), Number() toglie gli zeri inutili ("12.00" diventa 12)
              formatter={(v) => (v === null ? 'n.d.' : `${Number(v.toFixed(2))} ${grafico.unita}`)}
              contentStyle={{
                borderRadius: 12, border: '1px solid #e2e9e5',
                boxShadow: '0 10px 30px -10px rgba(15,31,24,0.25)', fontSize: 13,
              }}
              cursor={{ stroke: '#a7f3d0', strokeWidth: 2 }}
            />
            )}
            {/* la legenda coi nomi colorati serve solo se ci sono più linee */}
            {grafico.serie.length > 1 && <Legend iconType="circle" wrapperStyle={{ fontSize: 13, paddingTop: 8 }} />}

            {/* la zona ideale della coltura: una fascia verde chiaro con due linee tratteggiate su minimo e massimo.
                ifOverflow="extendDomain" allarga l'asse se serve, così la fascia si vede sempre */}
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

            {/* una barra o un'area per ogni serie del grafico scelto. name è il nome che compare nel riquadro e nella legenda.
                fill=url(#...) usa la sfumatura preparata sopra.
                Se un sensore era guasto il valore è null e la linea si INTERROMPE: il buco si deve vedere.
                dot = un pallino per ogni misura, solo se i punti sono pochi (altrimenti il grafico si riempie):
                senza, una misura isolata tra due buchi non si vedrebbe */}
            {grafico.serie.map((s) =>
              s.barre ? (
                // per la pioggia ogni barra (Cell) ha il colore della sua forza, e sopra quelle forti c'è il "!"
                <Bar key={s.campo} dataKey={s.campo} name={s.nome} fill={s.colore} radius={[6, 6, 0, 0]} maxBarSize={28}>
                  {punti.map((p) => (
                    <Cell key={p.orario}
                          fill={p.pioggiaMm > 0 ? classeForza(p.pioggiaForzaMmOra).colore : s.colore} />
                  ))}
                  <LabelList dataKey="pioggiaForzaMmOra" content={<SegnaleForte />} />
                </Bar>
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

      {/* per la pioggia, sotto il grafico, la legenda dei colori della forza */}
      {aBarre && !errore && totale > 0 && (
        <ul className="pioggia-legenda">
          {classiForza.map((c) => (
            <li key={c.nome}>
              <span className="pioggia-pallino" style={{ background: c.colore }} />
              <b>{c.nome}</b> {c.testo}
            </li>
          ))}
        </ul>
      )}
    </section>
  )
}

export default GraficoStorico
