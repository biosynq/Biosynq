// Componente che disegna UNA carta con i dati principali di una stazione.
// Non sa da dove arrivano i dati: li riceve dal genitore (la Home) tramite le props.
// I nomi dei campi sono quelli del JSON del backend (CartaStazioneDto).
import { Link } from 'react-router'
import { etichette, valore, testoOffline } from '../logica/testi.js'
import './CartaStazione.css'

// { stazione } = prendo dalle props solo il campo "stazione"
// (equivale a scrivere function CartaStazione(props) e poi usare props.stazione)
function CartaStazione({ stazione }) {
  // Variabile di comodo; può essere null se la stazione non ha ancora mandato misure.
  const misura = stazione.ultimaMisura

  // Lo stato lo calcola il BACKEND (StatoService): arriva in maiuscolo ("GIALLO"),
  // le classi CSS e le etichette sono in minuscolo → toLowerCase().
  // Se è offline vince il grigio: i valori sono vecchi, il colore non sarebbe affidabile.
  const stato = stazione.offline ? 'offline' : stazione.stato.toLowerCase()

  // Sottotitolo, es. "Olivo, Mandorlo · Campo di prova".
  // join(', ') unisce l'array in un testo; filter(Boolean) toglie i pezzi vuoti
  // (es. nessun campo → solo "Olivo, Mandorlo", senza " · " alla fine).
  const sottotitolo = [stazione.colture.join(', '), stazione.nomeCampo]
    .filter(Boolean)
    .join(' · ')

  return (
    // Tutta la carta è un link alla pagina della stazione (es. /stazione/2)
    <Link to={`/stazione/${stazione.idStazione}`} className="carta-link">
      {/* Due classi: quella fissa della carta + quella del colore (es. "carta-giallo") */}
      <article className={`carta-stazione carta-${stato}`}>
        <span className="carta-stato">{etichette[stato]}</span>
        <h3>{stazione.nome}</h3>
        <p className="carta-sottotitolo">{sottotitolo}</p>

        {/* Perché è di quel colore: da quanto è offline, oppure la causa scritta dal backend
            (es. "Olivo: umidità del suolo sotto il minimo..."; null se è verde). */}
        {stazione.offline && <p className="carta-nota">{testoOffline(stazione.ultimoContatto)}</p>}
        {!stazione.offline && stazione.causaStato && <p className="carta-nota">{stazione.causaStato}</p>}

        {/* I valori più importanti a colpo d'occhio (il dettaglio completo
            è nella pagina della stazione). Se non ci sono misure, un avviso. */}
        {misura === null ? (
          <p className="carta-nota">Nessuna misura ancora</p>
        ) : (
          <ul className="carta-valori">
            <li>Umidità suolo: {valore(misura.umiditaSuolo, '%')}</li>
            <li>Temp. aria: {valore(misura.temperaturaAria, ' °C')}</li>
            <li>pH: {valore(misura.phSuolo, '')}</li>
            <li>
              Pioggia 24h: {stazione.pioggia24hMm} mm
              {stazione.staPiovendo && ' (sta piovendo)'}
            </li>
            <li>Umidità aria: {valore(misura.umiditaAria, '%')}</li>
          </ul>
        )}
      </article>
    </Link>
  )
}

export default CartaStazione
