// Pagina di modifica di UNA stazione (es. /stazione/2/modifica): nome, campo, colture (FE-7) e posizione (FE-4).
// Si arriva dal bottone "Modifica" della pagina della stazione; Salva e Annulla riportano lì.
// Questa pagina sarà riusata come ultimo passo di "Aggiungi stazione".
import { useEffect, useState } from 'react'
import { useParams, useNavigate, Link } from 'react-router'
import { caricaDettaglio, caricaCampi, caricaColture, modificaStazione } from '../api.js'
import SceltaPosizione from '../components/SceltaPosizione.jsx'
import './ModificaStazione.css'

function ModificaStazione() {
  const { id } = useParams()
  const vaiA = useNavigate()

  // Le scelte possibili, chieste al backend: null = non ancora arrivate.
  const [campi, setCampi] = useState(null)      // i campi dell'utente (per la tendina)
  const [colture, setColture] = useState(null)  // tutte le colture (per le caselle)

  // I valori del modulo, riempiti con quelli attuali della stazione.
  const [nome, setNome] = useState('')
  const [idCampo, setIdCampo] = useState('')      // testo: un <select> lavora sempre con testi
  const [idColture, setIdColture] = useState([])  // gli id delle colture spuntate, es. [1, 2]

  // Le colture che la stazione aveva all'apertura: servono per capire se l'utente le ha cambiate.
  const [idColtureIniziali, setIdColtureIniziali] = useState([])

  // La posizione (null = non ancora scelta) e il campo che la stazione aveva all'apertura.
  const [latitudine, setLatitudine] = useState(null)
  const [longitudine, setLongitudine] = useState(null)
  const [idCampoIniziale, setIdCampoIniziale] = useState('')

  const [nonTrovata, setNonTrovata] = useState(false)
  const [errore, setErrore] = useState('')     // errore del caricamento: niente modulo
  const [avviso, setAvviso] = useState('')     // errore del salvataggio: il modulo resta
  const [inInvio, setInInvio] = useState(false)

  // Tre richieste, una dopo l'altra: la stazione (valori attuali), i campi, le colture.
  useEffect(() => {
    async function carica() {
      try {
        const dettaglio = await caricaDettaglio(id)
        const elencoCampi = await caricaCampi()
        const elencoColture = await caricaColture()

        // ?? '' = se il nome è null (stazione mai nominata) la casella parte vuota.
        setNome(dettaglio.carta.nome ?? '')
        // String(...) perché il <select> confronta testi: 2 diventa "2".
        const campoIniziale = dettaglio.carta.idCampo === null ? '' : String(dettaglio.carta.idCampo)
        setIdCampo(campoIniziale)
        setIdCampoIniziale(campoIniziale)
        setLatitudine(dettaglio.carta.latitudine)
        setLongitudine(dettaglio.carta.longitudine)
        // Dalle colture del dettaglio teniamo solo gli id: [{coltura: {idColtura: 1, ...}}, ...] → [1, ...]
        const iniziali = dettaglio.colture.map((c) => c.coltura.idColtura)
        setIdColture(iniziali)
        setIdColtureIniziali(iniziali)
        setCampi(elencoCampi)
        setColture(elencoColture)
      } catch (e) {
        if (e.stato === 401) {
          vaiA('/login')
        } else if (e.stato === 404) {
          setNonTrovata(true)
        } else {
          setErrore(e.message)
        }
      }
    }
    carica()
  }, [id, vaiA])

  // Clic su una casella: se la coltura era spuntata la togliamo, altrimenti la aggiungiamo.
  function cambiaColtura(idColtura) {
    if (idColture.includes(idColtura)) {
      setIdColture(idColture.filter((x) => x !== idColtura))
    } else {
      setIdColture([...idColture, idColtura])
    }
  }

  // Le colture sono cambiate? Stesso numero E ogni coltura di adesso c'era anche all'inizio → uguali.
  // .every() = "vale per TUTTI gli elementi?" (il contrario di .some(), "vale per almeno uno?").
  const coltureCambiate = !(
    idColture.length === idColtureIniziali.length &&
    idColture.every((x) => idColtureIniziali.includes(x))
  )

  // Regola di D7: se la stazione cambia campo, il punto sulla mappa è probabilmente sbagliato.
  // Avvisiamo solo se un punto c'era già (senza punto non c'è niente da controllare).
  const campoCambiato = idCampo !== idCampoIniziale && latitudine != null

  // Chiamata da SceltaPosizione a ogni clic sulla mappa: aggiorna il punto (si salva solo con "Salva").
  function cambiaPosizione(lat, lng) {
    setLatitudine(lat)
    setLongitudine(lng)
  }

  async function salva(evento) {
    evento.preventDefault()
    // Le caselle non hanno un "required" per il gruppo: questo controllo lo facciamo noi
    // (e lo rifà il backend con @NotEmpty).
    if (idColture.length === 0) {
      setAvviso('Scegli almeno una coltura')
      return
    }
    setAvviso('')
    setInInvio(true)
    try {
      // Number("2") → 2: il backend vuole un numero (Long), il <select> ci dà un testo.
      await modificaStazione(id, { nome, idCampo: Number(idCampo), idColture, latitudine, longitudine })
      // Tutto salvato → si torna alla pagina della stazione, che ricarica i dati aggiornati.
      vaiA(`/stazione/${id}`)
    } catch (e) {
      if (e.stato === 401) {
        vaiA('/login')
      } else if (e.stato === 400) {
        setAvviso('Controlla i dati: nome (al massimo 50 caratteri), campo, almeno una coltura e posizione')
      } else if (e.stato === 404) {
        setNonTrovata(true)
      } else if (e.stato === 409) {
        setAvviso('La stazione non è ancora stata attivata')
      } else {
        setAvviso(e.message)
      }
      setInInvio(false)   // qui e non nel finally: se è andato bene abbiamo già cambiato pagina
    }
  }

  // ----- DISEGNO -----

  if (nonTrovata) {
    return (
      <section>
        <h2>Stazione non trovata</h2>
        <Link to="/">Torna alle tue stazioni</Link>
      </section>
    )
  }

  if (errore) {
    return (
      <section>
        <Link to={`/stazione/${id}`}>← Torna alla stazione</Link>
        <p className="messaggio-errore">{errore}</p>
      </section>
    )
  }

  if (campi === null || colture === null) {
    return <p>Caricamento…</p>
  }

  return (
    <section className="modifica">
      <Link to={`/stazione/${id}`}>← Torna alla stazione</Link>
      <h2>Modifica stazione</h2>

      <form onSubmit={salva}>
        <label htmlFor="modifica-nome">Nome</label>
        <input
          id="modifica-nome"
          value={nome}
          onChange={(e) => setNome(e.target.value)}
          required
          maxLength={50}
        />

        <label htmlFor="modifica-campo">Campo</label>
        {campi.length === 0 ? (
          // Senza campi la tendina sarebbe vuota: mandiamo l'utente a crearne uno.
          <p>Non hai ancora campi: <Link to="/campi">creane uno</Link>.</p>
        ) : (
          // <select> = tendina; ogni <option> è una scelta. value = cosa si salva, il testo = cosa si vede.
          <select
            id="modifica-campo"
            value={idCampo}
            onChange={(e) => setIdCampo(e.target.value)}
            required
          >
            {/* Scelta vuota iniziale, solo se la stazione non ha ancora un campo */}
            <option value="" disabled>Scegli un campo</option>
            {campi.map((c) => (
              <option key={c.idCampo} value={String(c.idCampo)}>{c.nomeCampo}</option>
            ))}
          </select>
        )}

        {/* <fieldset> raggruppa più caselle che rispondono alla stessa domanda; <legend> è il titolo del gruppo */}
        <fieldset className="modifica-colture">
          <legend>Colture</legend>
          {colture.map((c) => (
            // <label> intorno alla casella: si può cliccare anche sul nome, non solo sul quadratino.
            <label key={c.idColtura}>
              <input
                type="checkbox"
                checked={idColture.includes(c.idColtura)}
                onChange={() => cambiaColtura(c.idColtura)}
              />
              {c.nomeColtura}
            </label>
          ))}
        </fieldset>

        {/* Avviso deciso il 6/12: colori e soglie si aggiornano subito, il consiglio dell'AI no. */}
        {coltureCambiate && (
          <p className="modifica-nota">
            L'ultimo consiglio dell'AI si riferisce alle colture di prima: dopo il salvataggio puoi chiederne uno nuovo.
          </p>
        )}

        {/* Posizione sulla mappa. Un componente da solo non è un campo del modulo:
            il valore lo teniamo noi (latitudine, longitudine) e SceltaPosizione ci avvisa a ogni clic. */}
        <fieldset className="modifica-posizione">
          <legend>Posizione</legend>
          <SceltaPosizione latitudine={latitudine} longitudine={longitudine} alCambio={cambiaPosizione} />
          {campoCambiato && (
            <p className="modifica-nota">
              Hai cambiato campo: controlla che il punto sulla mappa sia ancora giusto.
            </p>
          )}
        </fieldset>

        {avviso && <p className="messaggio-errore">{avviso}</p>}

        <div className="modifica-bottoni">
          <button type="submit" disabled={inInvio || campi.length === 0}>
            {inInvio ? 'Salvataggio…' : 'Salva'}
          </button>
          <button type="button" onClick={() => vaiA(`/stazione/${id}`)} disabled={inInvio}>
            Annulla
          </button>
        </div>
      </form>
    </section>
  )
}

export default ModificaStazione
