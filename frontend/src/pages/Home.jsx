// PANORAMICA (Home): il cruscotto dell'azienda agricola.
// Tutto quello che si vede è calcolato nel browser a partire da UNA sola chiamata
// al backend (GET /api/v1/stazioni): indicatori, grafico ad anello, avvisi e medie.
import { useEffect, useMemo, useState } from 'react'
import { Link, useNavigate } from 'react-router'
import { caricaStazioni } from '../api.js'
import CartaStazione from '../components/CartaStazione.jsx'
import { etichette, statoDi, saluto, tempoFa, valore, testoOffline } from '../logica/testi.js'
import {
  IconaStazione, IconaOk, IconaAllarme, IconaOffline, IconaPiu, IconaMappa, IconaGoccia,
  IconaTermometro, IconaPh, IconaPioggia, IconaCerca, IconaFreccia, IconaPanoramica, IconaFoglia,
} from '../components/Icone.jsx'
import './Home.css'

// Colori dell'anello, nello stesso ordine della legenda
const coloriStato = {
  verde: '#10b981',
  giallo: '#f59e0b',
  rosso: '#ef4444',
  sconosciuto: '#cbd5e1',
  offline: '#94a3b8',
}

// Media dei valori non nulli (null se non ce n'è nessuno), arrotondata a 1 decimale.
// I null si saltano: un sensore guasto non deve abbassare la media.
// reduce = somma tutti gli elementi partendo da 0. (x * 10, arrotonda, / 10 → un solo decimale)
function media(numeri) {
  const validi = numeri.filter((n) => n !== null && n !== undefined)
  if (validi.length === 0) return null
  return Math.round((validi.reduce((a, b) => a + Number(b), 0) / validi.length) * 10) / 10
}

// --- Anello della salute delle stazioni (SVG disegnato a mano) ---
// Ogni stato è un pezzo di circonferenza: stroke-dasharray = "lunghezza del pezzo, resto vuoto",
// stroke-dashoffset = da dove parte (subito dopo il pezzo precedente).
// Es. 2 verdi e 2 gialle su 4 → ognuno occupa metà della circonferenza.
// conteggi = quante stazioni per ogni stato, totale = quante in tutto.
function Anello({ conteggi, totale }) {
  const raggio = 62
  // Lunghezza di un cerchio = 2 × π × raggio
  const circonferenza = 2 * Math.PI * raggio
  // Quanta circonferenza è già occupata dai pezzi disegnati prima
  let giaDisegnato = 0
  const inSalute = conteggi.verde
  // Con zero stazioni la divisione per zero darebbe NaN: in quel caso scriviamo 0
  const percentuale = totale === 0 ? 0 : Math.round((inSalute / totale) * 100)

  return (
    <div className="anello">
      <svg viewBox="0 0 160 160" width="160" height="160">
        {/* Anello grigio di fondo; sopra, un cerchio colorato per ogni stato */}
        <circle cx="80" cy="80" r={raggio} fill="none" stroke="#eef3f0" strokeWidth="16" />
        {Object.keys(coloriStato).map((stato) => {
          const quanti = conteggi[stato]
          // Nessuna stazione in questo stato: niente da disegnare
          if (!quanti) return null
          const lunghezza = (quanti / totale) * circonferenza
          // - 3 = un piccolo spazio vuoto tra un pezzo e l'altro.
          // rotate(-90) = si parte dall'alto, come in un orologio, invece che da destra.
          const pezzo = (
            <circle
              key={stato}
              cx="80"
              cy="80"
              r={raggio}
              fill="none"
              stroke={coloriStato[stato]}
              strokeWidth="16"
              strokeDasharray={`${Math.max(lunghezza - 3, 0.1)} ${circonferenza}`}
              strokeDashoffset={-giaDisegnato}
              strokeLinecap="round"
              transform="rotate(-90 80 80)"
              className="anello-pezzo"
            />
          )
          giaDisegnato += lunghezza
          return pezzo
        })}
      </svg>
      <div className="anello-centro">
        <strong>{percentuale}%</strong>
        <span>in salute</span>
      </div>
    </div>
  )
}

// utente = il profilo di chi è entrato (serve per il saluto)
function Home({ utente }) {
  // Le carte ricevute dal backend. null = "non sono ancora arrivate" (diverso da [] = "nessuna stazione").
  const [carte, setCarte] = useState(null)
  const [errore, setErrore] = useState('')

  // Filtri e ricerca (FE-3). '' = nessun filtro su quella voce.
  // Il campo si salva come testo perché <select> lavora sempre con testi.
  const [cerca, setCerca] = useState('')
  const [filtroCampo, setFiltroCampo] = useState('')
  const [filtroColtura, setFiltroColtura] = useState('')
  const [filtroStato, setFiltroStato] = useState('')
  const [vista, setVista] = useState('griglia')   // 'griglia' | 'elenco'

  const vaiA = useNavigate()

  // Chiediamo le stazioni DOPO che la pagina è stata disegnata, una volta sola quando la Home compare.
  // Senza useEffect la richiesta partirebbe a ogni ridisegno, e ogni risposta ne causerebbe un altro: all'infinito.
  useEffect(() => {
    async function carica() {
      try {
        setCarte(await caricaStazioni())
      } catch (e) {
        if (e.stato === 401) {
          // 401 = sessione scaduta (es. dopo un riavvio del server) → al login
          vaiA('/login')
        } else {
          setErrore(e.message)
        }
      }
    }
    carica()
  }, [vaiA])

  // Tutti i numeri del cruscotto.
  // useMemo = "ricorda il risultato e ricalcolalo solo se cambia [carte]". La pagina si ridisegna a ogni
  // lettera scritta nella ricerca: i numeri però dipendono solo dalle carte, e rifare i conti sarebbe inutile.
  const riepilogo = useMemo(() => {
    if (!carte) return null
    const conteggi = { verde: 0, giallo: 0, rosso: 0, sconosciuto: 0, offline: 0 }
    // Per ogni carta, +1 al contatore del suo stato (es. conteggi['verde']++)
    for (const c of carte) conteggi[statoDi(c)]++

    // Le stazioni da guardare per prime: pericolo, poi attenzione, poi offline
    const ordine = { rosso: 0, giallo: 1, offline: 2 }
    // "in" = la chiave esiste nell'oggetto? Verde e sconosciuto non ci sono, quindi vengono scartati.
    // sort mette prima il numero più basso: rosso (0), giallo (1), offline (2).
    const daGuardare = carte
      .filter((c) => statoDi(c) in ordine)
      .sort((a, b) => ordine[statoDi(a)] - ordine[statoDi(b)])

    // Medie solo sulle stazioni accese e con almeno una misura
    const vive = carte.filter((c) => !c.offline && c.ultimaMisura)
    // Funzione di comodo: m('phSuolo') = la media del pH di tutte le stazioni accese
    const m = (campo) => media(vive.map((c) => c.ultimaMisura[campo]))
    const medie = {
      umiditaSuolo: m('umiditaSuolo'),
      temperaturaAria: m('temperaturaAria'),
      phSuolo: m('phSuolo'),
      umiditaAria: m('umiditaAria'),
      pioggia: media(vive.map((c) => c.pioggia24hMm)),
      // quante stazioni segnalano pioggia in questo momento
      piove: vive.filter((c) => c.staPiovendo).length,
      // su quante stazioni è calcolata la media
      campioni: vive.length,
    }

    // Voci delle tendine: solo i campi e le colture che l'utente ha DAVVERO nelle sue stazioni.
    // Due stazioni nello stesso campo non devono creare due voci uguali: .some() e .includes() evitano i doppioni.
    const campi = []
    const colture = []
    for (const c of carte) {
      if (c.idCampo !== null && !campi.some((x) => x.id === c.idCampo)) {
        campi.push({ id: c.idCampo, nome: c.nomeCampo })
      }
      for (const col of c.colture) if (!colture.includes(col)) colture.push(col)
    }
    colture.sort()

    return { conteggi, daGuardare, medie, campi, colture }
  }, [carte])

  // ----- Stati della pagina: errore, caricamento, dati pronti. Il primo che vale esce subito con return -----
  if (errore) {
    return (
      <>
        <div className="pagina-testa"><div><h1>Panoramica</h1></div></div>
        <p className="messaggio-errore"><IconaAllarme dimensione={18} /> {errore}</p>
      </>
    )
  }

  // Mentre aspettiamo i dati mostriamo dei rettangoli grigi ("scheletro") al posto delle carte
  if (carte === null) {
    return (
      <div className="caricamento-pagina">
        <div className="scheletro" style={{ height: 170 }} />
        <div className="home-kpi">
          {[1, 2, 3, 4, 5].map((n) => <div key={n} className="scheletro" style={{ height: 112 }} />)}
        </div>
        <div className="scheletro" style={{ height: 300 }} />
      </div>
    )
  }

  const totale = carte.length
  // Tiriamo fuori dal riepilogo i pezzi che servono, per scrivere meno nel JSX
  const { conteggi, daGuardare, medie, campi, colture } = riepilogo
  const problemi = conteggi.rosso + conteggi.giallo

  // Frase di sintesi nel benvenuto. "Tutte in salute" solo se lo sono DAVVERO tutte (verdi):
  // una stazione offline o ancora senza dati non è un problema, ma nemmeno una conferma che va tutto bene.
  let sintesi
  if (totale === 0) {
    sintesi = 'Collega la prima stazione per iniziare a monitorare i tuoi campi.'
  } else if (conteggi.verde === totale) {
    sintesi = 'Tutte le stazioni sono operative e le colture sono in salute.'
  } else {
    // Mettiamo in un elenco solo i pezzi che servono e li uniamo, es. "1 stazione richiede attenzione · 2 offline."
    const pezzi = []
    if (problemi === 0) pezzi.push('Nessuna stazione in allerta')
    else if (problemi === 1) pezzi.push('1 stazione richiede attenzione')
    else pezzi.push(`${problemi} stazioni richiedono attenzione`)
    if (conteggi.offline > 0) pezzi.push(`${conteggi.offline} offline`)
    if (conteggi.sconosciuto > 0) pezzi.push(`${conteggi.sconosciuto} senza dati`)
    sintesi = pezzi.join(' · ') + '.'
  }

  // Le carte da mostrare. Il filtro avviene tutto nel browser: le carte le abbiamo già.
  // Una carta passa se supera TUTTI i controlli; un filtro vuoto ('') fa passare tutto.
  // toLowerCase su tutti e due i testi: cercando "nord" si trova anche "Uliveto Nord".
  const carteFiltrate = carte.filter((c) =>
    (cerca === '' || c.nome.toLowerCase().includes(cerca.toLowerCase())) &&
    (filtroCampo === '' || String(c.idCampo) === filtroCampo) &&
    (filtroColtura === '' || c.colture.includes(filtroColtura)) &&
    (filtroStato === '' || statoDi(c) === filtroStato)
  )
  // Almeno un filtro scelto? Un testo vuoto vale "falso", uno pieno vale "vero". Serve a mostrare "Azzera".
  const filtriAttivi = cerca || filtroCampo || filtroColtura || filtroStato

  function azzeraFiltri() {
    setCerca('')
    setFiltroCampo('')
    setFiltroColtura('')
    setFiltroStato('')
  }

  // I 5 riquadri in alto. tono = il colore (classe CSS); stato = il filtro da applicare al clic
  // ("Stazioni totali" non ce l'ha: cliccandolo si tolgono i filtri sullo stato).
  const kpi = [
    { titolo: 'Stazioni totali', valore: totale, Icona: IconaStazione, tono: 'azzurro',
      nota: `${campi.length} camp${campi.length === 1 ? 'o' : 'i'}` },
    { titolo: 'In salute', valore: conteggi.verde, Icona: IconaOk, tono: 'verde', stato: 'verde' },
    { titolo: 'Attenzione', valore: conteggi.giallo, Icona: IconaAllarme, tono: 'giallo', stato: 'giallo' },
    { titolo: 'Pericolo', valore: conteggi.rosso, Icona: IconaAllarme, tono: 'rosso', stato: 'rosso' },
    { titolo: 'Offline', valore: conteggi.offline, Icona: IconaOffline, tono: 'grigio', stato: 'offline' },
  ]

  return (
    <>
      {/* ===== BENVENUTO ===== */}
      <section className="home-hero">
        <div className="home-hero-testo">
          <span className="occhiello">Centro di controllo</span>
          <h1>{saluto()}, {utente.nomeUtente}</h1>
          <p>{sintesi}</p>
          <div className="pagina-azioni">
            <button onClick={() => vaiA('/aggiungi-stazione')}><IconaPiu dimensione={18} /> Aggiungi stazione</button>
            {totale > 1 && (
              <button type="button" onClick={() => vaiA('/mappa')}><IconaMappa dimensione={18} /> Apri mappa</button>
            )}
          </div>
        </div>
        {/* Illustrazione: foglia e anelli di "segnale" disegnati col CSS */}
        <div className="home-hero-arte" aria-hidden="true">
          <span className="onda o1" />
          <span className="onda o2" />
          <span className="onda o3" />
          <span className="foglia-grande"><IconaFoglia dimensione={64} /></span>
        </div>
      </section>

      {totale === 0 ? (
        <div className="pannello vuoto">
          <span className="icona-grande"><IconaStazione dimensione={34} /></span>
          <h3>Nessuna stazione attiva</h3>
          <p>Le stazioni misurano suolo, aria e pioggia e inviano i dati alla piattaforma ogni ora.</p>
          <button onClick={() => vaiA('/aggiungi-stazione')}><IconaPiu dimensione={18} /> Collega la prima stazione</button>
        </div>
      ) : (
        <>
          {/* ===== INDICATORI ===== */}
          <section className="home-kpi">
            {kpi.map(({ titolo, valore: v, Icona, tono, nota, stato }) => (
              <button
                type="button"
                key={titolo}
                className={`kpi kpi-${tono} ${stato && filtroStato === stato ? 'kpi-attivo' : ''}`}
                // Cliccare un indicatore filtra le stazioni sotto (cliccarlo di nuovo toglie il filtro)
                onClick={() => setFiltroStato(stato && filtroStato !== stato ? stato : '')}
                title={stato ? 'Filtra le stazioni' : 'Mostra tutte'}
              >
                <span className="kpi-icona"><Icona dimensione={20} /></span>
                <span className="kpi-titolo">{titolo}</span>
                <strong className="kpi-valore">{v}</strong>
                {/* Barretta: quanta parte del totale rappresenta questo numero */}
                <span className="kpi-barra">
                  <span style={{ width: `${totale ? (stato ? (v / totale) * 100 : 100) : 0}%` }} />
                </span>
                <span className="kpi-nota">
                  {/* ?? = se c'è una nota scrivi quella, altrimenti la percentuale */}
                  {nota ?? `${totale ? Math.round((v / totale) * 100) : 0}% del totale`}
                </span>
              </button>
            ))}
          </section>

          {/* ===== TRE PANNELLI: salute, avvisi, condizioni medie ===== */}
          <section className="home-riga">
            <div className="pannello">
              <div className="pannello-testa">
                <div>
                  <h2><span className="icona-tondo"><IconaPanoramica dimensione={18} /></span>Salute della rete</h2>
                </div>
              </div>
              <div className="salute">
                <Anello conteggi={conteggi} totale={totale} />
                <ul className="legenda">
                  {Object.keys(coloriStato).map((s) => (
                    <li key={s}>
                      <span className="legenda-punto" style={{ background: coloriStato[s] }} />
                      {etichette[s]}
                      <strong>{conteggi[s]}</strong>
                    </li>
                  ))}
                </ul>
              </div>
            </div>

            <div className="pannello">
              <div className="pannello-testa">
                <div>
                  <h2><span className="icona-tondo"><IconaAllarme dimensione={18} /></span>Richiedono attenzione</h2>
                </div>
                {daGuardare.length > 0 && <span className="conta">{daGuardare.length}</span>}
              </div>
              {daGuardare.length === 0 ? (
                <div className="tutto-ok">
                  <IconaOk dimensione={30} />
                  <strong>Nessun problema rilevato</strong>
                  {/* Se qualche stazione non ha ancora dati non possiamo dire che "tutti" i parametri vanno bene */}
                  <span>{conteggi.sconosciuto > 0
                    ? 'Alcune stazioni non hanno ancora dati da controllare.'
                    : 'Tutti i parametri rientrano nelle soglie delle colture.'}</span>
                </div>
              ) : (
                <ul className="lista-avvisi">
                  {/* Al massimo 4 avvisi, i più gravi: il pannello resta corto */}
                  {daGuardare.slice(0, 4).map((c) => {
                    const s = statoDi(c)
                    return (
                      <li key={c.idStazione}>
                        <Link to={`/stazione/${c.idStazione}`} className={`avviso-riga avviso-riga-${s}`}>
                          <span className="avviso-riga-segno" />
                          <span className="avviso-riga-testo">
                            <strong>{c.nome}</strong>
                            <span>{c.offline ? testoOffline(c.ultimoContatto) : (c.causaStato ?? etichette[s])}</span>
                          </span>
                          <IconaFreccia dimensione={16} />
                        </Link>
                      </li>
                    )
                  })}
                </ul>
              )}
            </div>

            <div className="pannello">
              <div className="pannello-testa">
                <div>
                  <h2><span className="icona-tondo azzurro"><IconaGoccia dimensione={18} /></span>Condizioni medie</h2>
                  <p>Ultime misure di {medie.campioni} stazion{medie.campioni === 1 ? 'e' : 'i'} attive</p>
                </div>
              </div>
              {/* Ogni barretta riempie una percentuale della sua scala: umidità 0–100, temperatura da -5 a 45 °C, pH 0–14 */}
              <div className="medie">
                <div className="media">
                  <IconaGoccia dimensione={18} />
                  <span>Umidità suolo</span>
                  <strong>{valore(medie.umiditaSuolo, '%')}</strong>
                  <span className="media-barra"><span style={{ width: `${Math.min(medie.umiditaSuolo ?? 0, 100)}%` }} /></span>
                </div>
                <div className="media">
                  <IconaTermometro dimensione={18} />
                  <span>Temp. aria</span>
                  <strong>{valore(medie.temperaturaAria, ' °C')}</strong>
                  <span className="media-barra caldo"><span style={{ width: `${Math.min(Math.max(((medie.temperaturaAria ?? 0) + 5) / 50 * 100, 0), 100)}%` }} /></span>
                </div>
                <div className="media">
                  <IconaPh dimensione={18} />
                  <span>pH suolo</span>
                  <strong>{valore(medie.phSuolo, '')}</strong>
                  <span className="media-barra ph"><span style={{ width: `${((medie.phSuolo ?? 0) / 14) * 100}%` }} /></span>
                </div>
                <div className="media">
                  <IconaPioggia dimensione={18} />
                  <span>Pioggia 24 h</span>
                  <strong>{valore(medie.pioggia, ' mm')}</strong>
                  <span className="media-nota">{medie.piove ? `Sta piovendo su ${medie.piove}` : 'Nessuna pioggia in corso'}</span>
                </div>
              </div>
            </div>
          </section>

          {/* ===== STAZIONI ===== */}
          <section className="pannello home-stazioni">
            <div className="pannello-testa">
              <div>
                <h2><span className="icona-tondo"><IconaStazione dimensione={18} /></span>Le tue stazioni</h2>
                <p>{carteFiltrate.length} di {totale} visualizzate</p>
              </div>
              <div className="interruttore" role="group" aria-label="Vista">
                <button type="button" className={vista === 'griglia' ? 'scelto' : ''} onClick={() => setVista('griglia')}>Griglia</button>
                <button type="button" className={vista === 'elenco' ? 'scelto' : ''} onClick={() => setVista('elenco')}>Elenco</button>
              </div>
            </div>

            {/* Casella di ricerca e tre tendine: a ogni cambio si aggiorna lo stato e l'elenco sotto si rifà da solo */}
            <div className="filtri">
              <label className="filtro-cerca">
                <IconaCerca dimensione={18} />
                <input
                  type="search"
                  placeholder="Cerca una stazione…"
                  value={cerca}
                  onChange={(e) => setCerca(e.target.value)}
                  aria-label="Cerca una stazione"
                />
              </label>
              <select value={filtroCampo} onChange={(e) => setFiltroCampo(e.target.value)} aria-label="Campo">
                <option value="">Tutti i campi</option>
                {campi.map((c) => <option key={c.id} value={String(c.id)}>{c.nome}</option>)}
              </select>
              <select value={filtroColtura} onChange={(e) => setFiltroColtura(e.target.value)} aria-label="Coltura">
                <option value="">Tutte le colture</option>
                {colture.map((n) => <option key={n} value={n}>{n}</option>)}
              </select>
              <select value={filtroStato} onChange={(e) => setFiltroStato(e.target.value)} aria-label="Stato">
                <option value="">Tutti gli stati</option>
                {/* Le stesse etichette scritte sulle carte (verde → "In salute", ...) */}
                {Object.entries(etichette).map(([k, t]) => <option key={k} value={k}>{t}</option>)}
              </select>
              {filtriAttivi && (
                <button type="button" className="bottone-fantasma" onClick={azzeraFiltri}>Azzera</button>
              )}
            </div>

            {/* Tre casi: nessun risultato, vista a griglia (carte), vista a elenco (tabella) */}
            {carteFiltrate.length === 0 ? (
              <div className="vuoto">
                <span className="icona-grande"><IconaCerca dimensione={30} /></span>
                <h3>Nessun risultato</h3>
                <p>Nessuna stazione corrisponde ai filtri scelti.</p>
                <button type="button" onClick={azzeraFiltri}>Azzera filtri</button>
              </div>
            ) : vista === 'griglia' ? (
              <div className="griglia-carte">
                {carteFiltrate.map((carta) => <CartaStazione key={carta.idStazione} stazione={carta} />)}
              </div>
            ) : (
              <div className="tabella-scorre">
                <table className="tabella">
                  <thead>
                    <tr>
                      <th>Stazione</th>
                      <th>Stato</th>
                      <th>Umidità suolo</th>
                      <th>Temp. aria</th>
                      <th>pH</th>
                      <th>Pioggia 24 h</th>
                      <th>Aggiornata</th>
                    </tr>
                  </thead>
                  <tbody>
                    {carteFiltrate.map((c) => {
                      const s = statoDi(c)
                      const m = c.ultimaMisura
                      return (
                        // Tutta la riga è cliccabile e apre la pagina della stazione
                        <tr key={c.idStazione} onClick={() => vaiA(`/stazione/${c.idStazione}`)}>
                          <td>
                            <strong>{c.nome}</strong>
                            <span>{[c.nomeCampo, c.colture.join(', ')].filter(Boolean).join(' · ')}</span>
                          </td>
                          <td><span className={`badge badge-${s}`}>{etichette[s]}</span></td>
                          <td>{m ? valore(m.umiditaSuolo, '%') : '—'}</td>
                          <td>{m ? valore(m.temperaturaAria, ' °C') : '—'}</td>
                          <td>{m ? valore(m.phSuolo, '') : '—'}</td>
                          <td>{c.pioggia24hMm} mm</td>
                          <td className="tenue">{m ? tempoFa(m.dataRicezione) : '—'}</td>
                        </tr>
                      )
                    })}
                  </tbody>
                </table>
              </div>
            )}
          </section>
        </>
      )}
    </>
  )
}

export default Home
