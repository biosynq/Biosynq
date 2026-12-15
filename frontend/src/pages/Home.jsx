// Pagina Home: panoramica di tutte le stazioni dell'utente
// (principio di Shneiderman: prima la panoramica, poi i dettagli).
// I dati arrivano dal backend: GET /api/v1/stazioni (solo le stazioni dell'utente loggato).
import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router'
import { caricaStazioni } from '../api.js'
import CartaStazione from '../components/CartaStazione.jsx'
import { etichette } from '../logica/testi.js'
import './Home.css'

// Il "colore" di una carta come lo vede l'utente: se è offline vince il grigio
// (stessa regola di CartaStazione). Serve al filtro per stato.
function statoCarta(carta) {
  return carta.offline ? 'offline' : carta.stato.toLowerCase()
}

function Home() {
  // Le carte ricevute dal backend. null = "non sono ancora arrivate" (diverso da [] = "nessuna stazione").
  const [carte, setCarte] = useState(null)

  // Messaggio di errore ('' = nessun errore).
  const [errore, setErrore] = useState('')

  // I tre filtri (FE-3). '' = "Tutti": nessun filtro su quella voce.
  // Il campo si salva come testo perché <select> lavora sempre con testi (come in ModificaStazione).
  const [filtroCampo, setFiltroCampo] = useState('')
  const [filtroColtura, setFiltroColtura] = useState('')
  const [filtroStato, setFiltroStato] = useState('')

  const vaiA = useNavigate()

  // useEffect = "esegui questa funzione DOPO che la pagina è stata disegnata".
  // Il secondo argomento [vaiA] dice QUANDO rieseguirla: solo se vaiA cambia, cioè in pratica
  // una volta sola, quando la Home compare. Senza useEffect la richiesta partirebbe a OGNI
  // ridisegno: setCarte ridisegna → nuova richiesta → setCarte → ... all'infinito.
  useEffect(() => {
    // La funzione di useEffect non può essere async: ne creiamo una dentro e la chiamiamo subito.
    async function carica() {
      try {
        const dati = await caricaStazioni()
        setCarte(dati)        // React ridisegna la pagina con le carte
      } catch (e) {
        if (e.stato === 401) {
          // Non sei loggato (o la sessione è scaduta, es. dopo un riavvio del server) → al login.
          vaiA('/login')
        } else {
          setErrore(e.message)  // es. "Server non raggiungibile"
        }
      }
    }
    carica()
  }, [vaiA])

  // Tre "return anticipati", uno per ogni situazione possibile: il primo che vale esce subito.
  if (errore) {
    return (
      <section>
        <h2>Le mie stazioni</h2>
        <p className="messaggio-errore">{errore}</p>
      </section>
    )
  }

  if (carte === null) {
    return (
      <section>
        <h2>Le mie stazioni</h2>
        <p>Caricamento…</p>
      </section>
    )
  }

  if (carte.length === 0) {
    return (
      <section>
        <h2>Le mie stazioni</h2>
        <p>Non hai ancora stazioni attive.</p>
        {/* Utente nuovo: è qui che il bottone serve di più */}
        <button onClick={() => vaiA('/aggiungi-stazione')}>Aggiungi stazione</button>
      </section>
    )
  }

  // --- Voci delle tendine: solo i campi e le colture che l'utente ha DAVVERO nelle sue stazioni ---
  // Due stazioni nello stesso campo non devono creare due voci uguali → controllo con .some() / .includes().
  const campi = []
  const colture = []
  for (const carta of carte) {
    if (carta.idCampo !== null && !campi.some((c) => c.id === carta.idCampo)) {
      campi.push({ id: carta.idCampo, nome: carta.nomeCampo })
    }
    for (const coltura of carta.colture) {
      if (!colture.includes(coltura)) {
        colture.push(coltura)
      }
    }
  }
  colture.sort() // in ordine alfabetico

  // --- Le carte da mostrare ---
  // Il filtro avviene tutto nel browser: le carte le abbiamo già, il backend non viene richiamato.
  // Una carta passa se supera TUTTI e tre i controlli; un filtro vuoto ('') fa passare tutto.
  const carteFiltrate = carte.filter((carta) =>
    (filtroCampo === '' || String(carta.idCampo) === filtroCampo) &&
    (filtroColtura === '' || carta.colture.includes(filtroColtura)) &&
    (filtroStato === '' || statoCarta(carta) === filtroStato)
  )

  function azzeraFiltri() {
    setFiltroCampo('')
    setFiltroColtura('')
    setFiltroStato('')
  }

  return (
    <section>
      <h2>Le mie stazioni</h2>
      {/* Senza type il bottone è verde (CSS generale): è l'azione principale della pagina */}
      <button className="home-aggiungi" onClick={() => vaiA('/aggiungi-stazione')}>Aggiungi stazione</button>

      {/* Con una sola stazione i filtri non servono: li mostriamo da 2 in su. */}
      {carte.length > 1 && (
        <div className="filtri">
          <label>
            Campo
            <select value={filtroCampo} onChange={(e) => setFiltroCampo(e.target.value)}>
              <option value="">Tutti</option>
              {campi.map((c) => (
                <option key={c.id} value={String(c.id)}>{c.nome}</option>
              ))}
            </select>
          </label>

          <label>
            Coltura
            <select value={filtroColtura} onChange={(e) => setFiltroColtura(e.target.value)}>
              <option value="">Tutte</option>
              {colture.map((nome) => (
                <option key={nome} value={nome}>{nome}</option>
              ))}
            </select>
          </label>

          <label>
            Stato
            <select value={filtroStato} onChange={(e) => setFiltroStato(e.target.value)}>
              <option value="">Tutti</option>
              {/* Le stesse etichette scritte sulle carte (verde → "In salute", ...) */}
              {Object.entries(etichette).map(([chiave, testo]) => (
                <option key={chiave} value={chiave}>{testo}</option>
              ))}
            </select>
          </label>

          <button type="button" onClick={azzeraFiltri}>Azzera filtri</button>
        </div>
      )}

      {carteFiltrate.length === 0 ? (
        <p>Nessuna stazione corrisponde ai filtri.</p>
      ) : (
        <div className="griglia-carte">
          {/* Una carta per ogni stazione che ha passato i filtri.
              idStazione è il nome del campo nel JSON del backend (CartaStazioneDto). */}
          {carteFiltrate.map((carta) => (
            <CartaStazione key={carta.idStazione} stazione={carta} />
          ))}
        </div>
      )}
    </section>
  )
}

export default Home
