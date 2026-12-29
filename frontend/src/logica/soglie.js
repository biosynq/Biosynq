// Calcoli sulle soglie delle colture, li usano più componenti (grafici e tachimetri).

// Quando ci sono più colture la zona ideale è quella che va bene per tutte quante,
// quindi si prende il minimo più alto e il massimo più basso.
// Per esempio con Olivo 15–35 e Ciliegio 20–35 la zona comune è 20–35.
// leggiSoglie è una funzione che dalla coltura tira fuori [min, max], tipo (c) => [c.phMin, c.phMax].
// Se non ci sono soglie restituisce null
export function sogliaComune(colture, leggiSoglie) {
  if (!leggiSoglie || colture.length === 0) {
    return null
  }
  const coppie = colture.map((c) => leggiSoglie(c.coltura))   // viene tipo [[15, 35], [20, 35]]
  return {
    min: Math.max(...coppie.map((coppia) => coppia[0])),        // i ... spacchettano l'array, perché Math.max vuole i numeri uno per uno
    max: Math.min(...coppie.map((coppia) => coppia[1])),
  }
}
