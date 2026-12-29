// PANORAMICA (Home): il cruscotto dell'azienda agricola.
// Tutto quello che si vede è calcolato nel browser a partire da UNA sola chiamata
// al backend (GET /api/v1/stazioni): anello della salute, avvisi, filtri e carte delle stazioni.
// La pagina va in quest'ordine: benvenuto con l'anello, poi le cose che richiedono attenzione, poi le stazioni.
import { useEffect, useMemo, useState } from 'react'
import { Link, useNavigate } from 'react-router'
import { caricaStazioni } from '../api.js'
import CartaStazione from '../components/CartaStazione.jsx'
import { etichette, statoDi, saluto, tempoFa, valore, testoOffline } from '../logica/testi.js'
import {
  IconaStazione, IconaAllarme, IconaPiu, IconaMappa, IconaCerca, IconaFreccia, IconaFoglia,
} from '../components/Icone.jsx'
import './Home.css'

// Colori dell'anello, nello stesso ordine della legenda
const coloriStato = {
  verde: '#10b981',
  giallo: '#f59e0b',
  rosso: '#ef4444',
  offline: '#94a3b8',
  sconosciuto: '#cbd5e1',
}

// L'anello della salute delle stazioni (un SVG disegnato a mano), nel riquadro bianco vicino al benvenuto
// Ogni stato è un pezzo di circonferenza: stroke-dasharray = "lunghezza del pezzo, resto vuoto",
// stroke-dashoffset = da dove parte (subito dopo il pezzo precedente).
// per esempio con 2 verdi e 2 gialle su 4, ogni colore prende metà del cerchio.
// conteggi è quante stazioni ci sono per ogni stato, totale quante in tutto
function Anello({ conteggi, totale }) {
  const raggio = 62
  // la lunghezza di un cerchio è 2 × π × raggio
  const circonferenza = 2 * Math.PI * raggio
  // quanto cerchio è già occupato dai pezzi disegnati prima
  let giaDisegnato = 0
  // con zero stazioni si dividerebbe per zero e verrebbe NaN, allora scriviamo 0
  const percentuale = totale === 0 ? 0 : Math.round((conteggi.verde / totale) * 100)

  return (
    <div className="anello">
      <svg viewBox="0 0 160 160">
        {/* il cerchio di fondo grigio chiaro, si vede dove non ci sono pezzi colorati */}
        <circle cx="80" cy="80" r={raggio} fill="none" stroke="#eef3f0" strokeWidth="16" />
        {Object.keys(coloriStato).map((stato) => {
          const quanti = conteggi[stato]
          // nessuna stazione in questo stato, non c'è niente da disegnare
          if (!quanti) return null
          const lunghezza = (quanti / totale) * circonferenza
          // il - 3 lascia un piccolo spazio vuoto tra un pezzo e l'altro.
          // con rotate(-90) si parte dall'alto come in un orologio, invece che da destra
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

// i bottoni per filtrare per stato, sopra le carte: a sinistra il valore del filtro, a destra il testo del bottone.
// '' vuol dire "Tutte", cioè nessun filtro. L'ordine è quello in cui compaiono
const filtriStato = [
  ['', 'Tutte'],
  ['verde', etichette.verde],
  ['giallo', etichette.giallo],
  ['rosso', etichette.rosso],
  ['offline', etichette.offline],
  ['sconosciuto', 'Senza dati'],
]

// la prop utente è il profilo di chi è entrato, ci serve per il saluto
function Home({ utente }) {
  // le carte che arrivano dal backend. null vuol dire che non sono ancora arrivate, che è diverso da [] (nessuna stazione)
  const [carte, setCarte] = useState(null)
  const [errore, setErrore] = useState('')

  // i filtri e la ricerca (FE-3), '' vuol dire nessun filtro su quella voce.
  // il campo lo salviamo come testo perché <select> lavora sempre con i testi
  const [cerca, setCerca] = useState('')
  const [filtroCampo, setFiltroCampo] = useState('')
  const [filtroColtura, setFiltroColtura] = useState('')
  const [filtroStato, setFiltroStato] = useState('')
  const [vista, setVista] = useState('griglia')   // 'griglia' | 'elenco'

  const vaiA = useNavigate()

  // chiediamo le stazioni dopo che la pagina è stata disegnata, una volta sola quando la Home compare.
  // senza useEffect la richiesta partirebbe a ogni ridisegno, e ogni risposta ne farebbe partire un altro, all'infinito
  useEffect(() => {
    async function carica() {
      try {
        setCarte(await caricaStazioni())
      } catch (e) {
        if (e.stato === 401) {
          // 401 vuol dire sessione scaduta (magari il server si è riavviato), quindi al login
          vaiA('/login')
        } else {
          setErrore(e.message)
        }
      }
    }
    carica()
  }, [vaiA])

  // i numeri del cruscotto.
  // useMemo si ricorda il risultato e lo ricalcola solo se cambia quello tra le [], qui carte.
  // la pagina si ridisegna a ogni lettera scritta nella ricerca, ma i numeri dipendono solo dalle carte
  // e rifare i conti ogni volta sarebbe inutile
  const riepilogo = useMemo(() => {
    if (!carte) return null
    // per ogni carta aggiungiamo 1 al contatore del suo stato (tipo conteggi['verde']++)
    const conteggi = { verde: 0, giallo: 0, rosso: 0, sconosciuto: 0, offline: 0 }
    for (const c of carte) conteggi[statoDi(c)]++

    // Le stazioni da guardare per prime: pericolo, poi attenzione, poi offline
    const ordine = { rosso: 0, giallo: 1, offline: 2 }
    // in controlla se la chiave c'è nell'oggetto. Verde e sconosciuto non ci sono, quindi vengono scartati.
    // sort mette prima il numero più basso: rosso (0), giallo (1), offline (2)
    const daGuardare = carte
      .filter((c) => statoDi(c) in ordine)
      .sort((a, b) => ordine[statoDi(a)] - ordine[statoDi(b)])

    // le voci delle tendine: solo i campi e le colture che l'utente ha davvero nelle sue stazioni.
    // due stazioni nello stesso campo non devono fare due voci uguali, .some() e .includes() servono a evitare i doppioni
    const campi = []
    const colture = []
    for (const c of carte) {
      if (c.idCampo !== null && !campi.some((x) => x.id === c.idCampo)) {
        campi.push({ id: c.idCampo, nome: c.nomeCampo })
      }
      for (const col of c.colture) if (!colture.includes(col)) colture.push(col)
    }
    colture.sort()

    return { conteggi, daGuardare, campi, colture }
  }, [carte])

  // la pagina può essere in errore, in caricamento o pronta: il primo caso che vale esce subito con return
  if (errore) {
    return (
      <>
        <div className="pagina-testa"><div><h1>Panoramica</h1></div></div>
        <p className="messaggio-errore"><IconaAllarme dimensione={18} /> {errore}</p>
      </>
    )
  }

  // mentre aspettiamo i dati facciamo vedere dei rettangoli grigi (lo "scheletro") al posto del benvenuto e delle carte
  if (carte === null) {
    return (
      <div className="caricamento-pagina">
        <div className="scheletro" style={{ height: 150 }} />
        <div className="scheletro" style={{ height: 380 }} />
      </div>
    )
  }

  const totale = carte.length
  // tiriamo fuori dal riepilogo i pezzi che servono, così nel JSX scriviamo meno
  const { conteggi, daGuardare, campi, colture } = riepilogo

  // le carte da far vedere. Il filtro lo fa tutto il browser, tanto le carte le abbiamo già.
  // una carta passa se supera tutti i controlli, e un filtro vuoto ('') fa passare tutto.
  // toLowerCase su tutti e due i testi, così cercando "nord" si trova anche "Uliveto Nord"
  const carteFiltrate = carte.filter((c) =>
    (cerca === '' || c.nome.toLowerCase().includes(cerca.toLowerCase())) &&
    (filtroCampo === '' || String(c.idCampo) === filtroCampo) &&
    (filtroColtura === '' || c.colture.includes(filtroColtura)) &&
    (filtroStato === '' || statoDi(c) === filtroStato)
  )
  // c'è almeno un filtro scelto? un testo vuoto conta come falso, uno pieno come vero. Serve per far vedere "Azzera"
  const filtriAttivi = cerca || filtroCampo || filtroColtura || filtroStato

  function azzeraFiltri() {
    setCerca('')
    setFiltroCampo('')
    setFiltroColtura('')
    setFiltroStato('')
  }

  return (
    <>
      {/* la testa della pagina: il benvenuto (verde) e il riquadro bianco con l'anello, uno vicino all'altro */}
      <div className="home-testa">
        <section className="home-hero">
          <div className="home-hero-testo">
            <h1>{saluto()}, {utente.nomeUtente}</h1>
            {/* il riepilogo delle stazioni lo fa l'anello qui vicino, la frase serve solo se non ce ne sono */}
            {totale === 0 && <p>Collega la prima stazione per iniziare a monitorare i tuoi campi.</p>}
            <div className="pagina-azioni">
              <button onClick={() => vaiA('/aggiungi-stazione')}><IconaPiu dimensione={18} /> Aggiungi stazione</button>
              {/* la mappa c'è solo con almeno 2 stazioni, come avevamo scritto nel PDF */}
              {totale > 1 && (
                <button type="button" onClick={() => vaiA('/mappa')}><IconaMappa dimensione={18} /> Apri mappa</button>
              )}
            </div>
          </div>
          {/* senza stazioni l'anello non c'è e resta la decorazione di prima (onde e foglia).
              con aria-hidden i lettori di schermo la saltano */}
          {totale === 0 && (
            <div className="home-hero-arte" aria-hidden="true">
              <span className="onda o1" />
              <span className="onda o2" />
              <span className="onda o3" />
              <span className="foglia-grande"><IconaFoglia dimensione={64} /></span>
            </div>
          )}
        </section>

        {/* l'anello della salute con la legenda, in un riquadro bianco perché sul bianco i colori si distinguono bene
            (sul verde del benvenuto il verde "In salute" si confondeva). "Senza dati" c'è solo se serve */}
        {totale > 0 && (
          <section className="pannello home-salute">
            <Anello conteggi={conteggi} totale={totale} />
            <ul className="legenda">
              {Object.keys(coloriStato)
                .filter((s) => s !== 'sconosciuto' || conteggi.sconosciuto > 0)
                .map((s) => (
                  <li key={s}>
                    <span className="legenda-punto" style={{ background: coloriStato[s] }} />
                    {s === 'sconosciuto' ? 'Senza dati' : etichette[s]}
                    <strong>{conteggi[s]}</strong>
                  </li>
                ))}
            </ul>
          </section>
        )}
      </div>

      {totale === 0 ? (
        /* nessuna stazione: un invito solo, chiaro */
        <div className="pannello vuoto">
          <span className="icona-grande"><IconaStazione dimensione={34} /></span>
          <h3>Nessuna stazione attiva</h3>
          <p>Le stazioni misurano suolo, aria e pioggia e inviano i dati alla piattaforma ogni ora.</p>
          <button onClick={() => vaiA('/aggiungi-stazione')}><IconaPiu dimensione={18} /> Collega la prima stazione</button>
          <p>Non hai ancora una stazione? <Link to="/contatta?tipo=stazione">Contatta il team vendite</Link></p>
        </div>
      ) : (
        <>
          {/* "Richiedono attenzione", compare solo se c'è qualcosa da guardare */}
          {daGuardare.length > 0 && (
            <section className="pannello home-attenzione">
              <div className="pannello-testa">
                <h2><span className="icona-tondo"><IconaAllarme dimensione={18} /></span>Richiedono attenzione</h2>
                <span className="conta">{daGuardare.length}</span>
              </div>
              <ul className="lista-avvisi">
                {daGuardare.map((c) => {
                  const s = statoDi(c)
                  return (
                    <li key={c.idStazione}>
                      {/* tutta la riga è un link alla stazione, un clic e ci sei */}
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
            </section>
          )}

          {/* le tue stazioni */}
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

            {/* i bottoni per filtrare per stato, col numero dentro (hanno preso il posto dei vecchi riquadri in alto).
                stanno sopra le carte, così cliccandoli si vede subito il risultato.
                "Senza dati" compare solo se c'è almeno una stazione senza dati.
                aria-pressed dice ai lettori di schermo se il bottone è acceso */}
            <div className="stati" role="group" aria-label="Filtra per stato">
              {filtriStato
                .filter(([s]) => s !== 'sconosciuto' || conteggi.sconosciuto > 0)
                .map(([s, testo]) => (
                  <button
                    type="button"
                    key={s || 'tutte'}
                    className={`stato-filtro stato-${s || 'tutte'} ${filtroStato === s ? 'scelto' : ''}`}
                    aria-pressed={filtroStato === s}
                    onClick={() => setFiltroStato(s)}
                  >
                    {s && <span className="stato-punto" />}
                    {testo}
                    <strong>{s ? conteggi[s] : totale}</strong>
                  </button>
                ))}
            </div>

            {/* la ricerca e le tendine (campo e coltura) */}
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
              {filtriAttivi && (
                <button type="button" className="bottone-fantasma" onClick={azzeraFiltri}>Azzera</button>
              )}
            </div>

            {/* le carte (o la tabella), oppure "nessun risultato" se i filtri tolgono tutto */}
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
                        // tutta la riga si può cliccare e apre la pagina della stazione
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
