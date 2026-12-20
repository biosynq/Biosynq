// Cornice delle pagine "pubbliche" (Accedi, Registrati): schermo diviso in due.
// A sinistra il pannello del marchio, a destra il modulo (children).
import Logo from './Logo.jsx'
import { IconaGoccia, IconaAi, IconaMappa, IconaOk, IconaTermometro } from './Icone.jsx'
import './CornicePubblica.css'

const puntiForza = [
  { Icona: IconaGoccia, titolo: 'Monitoraggio continuo', testo: 'Suolo, aria e pioggia misurati ogni ora da ogni stazione.' },
  { Icona: IconaAi, titolo: 'Consigli agronomici AI', testo: 'Analisi automatica quando un valore esce dalle soglie.' },
  { Icona: IconaMappa, titolo: 'Visione d\'insieme', testo: 'Tutti i campi e le stazioni su una sola mappa.' },
]

function CornicePubblica({ children }) {
  return (
    <div className="pubblica">
      <aside className="pubblica-marchio">
        <Logo chiaro dimensione={44} />

        <div className="pubblica-messaggio">
          <h1>Agricoltura di precisione,<br /><span>in tempo reale.</span></h1>
          <p>La piattaforma che collega i sensori in campo alle decisioni in azienda.</p>
        </div>

        <ul className="pubblica-punti">
          {puntiForza.map(({ Icona, titolo, testo }) => (
            <li key={titolo}>
              <span><Icona dimensione={20} /></span>
              <div>
                <strong>{titolo}</strong>
                <p>{testo}</p>
              </div>
            </li>
          ))}
        </ul>

        {/* Schede d'esempio che "galleggiano": fanno capire a colpo d'occhio cosa fa il prodotto */}
        <div className="pubblica-anteprima" aria-hidden="true">
          <div className="anteprima-carta a1">
            <span className="anteprima-icona"><IconaGoccia dimensione={16} /></span>
            <div>
              <small>Umidità suolo</small>
              <strong>42%</strong>
            </div>
            <span className="anteprima-ok"><IconaOk dimensione={14} /> Ideale</span>
          </div>
          <div className="anteprima-carta a2">
            <span className="anteprima-icona azz"><IconaTermometro dimensione={16} /></span>
            <div>
              <small>Temp. aria</small>
              <strong>21,4 °C</strong>
            </div>
          </div>
        </div>

        <small className="pubblica-piede">© {new Date().getFullYear()} BIOSYNQ · Politecnico di Bari</small>
      </aside>

      <main className="pubblica-modulo">
        <div className="pubblica-scheda">{children}</div>
      </main>
    </div>
  )
}

export default CornicePubblica
