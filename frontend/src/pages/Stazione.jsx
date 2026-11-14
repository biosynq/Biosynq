// Pagina di dettaglio di una stazione: valori attuali, grafici dello storico
// e suggerimenti dell'AI (grafici e suggerimenti arriveranno nei prossimi passi).
import { useParams, Link } from 'react-router'
import { stazioniFinte } from '../dati/stazioniFinte.js'

function Stazione() {
  // useParams legge le parti variabili dell'indirizzo: per /stazione/2 → { id: '2' }
  const { id } = useParams()

  // Cerco nei dati finti la stazione con quell'id.
  // Number(id) perché dall'indirizzo arriva una stringa ('2'), negli oggetti è un numero (2)
  const stazione = stazioniFinte.find((s) => s.id === Number(id))

  // Indirizzo con un id che non esiste (es. /stazione/99)
  if (!stazione) {
    return (
      <section>
        <h2>Stazione non trovata</h2>
        <Link to="/">Torna alla home</Link>
      </section>
    )
  }

  const misura = stazione.ultimaMisura

  return (
    <section>
      <Link to="/">← Tutte le stazioni</Link>
      <h2>{stazione.nome}</h2>
      <p>{stazione.coltura} · {stazione.area}</p>

      <h3>Valori attuali</h3>
      <ul>
        <li>Temperatura aria: {misura.tempAria} °C</li>
        <li>Umidità aria: {misura.umidAria}%</li>
        <li>Temperatura suolo: {misura.tempSuolo} °C</li>
        <li>Umidità suolo: {misura.umidSuolo}%</li>
        <li>pH: {misura.ph}</li>
        <li>Pioggia 24h: {misura.pioggiaMm} mm</li>
      </ul>

      {/* Impegno dello stato dell'arte: NPK presentato come indicativo */}
      <h3>Nutrienti (valori indicativi)</h3>
      <ul>
        <li>Azoto (N): {misura.n} mg/kg</li>
        <li>Fosforo (P): {misura.p} mg/kg</li>
        <li>Potassio (K): {misura.k} mg/kg</li>
      </ul>
    </section>
  )
}

export default Stazione
