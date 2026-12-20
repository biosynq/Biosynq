// MAPPA (FE-4): tutte le stazioni sulla cartina, con un elenco laterale, e sotto i pallini i campi
// che hanno un perimetro, come forme azzurre trasparenti (GET /api/v1/campi).
// Cliccando una stazione nell'elenco la mappa ci vola sopra e apre il suo fumetto.
// Come scritto nello stato dell'arte, la mappa compare solo a chi ha almeno 2 stazioni.
import { useEffect, useRef, useState } from 'react'
import { Link, useNavigate } from 'react-router'
// react-leaflet: i pezzi della mappa sotto forma di componenti React
import { MapContainer, TileLayer, CircleMarker, Polygon, Popup } from 'react-leaflet'
// Lo stile di Leaflet: senza, la mappa esce "a pezzi"
import 'leaflet/dist/leaflet.css'
import { caricaStazioni, caricaCampi } from '../api.js'
import { etichette, statoDi, valore } from '../logica/testi.js'
import { IconaMappa, IconaPosizione, IconaAllarme, IconaFreccia, IconaCampi } from '../components/Icone.jsx'
import './Mappa.css'

// Il colore del pallino per ogni stato della stazione
const colori = {
  verde: '#10b981',
  giallo: '#f59e0b',
  rosso: '#ef4444',
  sconosciuto: '#94a3b8',
  offline: '#64748b',
}

// Colore dei campi: azzurro, così non si confonde con verde/giallo/rosso/grigio, che qui vogliono dire "stato".
// Stesso colore della mappa di disegno (DisegnoPerimetro).
const COLORE_CAMPO = '#0284c7'

// Sfondo cartografico OpenStreetMap (gratuito, senza chiave; i crediti sono obbligatori).
// La cartina è fatta di tanti quadratini ("tile"): {z}/{x}/{y} li riempie Leaflet con zoom, colonna e riga.
const SFONDO = 'https://tile.openstreetmap.org/{z}/{x}/{y}.png'
const CREDITI = '&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a>'

function Mappa() {
  // null = dati non ancora arrivati, [] = nessuna stazione
  const [carte, setCarte] = useState(null)
  const [errore, setErrore] = useState('')
  const [scelta, setScelta] = useState(null)   // id della stazione evidenziata
  // I campi dell'utente (servono solo quelli con un perimetro). Arrivano insieme alle stazioni.
  const [campi, setCampi] = useState([])
  // useRef = una "scatola" che conserva un valore tra un ridisegno e l'altro; il contenuto sta in .current.
  // A differenza di useState, cambiarla NON ridisegna la pagina: va bene per tenere un oggetto da comandare.
  const mappa = useRef(null)                    // l'oggetto Leaflet, per spostare la vista da codice
  const segnaposti = useRef({})                 // id stazione → cerchio Leaflet (per aprirne il fumetto)
  const vaiA = useNavigate()

  useEffect(() => {
    async function carica() {
      try {
        // Salviamo i campi PRIMA delle carte: la pagina smette di caricare quando arrivano le carte,
        // e a quel punto i campi devono esserci già.
        const stazioni = await caricaStazioni()
        const elencoCampi = await caricaCampi()
        setCampi(elencoCampi)
        setCarte(stazioni)
      } catch (e) {
        if (e.stato === 401) vaiA('/login')
        else setErrore(e.message)
      }
    }
    carica()
  }, [vaiA])

  // Clic su una stazione dell'elenco: la evidenzia, sposta la mappa su di lei (zoom 15, 0,8 secondi)
  // e apre il suo fumetto. ?. = se il pallino non c'è, non fare niente invece di dare errore.
  function volaSu(c) {
    setScelta(c.idStazione)
    if (mappa.current) {
      mappa.current.flyTo([c.latitudine, c.longitudine], 15, { duration: 0.8 })
      segnaposti.current[c.idStazione]?.openPopup()
    }
  }

  // Il titolo della pagina, messo in una variabile perché serve uguale in tutti i casi qui sotto
  const intestazione = (
    <div className="pagina-testa">
      <div>
        <span className="occhiello">Monitoraggio</span>
        <h1>Mappa delle stazioni</h1>
        <p>Posizione e stato di ogni punto di misura.</p>
      </div>
    </div>
  )

  if (errore) {
    return <>{intestazione}<p className="messaggio-errore"><IconaAllarme dimensione={18} /> {errore}</p></>
  }

  if (carte === null) {
    return <>{intestazione}<div className="scheletro" style={{ height: 560 }} /></>
  }

  // Regola dello stato dell'arte: mappa solo per chi ha più di una stazione
  if (carte.length < 2) {
    return (
      <>
        {intestazione}
        <div className="pannello vuoto">
          <span className="icona-grande"><IconaMappa dimensione={32} /></span>
          <h3>Mappa non ancora disponibile</h3>
          <p>La mappa si attiva quando hai almeno 2 stazioni.</p>
          <button onClick={() => vaiA('/aggiungi-stazione')}>Aggiungi una stazione</button>
        </div>
      </>
    )
  }

  // Solo le stazioni con una posizione diventano un pallino; le altre vanno in un elenco a parte.
  // != null scarta sia null sia undefined.
  const conPosizione = carte.filter((c) => c.latitudine != null && c.longitudine != null)
  const senzaPosizione = carte.filter((c) => c.latitudine == null || c.longitudine == null)

  // Solo i campi disegnati diventano una forma (perimetro null = mai disegnato)
  const conPerimetro = campi.filter((c) => c.perimetro != null)

  // Niente da mostrare sulla mappa: né pallini né forme
  if (conPosizione.length === 0 && conPerimetro.length === 0) {
    return (
      <>
        {intestazione}
        <div className="pannello vuoto">
          <span className="icona-grande"><IconaPosizione dimensione={32} /></span>
          <h3>Nessuna stazione posizionata</h3>
          <p>Scegli la posizione di ogni stazione da "Modifica stazione".</p>
        </div>
      </>
    )
  }

  // Nell'inquadratura le stazioni E tutti gli angoli dei campi, così nessuna forma resta tagliata.
  // flatMap = map che "appiattisce": da un elenco di elenchi di angoli a UN elenco solo.
  const punti = [
    ...conPosizione.map((c) => [c.latitudine, c.longitudine]),
    ...conPerimetro.flatMap((c) => c.perimetro.map((p) => [p.lat, p.lng])),
  ]
  // Più punti → bounds = il rettangolo più piccolo che li contiene tutti (Leaflet sceglie lo zoom).
  // Un punto solo → un rettangolo non esiste: centriamo su di lui con uno zoom da "paese".
  const inquadratura = punti.length > 1
    ? { bounds: punti, boundsOptions: { padding: [50, 50] } }
    : { center: punti[0], zoom: 13 }

  return (
    <>
      {intestazione}

      <div className="mappa-layout">
        {/* Elenco laterale */}
        <aside className="pannello mappa-elenco">
          <div className="pannello-testa">
            <div>
              <h2>Stazioni</h2>
              <p>{conPosizione.length} sulla mappa</p>
            </div>
          </div>
          <ul>
            {conPosizione.map((c) => {
              const s = statoDi(c)
              return (
                <li key={c.idStazione}>
                  <button type="button" className={scelta === c.idStazione ? 'mappa-voce scelta' : 'mappa-voce'}
                          onClick={() => volaSu(c)}>
                    <span className="mappa-punto" style={{ background: colori[s] }} />
                    <span className="mappa-voce-testo">
                      <strong>{c.nome}</strong>
                      <span>{c.nomeCampo ?? 'Nessun campo'} · {etichette[s]}</span>
                    </span>
                  </button>
                </li>
              )
            })}
          </ul>
          {/* Campi disegnati: cliccandone uno la mappa inquadra tutto il suo perimetro */}
          {conPerimetro.length > 0 && (
            <div className="mappa-campi">
              <span>Campi disegnati</span>
              {conPerimetro.map((c) => (
                <button key={c.idCampo} type="button" className="mappa-voce"
                        onClick={() => mappa.current?.flyToBounds(c.perimetro.map((p) => [p.lat, p.lng]), { padding: [40, 40], duration: 0.8 })}>
                  <span className="mappa-campo-icona"><IconaCampi dimensione={14} /></span>
                  <span className="mappa-voce-testo">
                    <strong>{c.nomeCampo}</strong>
                    <span>{c.perimetro.length} angoli</span>
                  </span>
                </button>
              ))}
            </div>
          )}
          {senzaPosizione.length > 0 && (
            <div className="mappa-senza">
              <span>Senza posizione</span>
              {senzaPosizione.map((c) => (
                <Link key={c.idStazione} to={`/stazione/${c.idStazione}/modifica`}>
                  {c.nome} <IconaFreccia dimensione={13} />
                </Link>
              ))}
            </div>
          )}
        </aside>

        {/* La mappa */}
        <div className="mappa-cornice">
          {/* {...inquadratura} "spacchetta" l'oggetto: è come scrivere bounds={...} oppure center={...} zoom={...}.
              ref={mappa} mette l'oggetto Leaflet nella scatola mappa, per poterlo comandare da volaSu. */}
          <MapContainer {...inquadratura} className="mappa" ref={mappa} scrollWheelZoom>
            <TileLayer url={SFONDO} attribution={CREDITI} />
            {/* PRIMA i campi e POI i pallini: Leaflet disegna nell'ordine in cui li trova,
                e quello disegnato dopo sta sopra. Così i pallini non finiscono sotto le forme. */}
            {conPerimetro.map((c) => (
              <Polygon
                key={c.idCampo}
                positions={c.perimetro}
                pathOptions={{ color: COLORE_CAMPO, weight: 2, dashArray: '6 4', fillColor: COLORE_CAMPO, fillOpacity: 0.14 }}
              >
                <Popup>
                  <div className="fumetto">
                    <span className="badge badge-sconosciuto">Campo</span>
                    <strong>{c.nomeCampo}</strong>
                    <span className="fumetto-sotto">{c.numeroStazioni === 1 ? '1 stazione' : `${c.numeroStazioni} stazioni`}</span>
                    <Link to="/campi">Gestisci campi →</Link>
                  </div>
                </Popup>
              </Polygon>
            ))}
            {conPosizione.map((c) => {
              const s = statoDi(c)
              const m = c.ultimaMisura
              return (
                // CircleMarker = un cerchio disegnato: radius in pixel, quindi resta uguale a ogni zoom.
                // Quello scelto è più grande. ref salva ogni cerchio in segnaposti, con l'id della stazione come chiave.
                <CircleMarker
                  key={c.idStazione}
                  center={[c.latitudine, c.longitudine]}
                  radius={scelta === c.idStazione ? 13 : 10}
                  ref={(cerchio) => { segnaposti.current[c.idStazione] = cerchio }}
                  eventHandlers={{ click: () => setScelta(c.idStazione) }}
                  pathOptions={{ color: '#ffffff', weight: 3, fillColor: colori[s], fillOpacity: 1, className: `segnaposto segnaposto-${s}` }}
                >
                  <Popup>
                    <div className="fumetto">
                      <span className={`badge badge-${s}`}>{etichette[s]}</span>
                      <strong>{c.nome}</strong>
                      <span className="fumetto-sotto">{[c.nomeCampo, c.colture.join(', ')].filter(Boolean).join(' · ')}</span>
                      {m && (
                        <div className="fumetto-valori">
                          <span>Umidità <b>{valore(m.umiditaSuolo, '%')}</b></span>
                          <span>Aria <b>{valore(m.temperaturaAria, '°')}</b></span>
                          <span>pH <b>{valore(m.phSuolo, '')}</b></span>
                        </div>
                      )}
                      <Link to={`/stazione/${c.idStazione}`}>Apri dettaglio →</Link>
                    </div>
                  </Popup>
                </CircleMarker>
              )
            })}
          </MapContainer>

          {/* Legenda sopra la mappa */}
          <div className="mappa-legenda">
            {['verde', 'giallo', 'rosso', 'offline'].map((s) => (
              <span key={s}><i style={{ background: colori[s] }} />{etichette[s]}</span>
            ))}
            {conPerimetro.length > 0 && (
              <span><i className="legenda-campo" />Campo</span>
            )}
          </div>
        </div>
      </div>
    </>
  )
}

export default Mappa
