// Componente che disegna UNA carta con i dati principali di una stazione.
// Non sa da dove arrivano i dati: li riceve dal genitore (la Home) tramite le props.
import { Link } from 'react-router'
import './CartaStazione.css'
import { calcolaStato } from '../logica/soglie.js'

// Testo da mostrare per ogni stato (il colore da solo non basta:
// chi non distingue bene i colori deve poter leggere lo stato)
const etichette = {
  verde: 'In salute',
  giallo: 'Attenzione',
  rosso: 'Pericolo',
  sconosciuto: 'Soglie non disponibili',
}

// { stazione } = prendo dalle props solo il campo "stazione"
// (equivale a scrivere function CartaStazione(props) e poi usare props.stazione)
function CartaStazione({ stazione }) {
  // Variabile di comodo per non ripetere stazione.ultimaMisura ogni volta
  const misura = stazione.ultimaMisura
  const stato = calcolaStato(stazione) // 'verde', 'giallo', 'rosso' o 'sconosciuto'

  return (
    // Tutta la carta è un link alla pagina della stazione (es. /stazione/2)
    <Link to={`/stazione/${stazione.id}`} className="carta-link">
      {/* Due classi: quella fissa della carta + quella del colore (es. "carta-rosso") */}
      <article className={`carta-stazione carta-${stato}`}>
        <span className="carta-stato">{etichette[stato]}</span>
        <h3>{stazione.nome}</h3>
        <p className="carta-sottotitolo">
          {stazione.coltura} · {stazione.area}
        </p>

        {/* I valori più importanti a colpo d'occhio (il dettaglio completo
            è nella pagina della stazione) */}
        <ul className="carta-valori">
          <li>Umidità suolo: {misura.umidSuolo}%</li>
          <li>Temp. aria: {misura.tempAria} °C</li>
          <li>pH: {misura.ph}</li>
          <li>Pioggia 24h: {misura.pioggiaMm} mm</li>
          <li>Umidità aria: {misura.umidAria}%</li>
        </ul>
      </article>
    </Link>
  )
}

export default CartaStazione
