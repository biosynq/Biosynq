// Piani e acquisti (/piani): il confronto tra Free e Pro e la richiesta di una stazione.
// Per adesso sul sito non si paga niente, i bottoni portano alla pagina "Contatta il team vendite" (/contatta)
// che spiega come fare.
//
// I numeri dei piani li abbiamo scritti qui, perché dal backend arriva solo il piano dell'utente
// (dentro il profilo) e non l'elenco di tutti i piani. Devono restare uguali alla tabella piani
// (database/02_dati_iniziali.sql)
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

// la prop utente è il profilo di chi è entrato, ci serve per sapere che piano ha adesso
function PianiAcquisti({ utente }) {
  // con ?. se il piano non c'è (non dovrebbe succedere) viene undefined invece di dare errore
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

      {/* le due carte dei piani, una accanto all'altra (sul telefono una sotto l'altra) */}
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
            {/* il bottone c'è solo sulla carta Pro, e solo se l'utente non è già Pro */}
            {p.nome === 'Pro' && attuale !== 'Pro' && (
              <Link to="/contatta?tipo=pro" className="piano-bottone">
                Passa al piano Pro <IconaFreccia dimensione={16} />
              </Link>
            )}
          </section>
        ))}
      </div>

      {/* comprare una stazione: niente prezzo, si contatta il team vendite */}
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
