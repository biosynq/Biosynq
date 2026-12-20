// Logo di BIOSYNQ: una foglia con le nervature che finiscono in "nodi",
// come i collegamenti di un circuito (bio + synq = natura + dati sincronizzati).
// È un disegno SVG: nessuna immagine da scaricare, e resta nitido a ogni grandezza.
import './Logo.css'

// Solo il simbolo (il quadratino con la foglia). dimensione = lato in pixel.
export function SimboloLogo({ dimensione = 40 }) {
  return (
    <svg
      className="logo-simbolo"
      width={dimensione}
      height={dimensione}
      viewBox="0 0 48 48"
      aria-hidden="true"
    >
      {/* <defs> = cose preparate ma non ancora disegnate. Qui due sfumature, usate sotto con url(#nome) */}
      <defs>
        {/* Gradiente di sfondo: verde bosco → smeraldo → azzurro */}
        <linearGradient id="logo-sfondo" x1="0" y1="0" x2="1" y2="1">
          <stop offset="0%" stopColor="#0f5132" />
          <stop offset="55%" stopColor="#10a37f" />
          <stop offset="100%" stopColor="#0ea5e9" />
        </linearGradient>
        {/* Gradiente della foglia: bianco con una punta di menta */}
        <linearGradient id="logo-foglia" x1="0" y1="1" x2="1" y2="0">
          <stop offset="0%" stopColor="#d1fae5" />
          <stop offset="100%" stopColor="#ffffff" />
        </linearGradient>
      </defs>

      {/* Il quadrato di sfondo; rx = quanto sono arrotondati gli angoli */}
      <rect width="48" height="48" rx="13" fill="url(#logo-sfondo)" />
      {/* Riflesso morbido in alto a sinistra: dà profondità */}
      <path d="M0 13 A13 13 0 0 1 13 0 H35 A13 13 0 0 1 48 13 V20 C30 14 18 22 0 28 Z" fill="#ffffff" opacity="0.08" />

      {/* La foglia: due curve che si incontrano in punta */}
      <path
        d="M13 35 C12 22 20 12 36 11 C37 27 28 36 13 35 Z"
        fill="url(#logo-foglia)"
      />
      {/* Nervatura centrale */}
      <path d="M14 34 L33 14" stroke="#0f7a55" strokeWidth="1.8" strokeLinecap="round" fill="none" />
      {/* Nervature laterali che finiscono in un nodo (il "circuito") */}
      <path d="M20 28 L20 22" stroke="#0f7a55" strokeWidth="1.4" strokeLinecap="round" fill="none" />
      <path d="M25 23 L30 23" stroke="#0f7a55" strokeWidth="1.4" strokeLinecap="round" fill="none" />
      <path d="M24 24 L24 18.5" stroke="#0f7a55" strokeWidth="1.4" strokeLinecap="round" fill="none" />
      <circle cx="20" cy="21.5" r="1.7" fill="#0ea5e9" />
      <circle cx="30.5" cy="23" r="1.7" fill="#0ea5e9" />
      <circle cx="24" cy="18" r="1.7" fill="#10a37f" />
    </svg>
  )
}

// Simbolo + scritta. chiaro = scritta bianca (per gli sfondi scuri, es. barra laterale).
// "= false", "= 40", "= true" sono i valori usati se la pagina non passa quella proprietà.
function Logo({ chiaro = false, dimensione = 40, sottotitolo = true }) {
  return (
    <div className={chiaro ? 'logo logo-chiaro' : 'logo'}>
      <SimboloLogo dimensione={dimensione} />
      <div className="logo-testo">
        <span className="logo-nome">BIOSYNQ</span>
        {sottotitolo && <span className="logo-sottotitolo">Smart Agriculture</span>}
      </div>
    </div>
  )
}

export default Logo
