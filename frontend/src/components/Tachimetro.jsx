// UN tachimetro: mezzo quadrante con la zona ideale della coltura in verde,
// le zone di attenzione ai lati e una lancetta che indica il valore attuale.
// Usato 3 volte nella pagina della stazione (umidità suolo, temperatura aria, pH).
// Le fasce seguono la STESSA regola di StatoService nel backend:
//   dentro [min, max] = verde; fuori fino a 1/4 dell'ampiezza = giallo; oltre = rosso.
import { valore as testoValore } from '../logica/testi.js'
import './Tachimetro.css'

// Centro (CX, CY) e raggio (R) del quadrante. Il foglio del disegno è largo 200 e alto 118 (viewBox).
const CX = 100
const CY = 104
const R = 80

// Le coordinate di un punto sull'arco: frazione 0 = tutto a sinistra, 0.5 = in alto, 1 = tutto a destra.
// È la formula del cerchio: x = centro + raggio × coseno, y = centro - raggio × seno
// (meno, perché in un disegno SVG la y cresce verso il BASSO).
function punto(frazione, raggio = R) {
  const angolo = Math.PI * (1 - frazione)          // 180° → 0°
  return [CX + raggio * Math.cos(angolo), CY - raggio * Math.sin(angolo)]
}

// Il pezzo di arco tra due frazioni. M = vai al punto di partenza, A = arco di cerchio fino al punto di arrivo.
function arco(da, a) {
  const [x1, y1] = punto(da)
  const [x2, y2] = punto(a)
  return `M ${x1} ${y1} A ${R} ${R} 0 0 1 ${x2} ${y2}`
}

// nome   = es. 'Umidità suolo';  valore = il numero misurato, null se il sensore è guasto
// unita  = es. '%', ' °C', '';   Icona  = il disegnino accanto al nome
// soglia = { min, max } da sogliaComune, oppure null
// spento = true se la stazione è offline → tutto grigio (il valore è vecchio)
function Tachimetro({ nome, valore, unita, soglia, spento, Icona }) {
  const classe = spento ? 'tachimetro tachimetro-spento' : 'tachimetro'

  // Senza soglie, o con colture che non hanno una zona in comune (min più alto del max),
  // non possiamo disegnare le fasce: mostriamo solo il numero.
  if (soglia === null || soglia.min >= soglia.max) {
    return (
      <div className={classe}>
        <p className="tachimetro-nome">{Icona && <Icona dimensione={16} />}{nome}</p>
        <p className="tachimetro-valore solo">{testoValore(valore, unita)}</p>
        <p className="tachimetro-ideale">Nessuna soglia definita</p>
      </div>
    )
  }

  // Es. umidità ideale 15–35 → quarto = 5, quadrante da 5 a 45:
  // ogni fascia rossa e gialla è larga un quarto e il verde occupa metà del quadrante.
  const quarto = (soglia.max - soglia.min) / 4
  const inizio = soglia.min - 2 * quarto
  const fine = soglia.max + 2 * quarto
  const f = (x) => (x - inizio) / (fine - inizio)   // valore → frazione 0..1

  // Un valore fuori dal quadrante viene "bloccato" sul bordo (il numero scritto sotto resta quello vero).
  const haValore = valore !== null && valore !== undefined
  const frazione = haValore ? f(Math.min(Math.max(valore, inizio), fine)) : null

  // Dove cade il valore: dentro la zona ideale, vicino, o lontano
  let esito = 'nd'
  if (haValore) {
    if (valore >= soglia.min && valore <= soglia.max) esito = 'ok'
    else if (valore >= soglia.min - quarto && valore <= soglia.max + quarto) esito = 'attenzione'
    else esito = 'pericolo'
  }
  // La scritta sotto il numero, una per ogni esito
  const testiEsito = { ok: 'Nella norma', attenzione: 'Vicino al limite', pericolo: 'Fuori soglia', nd: 'Sensore non disponibile' }

  // La punta della lancetta: stesso angolo del valore, ma un po' più corta del raggio
  const [px, py] = haValore ? punto(frazione, R - 22) : [CX, CY]

  return (
    <div className={`${classe} tachimetro-${esito}`}>
      <p className="tachimetro-nome">{Icona && <Icona dimensione={16} />}{nome}</p>

      <svg className="tachimetro-svg" viewBox="0 0 200 118" role="img"
           aria-label={`${nome}: ${testoValore(valore, unita)}`}>
        {/* Binario grigio di fondo */}
        <path d={arco(0, 1)} className="t-binario" />
        {/* Zone: rossa | gialla | VERDE (ideale) | gialla | rossa */}
        <path d={arco(0, f(soglia.min - quarto))} className="t-zona t-rossa" />
        <path d={arco(f(soglia.min - quarto), f(soglia.min))} className="t-zona t-gialla" />
        <path d={arco(f(soglia.min), f(soglia.max))} className="t-zona t-verde" />
        <path d={arco(f(soglia.max), f(soglia.max + quarto))} className="t-zona t-gialla" />
        <path d={arco(f(soglia.max + quarto), 1)} className="t-zona t-rossa" />

        {/* Tacche ai bordi della zona ideale */}
        {[soglia.min, soglia.max].map((s) => {
          const [x1, y1] = punto(f(s), R + 12)
          const [x2, y2] = punto(f(s), R - 12)
          return <line key={s} x1={x1} y1={y1} x2={x2} y2={y2} className="t-tacca" />
        })}

        {/* Lancetta e perno */}
        {haValore && (
          <line x1={CX} y1={CY} x2={px} y2={py} className="t-lancetta" />
        )}
        <circle cx={CX} cy={CY} r="7" className="t-perno" />
        <circle cx={CX} cy={CY} r="2.5" className="t-perno-centro" />
      </svg>

      <p className="tachimetro-valore">{testoValore(valore, unita)}</p>
      <p className="tachimetro-ideale">
        <span className={`esito esito-${esito}`}>{testiEsito[esito]}</span>
        ideale {soglia.min}–{soglia.max}{unita}
      </p>
    </div>
  )
}

export default Tachimetro
