// Calcoli sulle soglie delle colture, usati da più componenti (grafici e tachimetri).

// Con più colture, la zona "ideale" è quella che va bene per TUTTE:
// il minimo più alto e il massimo più basso. (Es. Olivo 15–35 e Ciliegio 20–35 → 20–35.)
// leggiSoglie = funzione che dalla coltura prende [min, max], es. (c) => [c.phMin, c.phMax].
// Restituisce null se non ci sono soglie.
export function sogliaComune(colture, leggiSoglie) {
  if (!leggiSoglie || colture.length === 0) {
    return null
  }
  const coppie = colture.map((c) => leggiSoglie(c.coltura))   // es. [[15, 35], [20, 35]]
  return {
    min: Math.max(...coppie.map((coppia) => coppia[0])),        // ... = "spacchetta" l'array
    max: Math.min(...coppie.map((coppia) => coppia[1])),
  }
}
