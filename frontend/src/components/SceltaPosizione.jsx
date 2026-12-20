// Mappa piccola per scegliere DOVE si trova una stazione (FE-4): clic sulla mappa = il punto si sposta lì.
// Non salva niente da sola: avvisa la pagina che la usa (ModificaStazione), che manderà il punto
// al backend solo quando l'utente preme "Salva".
import { MapContainer, TileLayer, CircleMarker, Polygon, useMapEvents } from 'react-leaflet'
import 'leaflet/dist/leaflet.css'
import './SceltaPosizione.css'

// Dove si apre la mappa se la stazione non ha ancora una posizione: la zona di Bari, vista dall'alto.
const CENTRO_INIZIALE = [41.11, 16.87]

// Stesso azzurro dei campi nella pagina Mappa e in DisegnoPerimetro.
const COLORE_CAMPO = '#0284c7'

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
// campi   = tutti i campi dell'utente: quelli con un perimetro si vedono come forme azzurre
// idCampo = il campo scelto nella tendina (testo, '' = nessuno): la sua forma è più evidente
function SceltaPosizione({ latitudine, longitudine, alCambio, campi, idCampo }) {
  const haPosizione = latitudine != null && longitudine != null

  // Solo i campi disegnati diventano una forma (perimetro null = mai disegnato).
  const disegnati = campi.filter((c) => c.perimetro != null)
  const scelto = disegnati.find((c) => String(c.idCampo) === idCampo)   // undefined se non è disegnato

  // Cosa inquadrare all'apertura, dal caso migliore al peggiore:
  let inquadratura
  if (scelto) {
    // 1) il campo scelto, più il punto della stazione se c'è: così si vede subito se è fuori dal campo
    const punti = scelto.perimetro.map((p) => [p.lat, p.lng])
    if (haPosizione) {
      punti.push([latitudine, longitudine])
    }
    inquadratura = { bounds: punti, boundsOptions: { padding: [30, 30] } }
  } else if (haPosizione) {
    // 2) il campo non è disegnato, ma la stazione ha già un punto: partiamo da lì, da vicino
    inquadratura = { center: [latitudine, longitudine], zoom: 15 }
  } else if (disegnati.length > 0) {
    // 3) nessun punto: tutti i campi disegnati
    const punti = disegnati.flatMap((c) => c.perimetro.map((p) => [p.lat, p.lng]))
    inquadratura = { bounds: punti, boundsOptions: { padding: [30, 30] } }
  } else {
    // 4) non sappiamo niente: la zona di Bari, da lontano
    inquadratura = { center: CENTRO_INIZIALE, zoom: 9 }
  }

  return (
    <div>
      {/* L'inquadratura conta solo all'apertura: dopo, l'utente sposta e ingrandisce la mappa come vuole.
          key={idCampo}: se cambia la key, React butta questa mappa e ne crea una nuova.
          Così, scegliendo un altro campo nella tendina, la mappa si riapre su quel campo. */}
      <MapContainer key={idCampo} {...inquadratura} className="scelta-posizione">
        <TileLayer
          url="https://tile.openstreetmap.org/{z}/{x}/{y}.png"
          attribution='&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a>'
        />
        <AscoltaClic alClic={alCambio} />

        {/* I campi, PRIMA del pallino: quello disegnato dopo sta sopra.
            Il campo scelto ha il bordo continuo ed è più colorato, gli altri sono tratteggiati e chiari.
            interactive={false} = la forma non riceve clic: si può cliccare dentro il campo per mettere il punto. */}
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
