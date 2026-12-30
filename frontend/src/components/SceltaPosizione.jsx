// La mappa piccola per scegliere dove sta una stazione (FE-4): clicchi sulla mappa e il punto si sposta lì.
// Da sola non salva niente, avvisa solo la pagina che la usa (ModificaStazione),
// che poi manda il punto al backend quando l'utente preme "Salva"
import { MapContainer, TileLayer, CircleMarker, Polygon, useMapEvents } from 'react-leaflet'
import 'leaflet/dist/leaflet.css'
import './SceltaPosizione.css'

// dove si apre la mappa se la stazione non ha ancora una posizione: la zona di Bari vista dall'alto
const CENTRO_INIZIALE = [41.11, 16.87]

// lo stesso azzurro dei campi della pagina Mappa e di DisegnoPerimetro
const COLORE_CAMPO = '#0284c7'

// Un componente "invisibile": non disegna niente, ascolta solo i clic sulla mappa.
// useMapEvents funziona solo dentro <MapContainer>, per questo l'abbiamo messo in un componente a parte
function AscoltaClic({ alClic }) {
  useMapEvents({
    // e.latlng è il punto sotto il mouse, che Leaflet ci dà già come { lat, lng }
    click(e) {
      alClic(e.latlng.lat, e.latlng.lng)
    },
  })
  return null
}

// Le props: latitudine e longitudine sono il punto di adesso (null se non è ancora stato scelto),
// alCambio è la funzione della pagina da chiamare col punto nuovo, campi sono tutti i campi dell'utente
// (quelli col perimetro si vedono come forme azzurre), idCampo è il campo scelto nella tendina,
// come testo ('' se nessuno), e la sua forma si vede di più
function SceltaPosizione({ latitudine, longitudine, alCambio, campi, idCampo }) {
  const haPosizione = latitudine != null && longitudine != null

  // diventano una forma solo i campi disegnati (se perimetro è null non è mai stato disegnato).
  // filter tiene solo gli elementi per cui la condizione è vera, find restituisce il primo che la rispetta
  const disegnati = campi.filter((c) => c.perimetro != null)
  const scelto = disegnati.find((c) => String(c.idCampo) === idCampo)   // undefined se il campo scelto non è disegnato

  // cosa far vedere quando si apre la mappa, dal caso migliore al peggiore
  let inquadratura
  if (scelto) {
    // se c'è il campo scelto inquadriamo quello, più il punto della stazione se c'è,
    // così si vede subito se la stazione è fuori dal campo. bounds vuol dire "fai stare dentro tutti questi punti"
    const punti = scelto.perimetro.map((p) => [p.lat, p.lng])
    if (haPosizione) {
      punti.push([latitudine, longitudine])
    }
    inquadratura = { bounds: punti, boundsOptions: { padding: [30, 30] } }
  } else if (haPosizione) {
    // il campo non è disegnato ma la stazione ha già un punto: partiamo da lì, zoomati
    inquadratura = { center: [latitudine, longitudine], zoom: 15 }
  } else if (disegnati.length > 0) {
    // nessun punto: inquadriamo tutti i campi disegnati.
    // flatMap mette tutti i punti di tutti i campi in un array solo
    const punti = disegnati.flatMap((c) => c.perimetro.map((p) => [p.lat, p.lng]))
    inquadratura = { bounds: punti, boundsOptions: { padding: [30, 30] } }
  } else {
    // non sappiamo niente, allora la zona di Bari vista da lontano
    inquadratura = { center: CENTRO_INIZIALE, zoom: 9 }
  }

  return (
    <div>
      {/* l'inquadratura vale solo quando si apre, dopo l'utente sposta e zooma la mappa come vuole.
          con key={idCampo}, quando cambia la key React butta via questa mappa e ne fa una nuova,
          così se si sceglie un altro campo nella tendina la mappa si riapre su quel campo.
          {...inquadratura} passa tutti i campi dell'oggetto come props (center e zoom, oppure bounds) */}
      <MapContainer key={idCampo} {...inquadratura} className="scelta-posizione">
        <TileLayer
          url="https://tile.openstreetmap.org/{z}/{x}/{y}.png"
          attribution='&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a>'
        />
        <AscoltaClic alClic={alCambio} />

        {/* i campi li disegniamo prima del pallino, perché quello disegnato dopo sta sopra.
            il campo scelto ha il bordo continuo ed è più colorato, gli altri sono tratteggiati e chiari.
            con interactive={false} la forma non prende i clic, così si può cliccare dentro il campo per mettere il punto */}
        {disegnati.map((c) => (
          <Polygon
            key={c.idCampo}
            positions={c.perimetro}
            interactive={false}
            pathOptions={c === scelto
              ? { color: COLORE_CAMPO, weight: 3, fillColor: COLORE_CAMPO, fillOpacity: 0.25 }
              : { color: COLORE_CAMPO, weight: 1.5, dashArray: '6 4', fillColor: COLORE_CAMPO, fillOpacity: 0.08 }}
          />
        ))}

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
