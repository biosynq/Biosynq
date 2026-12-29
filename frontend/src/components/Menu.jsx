// Barra laterale della piattaforma: logo, navigazione con icone, scheda utente ed "Esci".
// Sul computer è fissa a sinistra; sul telefono scivola dentro quando si preme il bottone
// della barra in alto (lo stato "aperto" lo tiene App, perché il bottone sta in BarraAlta).
import { NavLink, useNavigate } from 'react-router'
import { logout } from '../api.js'
import { iniziali } from '../logica/testi.js'
import Logo from './Logo.jsx'
import {
  IconaPanoramica, IconaMappa, IconaCampi, IconaProfilo, IconaPiu, IconaEsci, IconaChiudi, IconaStella,
} from './Icone.jsx'
import './Menu.css'

// Le voci del menu, divise in gruppi. end = "/" è attivo SOLO sulla panoramica, non su ogni pagina.
const gruppi = [
  // a è l'indirizzo, testo la scritta, Icona il componente da disegnare accanto.
  // per aggiungere una voce al menu basta aggiungere una riga qui
  {
    titolo: 'Monitoraggio',
    voci: [
      { a: '/', testo: 'Panoramica', Icona: IconaPanoramica, end: true },
      { a: '/mappa', testo: 'Mappa', Icona: IconaMappa },
    ],
  },
  {
    titolo: 'Gestione',
    voci: [
      { a: '/campi', testo: 'Campi', Icona: IconaCampi },
      { a: '/aggiungi-stazione', testo: 'Aggiungi stazione', Icona: IconaPiu },
    ],
  },
  {
    titolo: 'Account',
    voci: [
      { a: '/profilo', testo: 'Profilo', Icona: IconaProfilo },
      { a: '/piani', testo: 'Piani e acquisti', Icona: IconaStella },
    ],
  },
]

// Le props: utente è il profilo di chi è entrato, setUtente la funzione di App per cambiarlo
// (serve quando si esce), aperto e setAperto dicono se la barra è aperta sul telefono (lo stato lo tiene App)
function Menu({ utente, setUtente, aperto, setAperto }) {
  // useNavigate serve a cambiare pagina da codice. Funziona perché Menu sta dentro <BrowserRouter> (vedi App.jsx)
  const vaiA = useNavigate()

  // chiude la barra, la usano lo sfondo scuro, la X e ogni voce del menu
  function chiudi() {
    setAperto(false)
  }

  async function esci() {
    try {
      // il backend butta via la sessione e il cookie non vale più
      await logout()
    } catch {
      // server spento o niente internet: la sessione sul server non la possiamo cancellare,
      // ma l'utente vuole uscire lo stesso, quindi l'errore lo ignoriamo
    } finally {
      // il finally parte in ogni caso: il sito si dimentica l'utente e va al login
      setUtente(null)
      vaiA('/login')
    }
  }

  return (
    <>
      {/* Sfondo scuro dietro la barra (solo telefono, solo se aperta) */}
      {aperto && <div className="menu-sfondo" onClick={chiudi} />}

      {/* la classe aperta fa entrare la barra nello schermo del telefono (l'animazione sta in Menu.css) */}
      <aside className={aperto ? 'barra-laterale aperta' : 'barra-laterale'}>
        <div className="barra-logo">
          <NavLink to="/" onClick={chiudi} className="barra-logo-link">
            <Logo chiaro dimensione={48} />
          </NavLink>
          <button type="button" className="menu-chiudi" aria-label="Chiudi il menu" onClick={chiudi}>
            <IconaChiudi />
          </button>
        </div>

        <nav className="barra-nav">
          {/* due .map() uno dentro l'altro: per ogni gruppo il titolo, e dentro ogni gruppo le sue voci */}
          {gruppi.map((g) => (
            <div key={g.titolo} className="barra-gruppo">
              <span className="barra-gruppo-titolo">{g.titolo}</span>
              {g.voci.map(({ a, testo, Icona, end }) => (
                // NavLink aggiunge da solo la classe "active" alla voce della pagina aperta
                <NavLink key={a} to={a} end={end} onClick={chiudi} className="barra-voce">
                  <Icona />
                  <span>{testo}</span>
                </NavLink>
              ))}
            </div>
          ))}
        </nav>

        {/* Decorazione: foglie stilizzate in trasparenza sul fondo della barra */}
        <div className="barra-decoro" aria-hidden="true" />

        {/* in fondo le iniziali, il nome, l'email e il bottone per uscire */}
        <div className="barra-utente">
          <span className="avatar">{iniziali(utente.nomeUtente)}</span>
          <div className="barra-utente-testo">
            <strong>{utente.nomeUtente}</strong>
            <span>{utente.email}</span>
          </div>
          <button type="button" className="barra-esci" onClick={esci} aria-label="Esci" title="Esci">
            <IconaEsci dimensione={18} />
          </button>
        </div>
      </aside>
    </>
  )
}

export default Menu
