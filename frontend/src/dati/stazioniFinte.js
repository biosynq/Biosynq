// DATI FINTI, scritti a mano, che servono finché non c'è il backend.
// Quando l'API REST sarà pronta, questo file verrà eliminato e i dati
// arriveranno dal server (GET /api/stazioni).
// Il formato è PROVVISORIO: va concordato col gruppo nella riunione.

// Un array (lista) di oggetti: ogni oggetto è una stazione.
export const stazioniFinte = [
  {
    id: 1,
    nome: 'Orto di casa',
    area: 'Giardino',
    coltura: 'Pomodoro',
    // Ultima misura ricevuta dalla stazione (un oggetto dentro l'oggetto)
    ultimaMisura: {
      orario: '2026-11-14T08:30:00', // data e ora in formato standard (ISO)
      tempAria: 18.5,   // °C (DHT11)
      umidAria: 62,     // % (DHT11)
      tempSuolo: 15.2,  // °C (sonda 7-in-1)
      umidSuolo: 41,    // % (sonda 7-in-1)
      ph: 6.5,
      n: 120,           // azoto, mg/kg (valore indicativo)
      p: 45,            // fosforo, mg/kg (indicativo)
      k: 150,           // potassio, mg/kg (indicativo)
      pioggiaMm: 0,     // mm di pioggia nelle ultime 24 ore (pluviometro)
    },
  },
  {
    id: 2,
    nome: 'Campo nord',
    area: 'Contrada Lamie',
    coltura: 'Olivo',
    ultimaMisura: {
      orario: '2026-11-14T08:15:00',
      tempAria: 16.0,
      umidAria: 88,
      tempSuolo: 13.8,
      umidSuolo: 79,    // terreno molto bagnato: in futuro dovrà diventare rosso
      ph: 7.2,
      n: 80,
      p: 30,
      k: 110,
      pioggiaMm: 14.6,
    },
  },
  {
    id: 3,
    nome: 'Campo sud',
    area: 'Contrada Lamie',
    coltura: 'Vite',
    ultimaMisura: {
      orario: '2026-11-14T08:20:00',
      tempAria: 17.1,
      umidAria: 75,
      tempSuolo: 14.5,
      umidSuolo: 55,
      ph: 5.4,          // un po' acido: in futuro giallo
      n: 95,
      p: 38,
      k: 125,
      pioggiaMm: 12.2,
    },
  },
]
