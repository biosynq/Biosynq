// Pagina 404: si vede quando l'indirizzo non corrisponde a nessuna pagina del sito (es. /pippo).
// È uguale per tutti, entrati o no: non chiede niente al backend. Il menu sopra cambia da solo (lo gestisce App).
import { Link } from 'react-router'

function NonTrovata() {
  return (
    <section>
      <h2>Pagina non trovata</h2>
      <p>L'indirizzo che hai scritto non esiste.</p>
      {/* Porta a "/": chi è entrato vede le sue stazioni, chi non è entrato
          viene mandato al login dalla Home (che riceve 401 dal backend). */}
      <Link to="/">← Torna alla pagina iniziale</Link>
    </section>
  )
}

export default NonTrovata
