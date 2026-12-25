// PIANI E ACQUISTI (/piani): confronto tra i piani Free e Pro e richiesta di una stazione.
// Per ora non si paga nulla sul sito: i bottoni portano alla pagina "Contatta il team vendite"
// (/contatta), che spiega come fare.
//
// I numeri dei piani sono scritti qui: dal backend arriva solo il piano DELL'UTENTE (dentro il profilo),
// non l'elenco di tutti i piani. Devono restare uguali alla tabella "piani" (database/02_dati_iniziali.sql).
import { Link } from 'react-router'
import { IconaOk, IconaStazione, IconaStella, IconaFreccia } from '../components/Icone.jsx'
import './PianiAcquisti.css'

const piani = [
  {
    nome: 'Free',
    costo: 'Gratuito',
    voci: ['1 stazione', '1 campo', 'Grafici degli ultimi 7 giorni', '1 consiglio AI manuale al giorno per stazione'],
  },
  {
    nome: 'Pro',
    costo: '9,90 € al mese',
    voci: ['Fino a 10 stazioni', 'Campi illimitati', 'Grafici degli ultimi 30 giorni', '3 consigli AI manuali al giorno per stazione'],
  },
]

// utente = il profilo di chi è entrato: serve a sapere qual è il suo piano attuale
function PianiAcquisti({ utente }) {
  // ?. = se il piano non c'è (non dovrebbe succedere) vale undefined invece di dare errore
  const attuale = utente.piano?.nome

  return (
    <>
      <div className="pagina-testa">
        <div>
          <span className="occhiello">Account</span>
          <h1>Piani e acquisti</h1>
          <p>Confronta i piani e richiedi nuove stazioni per i tuoi campi.</p>
        </div>
      </div>

      {/* Le due carte dei piani, una accanto all'altra (una sotto l'altra sul telefono) */}
      <div className="piani-griglia">
        {piani.map((p) => (
          <section key={p.nome} className={`pannello piano-carta ${p.nome === 'Pro' ? 'piano-pro' : ''} ${p.nome === attuale ? 'piano-attuale' : ''}`}>
            <div className="piano-carta-testa">
              <h2>{p.nome === 'Pro' && <IconaStella dimensione={20} />}{p.nome}</h2>
              {p.nome === attuale && <span className="piano-tuo">Il tuo piano</span>}
            </div>
            <strong className="piano-carta-costo">{p.costo}</strong>
            <ul>
              {p.voci.map((v) => <li key={v}><IconaOk dimensione={16} /> {v}</li>)}
            </ul>
            {/* Il bottone c'è solo sulla carta Pro, e solo se l'utente non è già Pro */}
            {p.nome === 'Pro' && attuale !== 'Pro' && (
              <Link to="/contatta?tipo=pro" className="piano-bottone">
                Passa al piano Pro <IconaFreccia dimensione={16} />
              </Link>
            )}
          </section>
        ))}
      </div>

      {/* Acquisto di una stazione: nessun prezzo, si contatta il team vendite */}
      <section className="pannello piano-stazione">
        <span className="icona-tondo"><IconaStazione dimensione={20} /></span>
        <div>
          <h2>Acquista una stazione</h2>
          <p>
            La stazione BIOSYNQ misura umidità, temperatura, pH, conducibilità e nutrienti del suolo,
            temperatura e umidità dell'aria e la pioggia, e invia i dati alla piattaforma via Wi-Fi.
            Per acquistarne una contatta il team vendite.
          </p>
        </div>
        <Link to="/contatta?tipo=stazione" className="piano-bottone">
          Contatta il team vendite <IconaFreccia dimensione={16} />
        </Link>
      </section>
    </>
  )
}

export default PianiAcquisti
