// La pagina per modificare una stazione (tipo /stazione/2/modifica): nome, campo, colture (FE-7) e posizione (FE-4).
// Ci si arriva dal bottone "Modifica" nella pagina della stazione, e Salva e Annulla riportano lì.
// La stessa pagina fa anche da ultimo passo di "Aggiungi stazione" (tipo /stazione/7/attiva):
// lì riceve la prop attivazione e invece di modificare attiva una stazione in attesa
import { useEffect, useState } from 'react'
import { useParams, useNavigate, Link } from 'react-router'
import { caricaDettaglio, caricaCampi, caricaColture, modificaStazione, attivaStazione } from '../api.js'
import SceltaPosizione from '../components/SceltaPosizione.jsx'
import {
  IconaIndietro, IconaStazione, IconaAllarme, IconaFoglia, IconaPosizione, IconaOk, IconaAi,
} from '../components/Icone.jsx'
import './ModificaStazione.css'

// il messaggio del limite del piano, lo confrontiamo con l'avviso per far vedere accanto il link ai piani
const FRASE_LIMITE_STAZIONI = 'Hai già attivato tutte le stazioni incluse nel tuo piano. Passa al piano Pro per attivarne fino a 10.'

function ModificaStazione({ attivazione }) {
  const { id } = useParams()
  const vaiA = useNavigate()

  // dove portano la freccia in alto e "Annulla". Quando stiamo attivando si torna ad "Aggiungi stazione",
  // perché la pagina della stazione non ha ancora niente da far vedere
  const indietro = attivazione ? '/aggiungi-stazione' : `/stazione/${id}`

  // le scelte possibili, le chiediamo al backend (null finché non arrivano)
  const [campi, setCampi] = useState(null)      // i campi dell'utente (per la tendina)
  const [colture, setColture] = useState(null)  // tutte le colture (per le caselle)

  // i valori del modulo, che riempiamo con quelli che ha adesso la stazione
  const [nome, setNome] = useState('')
  const [idCampo, setIdCampo] = useState('')      // è un testo perché il <select> lavora sempre coi testi
  const [idColture, setIdColture] = useState([])  // gli id delle colture spuntate, tipo [1, 2]

  // le colture che la stazione aveva quando si è aperta la pagina, servono per capire se l'utente le ha cambiate
  const [idColtureIniziali, setIdColtureIniziali] = useState([])

  // la posizione (null se non è ancora stata scelta) e il campo che la stazione aveva all'inizio
  const [latitudine, setLatitudine] = useState(null)
  const [longitudine, setLongitudine] = useState(null)
  const [idCampoIniziale, setIdCampoIniziale] = useState('')

  const [nonTrovata, setNonTrovata] = useState(false)
  const [errore, setErrore] = useState('')     // errore nel caricare, e allora niente modulo
  const [avviso, setAvviso] = useState('')     // errore nel salvare, il modulo resta
  const [inInvio, setInInvio] = useState(false)

  // tre richieste una dopo l'altra: la stazione (coi valori di adesso), i campi e le colture
  useEffect(() => {
    async function carica() {
      try {
        const dettaglio = await caricaDettaglio(id)
        const elencoCampi = await caricaCampi()
        const elencoColture = await caricaColture()

        // con ?? '' se il nome è null (la stazione non ha mai avuto un nome) la casella parte vuota
        setNome(dettaglio.carta.nome ?? '')
        // String(...) perché il <select> confronta testi, quindi 2 diventa "2"
        const campoIniziale = dettaglio.carta.idCampo === null ? '' : String(dettaglio.carta.idCampo)
        setIdCampo(campoIniziale)
        setIdCampoIniziale(campoIniziale)
        setLatitudine(dettaglio.carta.latitudine)
        setLongitudine(dettaglio.carta.longitudine)
        // dalle colture del dettaglio teniamo solo gli id: da [{coltura: {idColtura: 1, ...}}, ...] viene [1, ...]
        const iniziali = dettaglio.colture.map((c) => c.coltura.idColtura)
        setIdColture(iniziali)
        setIdColtureIniziali(iniziali)
        setCampi(elencoCampi)
        setColture(elencoColture)
      } catch (e) {
        if (e.stato === 401) {
          vaiA('/login')
        } else if (e.stato === 404 || e.stato === 400) {
          // 400 vuol dire che l'id nell'indirizzo non è un numero (tipo /stazione/abc/modifica), lo trattiamo come una stazione che non c'è
          setNonTrovata(true)
        } else {
          setErrore(e.message)
        }
      }
    }
    carica()
  }, [id, vaiA])

  // quando si clicca una casella: se la coltura era spuntata la togliamo, sennò la aggiungiamo
  function cambiaColtura(idColtura) {
    if (idColture.includes(idColtura)) {
      setIdColture(idColture.filter((x) => x !== idColtura))
    } else {
      setIdColture([...idColture, idColtura])
    }
  }

  // le colture sono cambiate? se sono lo stesso numero e ognuna di adesso c'era anche all'inizio, sono uguali.
  // .every() chiede "vale per tutti gli elementi?", mentre .some() chiede "vale per almeno uno?"
  const coltureCambiate = !(
    idColture.length === idColtureIniziali.length &&
    idColture.every((x) => idColtureIniziali.includes(x))
  )

  // se la stazione cambia campo, il punto sulla mappa probabilmente è sbagliato.
  // avvisiamo solo se un punto c'era già (senza punto non c'è niente da controllare),
  // e mai in attivazione: lì la stazione parte senza campo, quindi sceglierne uno non è cambiarlo
  const campoCambiato = !attivazione && idCampo !== idCampoIniziale && latitudine != null

  // la chiama SceltaPosizione a ogni clic sulla mappa, aggiorna il punto (che si salva solo con "Salva")
  function cambiaPosizione(lat, lng) {
    setLatitudine(lat)
    setLongitudine(lng)
  }

  async function salva(evento) {
    evento.preventDefault()
    // le caselle non hanno un required per tutto il gruppo, quindi questo controllo lo facciamo noi
    // (e poi lo rifà il backend con @NotEmpty)
    if (idColture.length === 0) {
      setAvviso('Scegli almeno una coltura')
      return
    }
    setAvviso('')
    setInInvio(true)
    try {
      // Number("2") dà 2, perché il backend vuole un numero (Long) e il <select> ci dà un testo
      const dati = { nome, idCampo: Number(idCampo), idColture, latitudine, longitudine }
      // stessi dati ma due indirizzi diversi: per attivare POST .../attiva, per modificare PUT
      if (attivazione) {
        await attivaStazione(id, dati)
      } else {
        await modificaStazione(id, dati)
      }
      // salvato tutto, andiamo alla pagina della stazione che carica i dati aggiornati
      vaiA(`/stazione/${id}`)
    } catch (e) {
      if (e.stato === 401) {
        vaiA('/login')
      } else if (e.stato === 400) {
        setAvviso('Controlla i dati: nome (al massimo 50 caratteri), campo, almeno una coltura e posizione')
      } else if (e.stato === 404) {
        setNonTrovata(true)
      } else if (e.stato === 409) {
        // 409 vuol dire che la stazione non è nello stato giusto: in attivazione che non è più
        // in attesa (magari per un doppio clic), in modifica che è ancora in attesa
        setAvviso(attivazione ? 'La stazione è già stata attivata' : 'La stazione non è ancora stata attivata')
      } else if (e.stato === 403) {
        // il 403 arriva solo quando si attiva: il piano non permette altre stazioni (col Free 1, col Pro 10)
        setAvviso(FRASE_LIMITE_STAZIONI)
      } else {
        setAvviso(e.message)
      }
      setInInvio(false)   // qui e non nel finally, perché se è andato bene abbiamo già cambiato pagina
    }
  }

  // cosa disegnare: prima i casi particolari (non trovata, errore, caricamento), poi il modulo
  const titolo = attivazione ? 'Attiva stazione' : 'Modifica stazione'
  const testoIndietro = attivazione ? 'Aggiungi stazione' : 'Torna alla stazione'

  if (nonTrovata) {
    return (
      <div className="pannello vuoto">
        <span className="icona-grande"><IconaStazione dimensione={32} /></span>
        <h3>Stazione non trovata</h3>
        <p>La stazione non esiste oppure appartiene a un altro account.</p>
        <button onClick={() => vaiA('/')}>Torna alla panoramica</button>
      </div>
    )
  }

  if (errore) {
    return (
      <>
        <div className="briciole"><Link to={indietro}><IconaIndietro dimensione={16} /> {testoIndietro}</Link></div>
        <p className="messaggio-errore"><IconaAllarme dimensione={18} /> {errore}</p>
      </>
    )
  }

  if (campi === null || colture === null) {
    return <div className="scheletro" style={{ height: 520 }} />
  }

  return (
    <>
      <div className="briciole"><Link to={indietro}><IconaIndietro dimensione={16} /> {testoIndietro}</Link></div>
      <div className="pagina-testa">
        <div>
          <span className="occhiello">{attivazione ? 'Ultimo passo' : 'Configurazione'}</span>
          <h1>{titolo}</h1>
          <p>{attivazione
            ? 'Dai un nome alla stazione, assegnala a un campo e scegli cosa coltivi lì.'
            : 'Aggiorna nome, campo, colture e posizione della stazione.'}</p>
        </div>
      </div>

      <form onSubmit={salva} className="modifica">
        {/* 1. Dati generali */}
        <section className="pannello modifica-sezione">
          <div className="modifica-sezione-testa">
            <span className="icona-tondo"><IconaStazione dimensione={18} /></span>
            <div>
              <h2>Dati generali</h2>
              <p>Come la riconosci e dove si trova</p>
            </div>
          </div>
          <div className="modifica-campi">
            <div className="campo-modulo">
              <label htmlFor="modifica-nome">Nome della stazione</label>
              <input id="modifica-nome" value={nome} onChange={(e) => setNome(e.target.value)}
                     required maxLength={50} placeholder="Es. Oliveto nord" />
            </div>
            <div className="campo-modulo">
              <label htmlFor="modifica-campo">Campo</label>
              {campi.length === 0 ? (
                <p className="avviso avviso-giallo">Non hai ancora campi:&nbsp;<Link to="/campi">creane uno</Link>.</p>
              ) : (
                <select id="modifica-campo" value={idCampo} onChange={(e) => setIdCampo(e.target.value)} required>
                  <option value="" disabled>Scegli un campo</option>
                  {campi.map((c) => <option key={c.idCampo} value={String(c.idCampo)}>{c.nomeCampo}</option>)}
                </select>
              )}
            </div>
          </div>
        </section>

        {/* 2. Le colture: sono caselle da spuntare (checkbox) fatte sembrare etichette da accendere e spegnere.
            <fieldset> raggruppa le caselle che rispondono alla stessa domanda, <legend> è il titolo del gruppo:
            è nascosto alla vista ma lo leggono i lettori di schermo */}
        <section className="pannello modifica-sezione">
          <div className="modifica-sezione-testa">
            <span className="icona-tondo"><IconaFoglia dimensione={18} /></span>
            <div>
              <h2>Colture</h2>
              <p>Le soglie ideali usate per lo stato arrivano da qui · {idColture.length} selezionat{idColture.length === 1 ? 'a' : 'e'}</p>
            </div>
          </div>
          <fieldset className="modifica-colture">
            <legend className="nascosto">Colture</legend>
            {colture.map((c) => (
              <label key={c.idColtura} className={idColture.includes(c.idColtura) ? 'chip acceso' : 'chip'}>
                <input type="checkbox" checked={idColture.includes(c.idColtura)} onChange={() => cambiaColtura(c.idColtura)} />
                <IconaFoglia dimensione={15} />
                {c.nomeColtura}
              </label>
            ))}
          </fieldset>
          {!attivazione && coltureCambiate && (
            <p className="avviso avviso-azzurro modifica-nota">
              <IconaAi dimensione={18} />
              L'ultimo consiglio dell'AI si riferisce alle colture di prima: dopo il salvataggio puoi chiederne uno nuovo.
            </p>
          )}
        </section>

        {/* 3. La posizione. Il punto lo teniamo noi (latitudine, longitudine), la mappa ci avvisa a ogni clic */}
        <section className="pannello modifica-sezione">
          <div className="modifica-sezione-testa">
            <span className="icona-tondo azzurro"><IconaPosizione dimensione={18} /></span>
            <div>
              <h2>Posizione</h2>
              <p>{latitudine != null ? `${latitudine.toFixed(5)}, ${longitudine.toFixed(5)}` : 'Non ancora impostata'}</p>
            </div>
          </div>
          <fieldset className="modifica-posizione">
            <legend className="nascosto">Posizione</legend>
            {/* campi e idCampo servono a far vedere i perimetri e a evidenziare il campo scelto nella tendina */}
            <SceltaPosizione latitudine={latitudine} longitudine={longitudine} alCambio={cambiaPosizione}
                             campi={campi} idCampo={idCampo} />
          </fieldset>
          {campoCambiato && (
            <p className="avviso avviso-giallo modifica-nota">
              <IconaAllarme dimensione={18} /> Hai cambiato campo: controlla che il punto sulla mappa sia ancora giusto.
            </p>
          )}
        </section>

        {/* Barra delle azioni: resta in fondo allo schermo mentre si scorre */}
        <div className="modifica-barra">
          {avviso ? (
            <p className="messaggio-errore">
              <IconaAllarme dimensione={18} /> {avviso}
              {avviso === FRASE_LIMITE_STAZIONI && <>&nbsp;<Link to="/piani">Vedi i piani</Link></>}
            </p>
          ) : <span />}
          <div className="pagina-azioni">
            <button type="button" onClick={() => vaiA(indietro)} disabled={inInvio}>Annulla</button>
            <button type="submit" disabled={inInvio || campi.length === 0}>
              <IconaOk dimensione={18} />
              {attivazione ? (inInvio ? 'Attivazione…' : 'Attiva stazione') : (inInvio ? 'Salvataggio…' : 'Salva modifiche')}
            </button>
          </div>
        </div>
      </form>
    </>
  )
}

export default ModificaStazione
