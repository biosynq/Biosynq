// Componente che disegna UNA carta con i dati principali di una stazione.
// Non sa da dove arrivano i dati: li riceve dal genitore (la Home) tramite le props.
import './CartaStazione.css'

// { stazione } = prendo dalle props solo il campo "stazione"
// (equivale a scrivere function CartaStazione(props) e poi usare props.stazione)
function CartaStazione({ stazione }) {
  // Variabile di comodo per non ripetere stazione.ultimaMisura ogni volta
  const misura = stazione.ultimaMisura

  return (
    <article className="carta-stazione">
      <h3>{stazione.nome}</h3>
      <p className="carta-sottotitolo">
        {stazione.coltura} · {stazione.area}
      </p>

      {/* I valori più importanti a colpo d'occhio (il dettaglio completo
          andrà nella pagina della stazione) */}
      <ul className="carta-valori">
        <li>Umidità suolo: {misura.umidSuolo}%</li>
        <li>Temp. aria: {misura.tempAria} °C</li>
        <li>pH: {misura.ph}</li>
        <li>Pioggia 24h: {misura.pioggiaMm} mm</li>
        <li>Umidità aria: {misura.umidAria}%</li>
      </ul>
    </article>
  )
}

export default CartaStazione
