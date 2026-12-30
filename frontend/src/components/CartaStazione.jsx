// UNA carta della panoramica: nome, stato, i 4 valori principali con una barra
// di riferimento e quando è arrivata l'ultima misura. Tutta la carta è un link al dettaglio.
// Non chiede niente al backend, i dati glieli passa la Home con le props.
// I nomi sono quelli del JSON del backend (CartaStazioneDto)
import { Link } from 'react-router'
import { etichette, valore, testoOffline, tempoFa, statoDi } from '../logica/testi.js'
import {
  IconaStazione, IconaGoccia, IconaTermometro, IconaPh, IconaPioggia, IconaOrologio, IconaFreccia,
} from './Icone.jsx'
import './CartaStazione.css'

// quanto riempire una barretta, in percentuale tra min e max.
// per esempio 20 °C tra -5 e 45 fa 50%. Math.max e Math.min la tengono sempre tra 0 e 100.
// se il sensore è guasto (null) la barra resta vuota
function percento(numero, min, max) {
  if (numero === null || numero === undefined) return 0
  return Math.min(Math.max(((numero - min) / (max - min)) * 100, 0), 100)
}

// con { stazione } dalle props prendiamo solo stazione
function CartaStazione({ stazione }) {
  // può essere null se la stazione non ha ancora mandato misure
  const misura = stazione.ultimaMisura
  // il colore lo calcola il backend (StatoService), statoDi lo mette in minuscolo per le classi CSS.
  // se la stazione è offline vince il grigio, perché i valori sono vecchi e del colore non ci si può fidare
  const stato = statoDi(stazione)

  // Riga di spiegazione: perché è di quel colore
  let nota = null
  if (stazione.offline) nota = testoOffline(stazione.ultimoContatto)
  else if (stazione.causaStato) nota = stazione.causaStato

  // I 4 valori della carta: icona, nome, testo, posizione della barretta
  const valori = misura === null ? [] : [
    { Icona: IconaGoccia, nome: 'Umidità suolo', testo: valore(misura.umiditaSuolo, '%'),
      barra: percento(misura.umiditaSuolo, 0, 100) },
    { Icona: IconaTermometro, nome: 'Temp. aria', testo: valore(misura.temperaturaAria, ' °C'),
      barra: percento(misura.temperaturaAria, -5, 45) },
    { Icona: IconaPh, nome: 'pH suolo', testo: valore(misura.phSuolo, ''),
      barra: percento(misura.phSuolo, 0, 14) },
    { Icona: IconaPioggia, nome: 'Pioggia 24 h', testo: `${stazione.pioggia24hMm} mm`,
      barra: percento(Number(stazione.pioggia24hMm), 0, 30) },
  ]

  return (
    // tutta la carta è un link alla pagina della stazione (tipo /stazione/2)
    <Link to={`/stazione/${stazione.idStazione}`} className="carta-link">
      {/* due classi: quella fissa della carta e quella del colore (tipo "carta-giallo") */}
      <article className={`carta carta-${stato}`}>
        <div className="carta-testa">
          <span className="carta-icona"><IconaStazione dimensione={20} /></span>
          <div className="carta-titolo">
            <h3>{stazione.nome}</h3>
            {/* filter(Boolean) toglie i pezzi vuoti, join li unisce con " · ", e || fa scrivere "Nessun campo" se non resta niente */}
            <p>{[stazione.nomeCampo, stazione.colture.join(', ')].filter(Boolean).join(' · ') || 'Nessun campo'}</p>
          </div>
        </div>

        <span className={`badge badge-${stato}`}>{etichette[stato]}</span>

        {nota && <p className="carta-nota">{nota}</p>}

        {misura === null ? (
          <p className="carta-vuota">In attesa della prima misura…</p>
        ) : (
          <ul className="carta-valori">
            {/* una riga per ognuno dei 4 valori preparati sopra, la larghezza della barretta è la percentuale */}
            {valori.map(({ Icona, nome, testo, barra }) => (
              <li key={nome}>
                <span className="carta-valore-nome"><Icona dimensione={15} />{nome}</span>
                <strong>{testo}</strong>
                <span className="carta-barra"><span style={{ width: `${barra}%` }} /></span>
              </li>
            ))}
          </ul>
        )}

        <div className="carta-piede">
          <span>
            <IconaOrologio dimensione={14} />
            {misura ? `Aggiornata ${tempoFa(misura.dataRicezione)}` : 'Mai aggiornata'}
            {stazione.staPiovendo && <em className="carta-piove">· piove</em>}
          </span>
          <span className="carta-apri">Dettagli <IconaFreccia dimensione={14} /></span>
        </div>
      </article>
    </Link>
  )
}

export default CartaStazione
