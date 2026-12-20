// Mappa piccola per scegliere DOVE si trova una stazione (FE-4): clic sulla mappa = il punto si sposta lì.
// Non salva niente da sola: avvisa la pagina che la usa (ModificaStazione), che manderà il punto
// al backend solo quando l'utente preme "Salva".
import { MapContainer, TileLayer, CircleMarker, useMapEvents } from 'react-leaflet'
import 'leaflet/dist/leaflet.css'
import './SceltaPosizione.css'

// Dove si apre la mappa se la stazione non ha ancora una posizione: la zona di Bari, vista dall'alto.
const CENTRO_INIZIALE = [41.11, 16.87]

// Componente "invisibile": non disegna niente, ascolta solo i clic sulla mappa.
// useMapEvents funziona solo DENTRO <MapContainer>: per questo è un componente a parte e non sta in SceltaPosizione.
function AscoltaClic({ alClic }) {
  useMapEvents({
    // e.latlng = il punto del mondo sotto il mouse, già tradotto da Leaflet in { lat, lng }
    click(e) {
      alClic(e.latlng.lat, e.latlng.lng)
    },
  })
  return null
}

// latitudine, longitudine = il punto attuale (null = non ancora scelto)
// alCambio = funzione della pagina da chiamare con il punto nuovo
function SceltaPosizione({ latitudine, longitudine, alCambio }) {
  const haPosizione = latitudine != null && longitudine != null

  return (
    <div>
      {/* center e zoom contano solo all'apertura: dopo, l'utente sposta e ingrandisce la mappa come vuole.
          Con un punto già scelto partiamo da lì e più vicini (15), altrimenti da Bari e più lontani (9). */}
      <MapContainer
        center={haPosizione ? [latitudine, longitudine] : CENTRO_INIZIALE}
        zoom={haPosizione ? 15 : 9}
        className="scelta-posizione"
      >
        <TileLayer
          url="https://tile.openstreetmap.org/{z}/{x}/{y}.png"
          attribution='&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a>'
        />
        <AscoltaClic alClic={alCambio} />
        {haPosizione && (
          <CircleMarker
            center={[latitudine, longitudine]}
            radius={10}
            pathOptions={{ color: '#ffffff', weight: 3, fillColor: '#10b981', fillOpacity: 1 }}
          />
        )}
      </MapContainer>

      <p className="scelta-posizione-nota">
        {haPosizione
          ? 'Clicca sulla mappa per spostare il punto.'
          : 'Nessuna posizione: clicca sulla mappa nel punto in cui si trova la stazione.'}
      </p>
    </div>
  )
}

export default SceltaPosizione
