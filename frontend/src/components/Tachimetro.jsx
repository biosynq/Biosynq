// UN tachimetro (requisito del PDF §3.6): mezzo cerchio colorato + lancetta sul valore attuale.
// Scritto una volta, usato 3 volte nella pagina della stazione (umidità suolo, temp. aria, pH).
// Le fasce seguono la STESSA regola di StatoService nel backend:
//   dentro [min, max] = verde; fuori fino a 1/4 dell'ampiezza = giallo; oltre = rosso.
import { PieChart, Pie } from 'recharts'
import { valore as testoValore } from '../logica/testi.js'
import './Tachimetro.css'

const colori = { verde: '#2e7d32', giallo: '#f9a825', rosso: '#c62828' }

// Props:
//   nome   = es. 'Umidità suolo'
//   valore = il numero misurato, oppure null se il sensore è guasto
//   unita  = es. '%', ' °C', ''
//   soglia = { min, max } da sogliaComune, oppure null
//   spento = true se la stazione è offline → tutto grigio (il valore è vecchio)
function Tachimetro({ nome, valore, unita, soglia, spento }) { //sono le 5 info che arrivano da .map()
  // Classe CSS: sempre "tachimetro", più "tachimetro-spento" se la stazione è offline
  const classe = spento ? 'tachimetro tachimetro-spento' : 'tachimetro'

  // Senza soglie, o con colture che non hanno una zona in comune (min più alto del max),
  // non possiamo disegnare le fasce: mostriamo solo il numero.
  if (soglia === null || soglia.min >= soglia.max) {
    return (
      <div className={classe}>
        <p className="tachimetro-nome">{nome}</p>
        <p className="tachimetro-valore">{testoValore(valore, unita)}</p>
      </div>
    )
  }

  // Es. umidità ideale 20–35 → quarto = 3,75.
  // Il quadrante va da 2 quarti sotto il min a 2 quarti sopra il max (12,5 → 42,5):
  // così ogni fascia rossa e gialla è larga un quarto e il verde occupa metà del quadrante.
  const quarto = (soglia.max - soglia.min) / 4
  const inizio = soglia.min - 2 * quarto
  const fine = soglia.max + 2 * quarto

  // Le 5 fasce da sinistra a destra. Recharts le disegna come fette di una torta:
  // "ampiezza" dice quanto è larga ogni fetta, "fill" il suo colore.
  const fasce = [
    { ampiezza: quarto, fill: colori.rosso },
    { ampiezza: quarto, fill: colori.giallo },
    { ampiezza: soglia.max - soglia.min, fill: colori.verde },
    { ampiezza: quarto, fill: colori.giallo },
    { ampiezza: quarto, fill: colori.rosso },
  ]

  // Angolo della lancetta: -90° = tutta a sinistra, 0° = in alto, +90° = tutta a destra.
  // Un valore fuori dal quadrante viene "bloccato" sul bordo (il numero sotto resta quello vero).
  let angolo = null
  if (valore !== null && valore !== undefined) {
    const bloccato = Math.min(Math.max(valore, inizio), fine)
    const frazione = (bloccato - inizio) / (fine - inizio)   // da 0 (inizio) a 1 (fine)
    angolo = -90 + frazione * 180
  }

  return (
    <div className={classe}>
      <p className="tachimetro-nome">{nome}</p>

      {/* Il disegno: la torta e sopra la lancetta (posizionata col CSS) */}
      <div className="tachimetro-disegno">
        {/* Mezza torta: startAngle 180 (sinistra) → endAngle 0 (destra).
            cx/cy = centro della torta: in basso al centro, così si vede solo la metà superiore.
            innerRadius = il buco in mezzo (torta → ciambella). Niente animazione. */}
        <PieChart width={200} height={110}>
          <Pie
            data={fasce}
            dataKey="ampiezza"
            cx={100}
            cy={100}
            startAngle={180}
            endAngle={0}
            innerRadius={60}
            outerRadius={90}
            stroke="none"
            isAnimationActive={false}
          />
        </PieChart>

        {/* Lancetta: un <div> sottile che RUOTA attorno al suo piede.
            Se il sensore è guasto (angolo null) la lancetta non c'è. */}
        {angolo !== null && (
          <div className="tachimetro-lancetta" style={{ transform: `translateX(-50%) rotate(${angolo}deg)` }} />
        )}
        <div className="tachimetro-perno" />
      </div>

      <p className="tachimetro-valore">{testoValore(valore, unita)}</p>
      <p className="tachimetro-ideale">ideale {soglia.min}–{soglia.max}{unita}</p>
    </div>
  )
}

export default Tachimetro
