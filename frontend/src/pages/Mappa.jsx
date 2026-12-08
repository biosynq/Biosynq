// Pagina Mappa (FE-4): tutte le stazioni dell'utente come pallini colorati sulla cartina.
// Usa gli stessi dati della Home (GET /api/v1/stazioni), che ora contengono anche latitudine e longitudine.
// Come promesso nel PDF, la mappa compare solo a chi ha almeno 2 stazioni.
import { useEffect, useState } from 'react'
import { Link, useNavigate } from 'react-router'
// react-leaflet: i pezzi della mappa sotto forma di componenti React
import { MapContainer, TileLayer, CircleMarker, Popup } from 'react-leaflet'
// Lo stile di Leaflet (posizione dei quadratini, bottoni + e −, fumetti): senza, la mappa esce "a pezzi"
import 'leaflet/dist/leaflet.css'
import { caricaStazioni } from '../api.js'
import { etichette } from '../logica/testi.js'
import './Mappa.css'

// Stessi colori della striscia delle carte (CartaStazione.css), così pallino e carta coincidono.
const colori = {
  verde: '#2e7d32',
  giallo: '#f9a825',
  rosso: '#c62828',
  sconosciuto: '#9e9e9e',
  offline: '#616161',
}

function Mappa() {
  // Come nella Home: null = dati non ancora arrivati, [] = nessuna stazione.
  const [carte, setCarte] = useState(null)
  const [errore, setErrore] = useState('')
  const vaiA = useNavigate()

  // Stesso caricamento della Home: una volta sola, quando la pagina compare.
  useEffect(() => {
    async function carica() {
      try {
        setCarte(await caricaStazioni())
      } catch (e) {
        if (e.stato === 401) {
          vaiA('/login')
        } else {
          setErrore(e.message)
        }
      }
    }
    carica()
  }, [vaiA])

  if (errore) {
    return (
      <section>
        <h2>Mappa delle stazioni</h2>
        <p className="messaggio-errore">{errore}</p>
      </section>
    )
  }

  if (carte === null) {
    return (
      <section>
        <h2>Mappa delle stazioni</h2>
        <p>Caricamento…</p>
      </section>
    )
  }

  // Regola del PDF: mappa solo per chi ha più stazioni.
  if (carte.length < 2) {
    return (
      <section>
        <h2>Mappa delle stazioni</h2>
        <p>La mappa è riservata ad utenti con almeno 2 stazioni.</p>
      </section>
    )
  }

  // Solo le stazioni con una posizione possono diventare un pallino.
  // != null scarta sia null sia undefined (posizione mai scelta).
  const conPosizione = carte.filter((c) => c.latitudine != null && c.longitudine != null)
  const senzaPosizione = carte.length - conPosizione.length

  // Avviso sotto la mappa (o al suo posto), al singolare o al plurale.
  const avviso = senzaPosizione === 1
    ? '1 stazione non ha ancora una posizione: puoi sceglierla da "Modifica stazione".'
    : `${senzaPosizione} stazioni non hanno ancora una posizione: puoi sceglierla da "Modifica stazione".`

  if (conPosizione.length === 0) {
    return (
      <section>
        <h2>Mappa delle stazioni</h2>
        <p>{avviso}</p>
      </section>
    )
  }

  // Leaflet vuole i punti come [latitudine, longitudine].
  const punti = conPosizione.map((c) => [c.latitudine, c.longitudine])

  // Cosa inquadrare all'apertura:
  //  - più punti → bounds = il rettangolo più piccolo che li contiene tutti (Leaflet sceglie lo zoom);
  //  - un punto solo → un rettangolo non esiste: centriamo su di lui con uno zoom da "paese".
  const inquadratura = punti.length > 1
    ? { bounds: punti, boundsOptions: { padding: [40, 40] } }
    : { center: punti[0], zoom: 13 }

  return (
    <section>
      <h2>Mappa delle stazioni</h2>

      {/* MapContainer = la cornice della mappa. {...inquadratura} "spacchetta" l'oggetto:
          è come scrivere bounds={...} boundsOptions={...} oppure center={...} zoom={...}. */}
      <MapContainer {...inquadratura} className="mappa">
        {/* TileLayer = lo sfondo: i quadratini di cartina scaricati da OpenStreetMap.
            {z}/{x}/{y} li riempie Leaflet (zoom, colonna, riga). La scritta © è obbligatoria. */}
        <TileLayer
          url="https://tile.openstreetmap.org/{z}/{x}/{y}.png"
          attribution='&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a>'
        />

        {conPosizione.map((c) => {
          // Stessa regola delle carte: se è offline vince il grigio.
          const stato = c.offline ? 'offline' : c.stato.toLowerCase()
          return (
            // CircleMarker = un cerchio disegnato (non un'immagine): si colora facilmente.
            // radius in pixel: resta della stessa grandezza a ogni zoom.
            <CircleMarker
              key={c.idStazione}
              center={[c.latitudine, c.longitudine]}
              radius={10}
              pathOptions={{ color: '#ffffff', weight: 2, fillColor: colori[stato], fillOpacity: 1 }}
            >
              {/* Popup = il fumetto che si apre cliccando il pallino */}
              <Popup>
                <strong>{c.nome}</strong>
                <br />
                {etichette[stato]}
                <br />
                <Link to={`/stazione/${c.idStazione}`}>Apri</Link>
              </Popup>
            </CircleMarker>
          )
        })}
      </MapContainer>

      {senzaPosizione > 0 && <p className="mappa-avviso">{avviso}</p>}
    </section>
  )
}

export default Mappa
