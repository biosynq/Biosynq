// Pagina Home: panoramica di tutte le stazioni dell'utente
// (principio di Shneiderman: prima la panoramica, poi i dettagli).
// I dati arrivano dal backend: GET /api/v1/stazioni (solo le stazioni dell'utente loggato).
import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router'
import { caricaStazioni } from '../api.js'
import CartaStazione from '../components/CartaStazione.jsx'

function Home() {
  // Le carte ricevute dal backend. null = "non sono ancora arrivate" (diverso da [] = "nessuna stazione").
  const [carte, setCarte] = useState(null)

  // Messaggio di errore ('' = nessun errore).
  const [errore, setErrore] = useState('')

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
      </section>
    )
  }

  return (
    <section>
      <h2>Le mie stazioni</h2>

      <div className="griglia-carte">
        {/* Come prima, ma con i dati veri: una carta per ogni stazione.
            idStazione è il nome del campo nel JSON del backend (CartaStazioneDto). */}
        {carte.map((carta) => (
          <CartaStazione key={carta.idStazione} stazione={carta} />
        ))}
      </div>
    </section>
  )
}

export default Home
