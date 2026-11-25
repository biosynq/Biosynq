// Componente che disegna UNA carta con i dati principali di una stazione.
// Non sa da dove arrivano i dati: li riceve dal genitore (la Home) tramite le props.
// I nomi dei campi sono quelli del JSON del backend (CartaStazioneDto).
import { Link } from 'react-router'
import './CartaStazione.css'

// Testo da mostrare per ogni stato (il colore da solo non basta:
// chi non distingue bene i colori deve poter leggere lo stato)
const etichette = {
  verde: 'In salute',
  giallo: 'Attenzione',
  rosso: 'Pericolo',
  sconosciuto: 'Stato non disponibile',
  offline: 'Offline',
}

// Un valore del sensore con la sua unità, oppure "n.d." (non disponibile) se il sensore
// era guasto: il backend in quel caso manda null (mai 0, che sarebbe una misura vera).
function valore(numero, unita) {
  if (numero === null || numero === undefined) {
    return 'n.d.'
  }
  return `${numero}${unita}`
}

// Testo per una stazione offline, es. "Nessun segnale da 5 ore".
function testoOffline(ultimoContatto) {
  if (!ultimoContatto) {
    return 'Non si è mai collegata'
  }
  // new Date(...) legge l'orario del JSON (in UTC, es. "2026-11-25T15:00:17Z").
  // Sottraendo due date si ottengono i millisecondi passati; 3.600.000 ms = 1 ora.
  const ore = Math.floor((Date.now() - new Date(ultimoContatto)) / 3600000)
  if (ore < 24) {
    return `Nessun segnale da ${ore} ore`
  }
  return `Nessun segnale da ${Math.floor(ore / 24)} giorni`
}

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
