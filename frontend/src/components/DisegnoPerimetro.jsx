// Mappa per DISEGNARE il perimetro di un campo: ogni clic aggiunge un angolo, Leaflet unisce gli angoli
// e colora l'interno. Come SceltaPosizione, non salva niente da sola: passa gli angoli alla pagina
// che la usa (Campi), che li manderà al backend quando l'utente preme il suo bottone.
import { MapContainer, TileLayer, CircleMarker, Polygon, useMapEvents } from 'react-leaflet'
import 'leaflet/dist/leaflet.css'
import './DisegnoPerimetro.css'

// Stessa partenza di SceltaPosizione: la zona di Bari, vista dall'alto.
const CENTRO_INIZIALE = [41.11, 16.87]

// Componente "invisibile" che ascolta i clic sulla mappa (stessa idea di SceltaPosizione).
function AscoltaClic({ alClic }) {
  useMapEvents({
    click(e) {
      alClic({ lat: e.latlng.lat, lng: e.latlng.lng })
    },
  })
  return null
}

// punti    = gli angoli già messi, [{ lat, lng }, ...] (array vuoto = niente disegnato)
// alCambio = funzione della pagina da chiamare con il NUOVO array di angoli
function DisegnoPerimetro({ punti, alCambio }) {
  // Clic sulla mappa → stesso array con un angolo in più in fondo.
  // [...punti, nuovo] crea un array NUOVO: in React lo stato non si modifica "sul posto" (niente push),
  // altrimenti React non si accorge che è cambiato e non ridisegna.
  function aggiungi(nuovo) {
    alCambio([...punti, nuovo])
  }

  // slice(0, -1) = tutti tranne l'ultimo (anche questo crea un array nuovo).
  function annullaUltimo() {
    alCambio(punti.slice(0, -1))
  }

  // All'apertura: se c'è già un perimetro lo inquadriamo tutto (bounds, come nella pagina Mappa),
  // altrimenti partiamo da Bari. Leaflet accetta i punti anche come { lat, lng }, non solo [lat, lng].
  const inquadratura = punti.length > 1
    ? { bounds: punti, boundsOptions: { padding: [30, 30] } }
    : { center: CENTRO_INIZIALE, zoom: 9 }

  // Testo sotto la mappa: dice all'utente a che punto è.
  let nota
  if (punti.length === 0) {
    nota = 'Clicca sulla mappa sugli angoli del campo, uno dopo l\'altro.'
  } else if (punti.length < 3) {
    nota = `${punti.length} ${punti.length === 1 ? 'angolo' : 'angoli'}: ne servono almeno 3.`
  } else {
    nota = `${punti.length} angoli. Puoi aggiungerne altri o salvare.`
  }

  return (
    <div className="disegno-perimetro-guscio">
      <MapContainer {...inquadratura} className="disegno-perimetro">
        <TileLayer
          url="https://tile.openstreetmap.org/{z}/{x}/{y}.png"
          attribution='&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a>'
        />
        <AscoltaClic alClic={aggiungi} />

        {/* Polygon = la forma: unisce gli angoli nell'ordine dato, chiude da solo l'ultimo col primo
            e colora l'interno (fillOpacity 0.3 = trasparente, si vede la cartina sotto).
            Blu e non verde: nella pagina Mappa il verde vuol dire "stazione a posto".
            Con 2 soli angoli Leaflet disegna una linea: va bene come "anteprima". */}
        {punti.length >= 2 && (
          <Polygon
            positions={punti}
            pathOptions={{ color: '#0284c7', weight: 2, fillColor: '#0284c7', fillOpacity: 0.3 }}
          />
        )}

        {/* Un pallino piccolo su ogni angolo, così si vede dove si è cliccato.
            key = indice: qui va bene, perché gli angoli si aggiungono e si tolgono solo in fondo. */}
        {punti.map((p, i) => (
          <CircleMarker
            key={i}
            center={p}
            radius={5}
            pathOptions={{ color: '#ffffff', weight: 2, fillColor: '#0284c7', fillOpacity: 1 }}
          />
        ))}
      </MapContainer>

      <div className="disegno-perimetro-piede">
        <p className="disegno-perimetro-nota">{nota}</p>

      {/* type="button" è IMPORTANTE: questa mappa starà anche dentro il <form> di creazione,
          e un bottone in un form senza type è "submit" → premendolo si creerebbe il campo. */}
      <button type="button" className="piccolo" onClick={annullaUltimo} disabled={punti.length === 0}>
        Annulla ultimo punto
      </button>
      </div>
    </div>
  )
}

export default DisegnoPerimetro
