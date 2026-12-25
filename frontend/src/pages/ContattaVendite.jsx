// CONTATTA IL TEAM VENDITE (/contatta?tipo=pro oppure ?tipo=stazione).
// Per ora passare al piano Pro o acquistare una stazione non si fa sul sito: questa pagina spiega
// che bisogna contattare il team vendite e mostra l'indirizzo. Niente email aperta in automatico:
// prima l'utente legge cosa succede, poi scrive lui.
import { Link, useSearchParams } from 'react-router'
import { IconaIndietro, IconaPosta, IconaStella, IconaStazione } from '../components/Icone.jsx'
import './PianiAcquisti.css'

// L'indirizzo del team vendite: la Gmail del progetto BIOSYNQ
const EMAIL_VENDITE = 'biosynqunpc@gmail.com'

// I testi per ogni richiesta. La chiave è il valore di ?tipo= nell'indirizzo.
const richieste = {
  pro: {
    Icona: IconaStella,
    titolo: 'Passa al piano Pro',
    spiegazione: 'Per il momento il passaggio al piano Pro si fa contattando il team vendite di BIOSYNQ.',
    ultimoPasso: 'Ti risponderemo con i dettagli e attiveremo il piano Pro sul tuo account.',
  },
  stazione: {
    Icona: IconaStazione,
    titolo: 'Acquista una stazione',
    spiegazione: 'Per acquistare una stazione BIOSYNQ contatta il team vendite.',
    ultimoPasso: 'Ti risponderemo con tutte le informazioni sulla stazione e sulla consegna.',
  },
}

// utente = il profilo di chi è entrato: la sua email va scritta nel messaggio al team
function ContattaVendite({ utente }) {
  // useSearchParams = legge la parte dopo il "?" (es. ?tipo=pro), come useParams legge :id
  const [parametri] = useSearchParams()
  // ?? = se tipo manca o non è tra quelli previsti, si usa la richiesta "pro"
  const richiesta = richieste[parametri.get('tipo')] ?? richieste.pro
  const { Icona } = richiesta

  return (
    <>
      <div className="briciole">
        <Link to="/piani"><IconaIndietro dimensione={16} /> Piani e acquisti</Link>
      </div>

      <div className="pagina-testa">
        <div>
          <span className="occhiello">Team vendite</span>
          <h1>{richiesta.titolo}</h1>
          <p>{richiesta.spiegazione}</p>
        </div>
      </div>

      <section className="pannello contatta">
        <span className="icona-tondo"><Icona dimensione={20} /></span>
        <div className="contatta-corpo">
          <h2>Come fare</h2>
          {/* <ol> = elenco numerato: il browser scrive 1, 2, 3 da solo */}
          <ol>
            <li>Scrivi al team vendite all'indirizzo qui sotto.</li>
            <li>Indica l'email del tuo account: <strong>{utente.email}</strong></li>
            <li>{richiesta.ultimoPasso}</li>
          </ol>

          <div className="contatta-indirizzo">
            <IconaPosta dimensione={20} />
            <div>
              <span>Team vendite BIOSYNQ</span>
              {/* user-select: all (nel CSS) = un tocco seleziona tutto l'indirizzo, comodo da copiare */}
              <strong className="selezionabile">{EMAIL_VENDITE}</strong>
            </div>
          </div>
        </div>
      </section>
    </>
  )
}

export default ContattaVendite
