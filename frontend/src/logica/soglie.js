// Soglie e calcolo del colore delle carte (verde / giallo / rosso).
// TUTTO PROVVISORIO: valori e regole vanno confermati nella riunione col gruppo.
// In futuro le soglie arriveranno dal backend (tabella "coltura" del database).

// Per ogni coltura, il range ideale (min e max) di alcuni parametri.
// L'NPK per ora è escluso: va deciso se un valore "indicativo" può far diventare rossa una carta.
const soglieColture = {
  Pomodoro: {
    umidSuolo: { min: 40, max: 70 },  // %
    tempAria: { min: 15, max: 30 },   // °C
    ph: { min: 6.0, max: 6.8 },
  },
  Olivo: {
    umidSuolo: { min: 20, max: 60 },
    tempAria: { min: 5, max: 35 },
    ph: { min: 6.5, max: 8.0 },
  },
  Vite: {
    umidSuolo: { min: 30, max: 65 },
    tempAria: { min: 10, max: 32 },
    ph: { min: 5.5, max: 7.5 },
  },
}

// Stato di UN parametro rispetto al suo range.
// Fuori "di poco" (fino a 1/4 dell'ampiezza del range) = giallo, oltre = rosso.
function statoParametro(valore, soglia) {
  if (valore >= soglia.min && valore <= soglia.max) {
    return 'verde'
  }

  // Quanto sono fuori: distanza dal limite superato (sotto il min o sopra il max)
  const distanza = valore < soglia.min ? soglia.min - valore : valore - soglia.max
  const ampiezza = soglia.max - soglia.min

  if (distanza <= ampiezza / 4) {
    return 'giallo'
  }
  return 'rosso'
}

// Stato di UNA stazione = il parametro peggiore.
// È l'unica funzione esportata: il resto del file è "privato".
export function calcolaStato(stazione) {
  const soglie = soglieColture[stazione.coltura]

  // Coltura senza soglie (es. non ancora inserita): non posso giudicare
  if (!soglie) {
    return 'sconosciuto'
  }

  const misura = stazione.ultimaMisura
  const stati = [
    statoParametro(misura.umidSuolo, soglie.umidSuolo),
    statoParametro(misura.tempAria, soglie.tempAria),
    statoParametro(misura.ph, soglie.ph),
  ]

  // Basta un parametro rosso per rendere rossa la carta, poi si guarda il giallo
  if (stati.includes('rosso')) return 'rosso'
  if (stati.includes('giallo')) return 'giallo'
  return 'verde'
}
