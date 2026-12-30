// La mappa per disegnare il perimetro di un campo: ogni clic aggiunge un angolo, e Leaflet unisce gli angoli
// e colora dentro. Come SceltaPosizione da sola non salva niente, passa gli angoli alla pagina che la usa (Campi)
// e la pagina li manda al backend quando l'utente preme il bottone
import { MapContainer, TileLayer, CircleMarker, Polygon, useMapEvents } from 'react-leaflet'
import 'leaflet/dist/leaflet.css'
import './DisegnoPerimetro.css'

// parte da dove parte SceltaPosizione, la zona di Bari vista dall'alto
const CENTRO_INIZIALE = [41.11, 16.87]

// il componente "invisibile" che ascolta i clic sulla mappa, come in SceltaPosizione
function AscoltaClic({ alClic }) {
  useMapEvents({
    click(e) {
      alClic({ lat: e.latlng.lat, lng: e.latlng.lng })
    },
  })
  return null
}

// Le props: punti sono gli angoli già messi, [{ lat, lng }, ...] (vuoto se non c'è niente),
// alCambio è la funzione della pagina da chiamare con il nuovo array di angoli
function DisegnoPerimetro({ punti, alCambio }) {
  // a ogni clic sulla mappa: lo stesso array con un angolo in più in fondo.
  // [...punti, nuovo] crea un array nuovo. In React lo stato non si modifica direttamente (niente push),
  // perché sennò React non si accorge che è cambiato e non ridisegna
  function aggiungi(nuovo) {
    alCambio([...punti, nuovo])
  }

  // slice(0, -1) prende tutti tranne l'ultimo, e anche questo crea un array nuovo
  function annullaUltimo() {
    alCambio(punti.slice(0, -1))
  }

  // quando si apre: se c'è già un perimetro lo inquadriamo tutto (con bounds, come nella pagina Mappa),
  // sennò partiamo da Bari. Leaflet accetta i punti sia come { lat, lng } sia come [lat, lng]
  const inquadratura = punti.length > 1
    ? { bounds: punti, boundsOptions: { padding: [30, 30] } }
    : { center: CENTRO_INIZIALE, zoom: 9 }

  // il testo sotto la mappa che dice all'utente a che punto è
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

        {/* Polygon è la forma: unisce gli angoli in ordine, chiude da solo l'ultimo col primo
            e colora dentro (con fillOpacity 0.3 è trasparente e si vede la cartina sotto).
            è blu e non verde perché nella pagina Mappa il verde vuol dire "stazione a posto".
            con soli 2 angoli Leaflet disegna una linea, che come anteprima va bene */}
        {punti.length >= 2 && (
          <Polygon
            positions={punti}
            pathOptions={{ color: '#0284c7', weight: 2, fillColor: '#0284c7', fillOpacity: 0.3 }}
          />
        )}

        {/* un pallino piccolo su ogni angolo, così si vede dove si è cliccato.
            come key usiamo l'indice i: di solito non si fa, ma qui va bene perché gli angoli
            si aggiungono e si tolgono solo in fondo */}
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

      {/* type="button" serve davvero: questa mappa sta anche dentro il <form> per creare il campo,
          e un bottone in un form senza type fa submit, quindi premendolo si creerebbe il campo */}
      <button type="button" className="piccolo" onClick={annullaUltimo} disabled={punti.length === 0}>
        Annulla ultimo punto
      </button>
      </div>
    </div>
  )
}

export default DisegnoPerimetro
