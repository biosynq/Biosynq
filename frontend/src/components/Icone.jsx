// Icone della piattaforma: piccoli SVG a linea, tutti con lo stesso stile
// (tratto 1.8, angoli arrotondati, colore = currentColor, cioè quello del testo intorno).
// Così si colorano col CSS come se fossero testo, senza librerie esterne.
//
// Come si usano: <IconaGoccia dimensione={18} />
//
// Come si legge un disegno SVG (viewBox 24×24 = il foglio è largo e alto 24):
//   <rect>   = rettangolo, <circle> = cerchio
//   <path d="..."> = una linea descritta con comandi: M = vai a, L o l = linea fino a,
//   H/h e V/v = linea orizzontale e verticale, A/a = arco, C/c = curva, Z = chiudi la forma.
//   Maiuscolo = coordinate del foglio, minuscolo = spostamento rispetto al punto attuale.

// Il "guscio" comune: ogni icona passa solo il disegno (children).
// ...resto = tutte le altre proprietà ricevute (es. className), girate così come sono al tag <svg>.
// aria-hidden: i lettori di schermo la saltano, perché accanto c'è sempre una scritta.
function Icona({ children, dimensione = 20, ...resto }) {
  return (
    <svg
      width={dimensione}
      height={dimensione}
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.8"
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
      {...resto}
    >
      {children}
    </svg>
  )
}

// Da qui in poi, un'icona per funzione. (p) = le proprietà ricevute, es. { dimensione: 18 }:
// {...p} le passa tutte al guscio, che le usa per la grandezza.
export const IconaPanoramica = (p) => (
  <Icona {...p}>
    <rect x="3" y="3" width="7" height="9" rx="2" />
    <rect x="14" y="3" width="7" height="5" rx="2" />
    <rect x="14" y="12" width="7" height="9" rx="2" />
    <rect x="3" y="16" width="7" height="5" rx="2" />
  </Icona>
)

export const IconaMappa = (p) => (
  <Icona {...p}>
    <path d="M9 4 3 6.5v13.5l6-2.5 6 2.5 6-2.5V4l-6 2.5L9 4Z" />
    <path d="M9 4v13.5M15 6.5V20" />
  </Icona>
)

export const IconaCampi = (p) => (
  <Icona {...p}>
    <path d="M3 20h18" />
    <path d="M5 20c0-4 2-7 7-8 5 1 7 4 7 8" />
    <path d="M12 12V4" />
    <path d="M12 8c-2.5 0-4-1.5-4-4 2.5 0 4 1.5 4 4ZM12 7c2 0 3.5-1.2 3.5-3.5C13.3 3.5 12 4.8 12 7Z" />
  </Icona>
)

export const IconaProfilo = (p) => (
  <Icona {...p}>
    <circle cx="12" cy="8" r="4" />
    <path d="M4 21c0-4.4 3.6-7 8-7s8 2.6 8 7" />
  </Icona>
)

export const IconaPiu = (p) => (
  <Icona {...p}>
    <path d="M12 5v14M5 12h14" />
  </Icona>
)

export const IconaEsci = (p) => (
  <Icona {...p}>
    <path d="M15 4h3a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2h-3" />
    <path d="M10 17l-5-5 5-5M5 12h11" />
  </Icona>
)

export const IconaGoccia = (p) => (
  <Icona {...p}>
    <path d="M12 3s-6 6.5-6 11a6 6 0 0 0 12 0c0-4.5-6-11-6-11Z" />
  </Icona>
)

export const IconaTermometro = (p) => (
  <Icona {...p}>
    <path d="M14 14.8V5a2 2 0 1 0-4 0v9.8a4 4 0 1 0 4 0Z" />
    <path d="M12 9v7" />
  </Icona>
)

export const IconaPh = (p) => (
  <Icona {...p}>
    <path d="M9 3h6M10 3v6L5 18a2 2 0 0 0 1.8 3h10.4a2 2 0 0 0 1.8-3l-5-9V3" />
    <path d="M7.5 14h9" />
  </Icona>
)

export const IconaPioggia = (p) => (
  <Icona {...p}>
    <path d="M7 15a4 4 0 0 1-.6-8A6 6 0 0 1 18 8a3.5 3.5 0 0 1-.5 7H7Z" />
    <path d="M8 18l-1 2.5M12 18l-1 2.5M16 18l-1 2.5" />
  </Icona>
)

export const IconaVento = (p) => (
  <Icona {...p}>
    <path d="M3 8h10a3 3 0 1 0-3-3" />
    <path d="M3 12h15a3 3 0 1 1-3 3" />
    <path d="M3 16h7" />
  </Icona>
)

export const IconaFulmine = (p) => (
  <Icona {...p}>
    <path d="M13 2 4 14h7l-1 8 9-12h-7l1-8Z" />
  </Icona>
)

export const IconaSegnale = (p) => (
  <Icona {...p}>
    <path d="M5 12.5a10 10 0 0 1 14 0" />
    <path d="M8.5 16a5 5 0 0 1 7 0" />
    <circle cx="12" cy="19.5" r="0.8" fill="currentColor" />
    <path d="M2 9a14.5 14.5 0 0 1 20 0" />
  </Icona>
)

export const IconaAllarme = (p) => (
  <Icona {...p}>
    <path d="M10.3 3.9 2.4 17.5A2 2 0 0 0 4.1 20.5h15.8a2 2 0 0 0 1.7-3L13.7 3.9a2 2 0 0 0-3.4 0Z" />
    <path d="M12 9v4.5M12 17h.01" />
  </Icona>
)

export const IconaOk = (p) => (
  <Icona {...p}>
    <circle cx="12" cy="12" r="9" />
    <path d="m8 12.5 2.7 2.7L16.5 9.5" />
  </Icona>
)

export const IconaOffline = (p) => (
  <Icona {...p}>
    <path d="M3 3l18 18" />
    <path d="M8.5 16a5 5 0 0 1 4.3-1.4M5 12.5a10 10 0 0 1 4-2.3M15 10.5a10 10 0 0 1 4 2M2 9a14.5 14.5 0 0 1 4-2.6M11 5a14.5 14.5 0 0 1 11 4" />
  </Icona>
)

export const IconaFreccia = (p) => (
  <Icona {...p}>
    <path d="M5 12h14M13 6l6 6-6 6" />
  </Icona>
)

export const IconaIndietro = (p) => (
  <Icona {...p}>
    <path d="M19 12H5M11 18l-6-6 6-6" />
  </Icona>
)

export const IconaCerca = (p) => (
  <Icona {...p}>
    <circle cx="11" cy="11" r="7" />
    <path d="m20 20-3.5-3.5" />
  </Icona>
)

export const IconaAi = (p) => (
  <Icona {...p}>
    <path d="M12 3v3M12 18v3M3 12h3M18 12h3" />
    <path d="M12 7.5 13.4 10.6 16.5 12 13.4 13.4 12 16.5 10.6 13.4 7.5 12 10.6 10.6Z" />
    <path d="M18.5 4.5v2M17.5 5.5h2" />
  </Icona>
)

export const IconaMatita = (p) => (
  <Icona {...p}>
    <path d="M4 20h4L19 9a2.8 2.8 0 0 0-4-4L4 16v4Z" />
    <path d="m13.5 6.5 4 4" />
  </Icona>
)

export const IconaCestino = (p) => (
  <Icona {...p}>
    <path d="M4 7h16M10 11v6M14 11v6M6 7l1 12a2 2 0 0 0 2 2h6a2 2 0 0 0 2-2l1-12M9 7V4h6v3" />
  </Icona>
)

export const IconaCopia = (p) => (
  <Icona {...p}>
    <rect x="9" y="9" width="11" height="11" rx="2" />
    <path d="M5 15H4a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1h10a1 1 0 0 1 1 1v1" />
  </Icona>
)

export const IconaChiave = (p) => (
  <Icona {...p}>
    <circle cx="8" cy="15" r="4" />
    <path d="m11 12 9-9M16 7l3 3M14 9l2 2" />
  </Icona>
)

export const IconaCalendario = (p) => (
  <Icona {...p}>
    <rect x="3" y="5" width="18" height="16" rx="2" />
    <path d="M16 3v4M8 3v4M3 10h18" />
  </Icona>
)

export const IconaPosizione = (p) => (
  <Icona {...p}>
    <path d="M12 21s-7-6.2-7-11.5a7 7 0 0 1 14 0C19 14.8 12 21 12 21Z" />
    <circle cx="12" cy="9.5" r="2.5" />
  </Icona>
)

export const IconaFoglia = (p) => (
  <Icona {...p}>
    <path d="M5 19C4 10 10 4 20 4c0 10-6 16-15 15Z" />
    <path d="M5 19 14 10" />
  </Icona>
)

export const IconaStazione = (p) => (
  <Icona {...p}>
    <path d="M12 21V11" />
    <rect x="8" y="5" width="8" height="6" rx="1.5" />
    <path d="M5 8a7 7 0 0 1 2-4.5M19 8a7 7 0 0 0-2-4.5" />
    <path d="M8 21h8" />
  </Icona>
)

export const IconaScudo = (p) => (
  <Icona {...p}>
    <path d="M12 3 4.5 6v6c0 4.5 3.2 7.7 7.5 9 4.3-1.3 7.5-4.5 7.5-9V6L12 3Z" />
    <path d="m9 12 2 2 4-4" />
  </Icona>
)

export const IconaMenu = (p) => (
  <Icona {...p}>
    <path d="M4 6h16M4 12h16M4 18h10" />
  </Icona>
)

export const IconaChiudi = (p) => (
  <Icona {...p}>
    <path d="M6 6l12 12M18 6 6 18" />
  </Icona>
)

export const IconaOrologio = (p) => (
  <Icona {...p}>
    <circle cx="12" cy="12" r="9" />
    <path d="M12 7v5l3 2" />
  </Icona>
)

// Busta: i contatti del team vendite
export const IconaPosta = (p) => (
  <Icona {...p}>
    <rect x="3" y="5" width="18" height="14" rx="2.5" />
    <path d="m4 7 8 6 8-6" />
  </Icona>
)

// Stella: i piani (Free e Pro)
export const IconaStella = (p) => (
  <Icona {...p}>
    <path d="m12 3 2.7 5.6 6.1.8-4.5 4.2 1.1 6.1L12 16.8l-5.4 2.9 1.1-6.1-4.5-4.2 6.1-.8Z" />
  </Icona>
)
