// Pagina Home: qui andrà la panoramica di tutte le stazioni dell'utente
// (principio di Shneiderman: prima la panoramica, poi i dettagli).

// Graffe { } perché il file dei dati usa "export const" (export con nome),
// non "export default". Il percorso parte da pages/ e risale con ../
import { stazioniFinte } from '../dati/stazioniFinte.js'
import CartaStazione from '../components/CartaStazione.jsx'

function Home() {
  return (
    <section>
      <h2>Le mie stazioni</h2>

      <div className="griglia-carte">
        {/* Per ogni stazione creo una carta e le passo i dati come prop.
            key resta qui, sull'elemento creato dal .map() */}
        {stazioniFinte.map((stazione) => (
          <CartaStazione key={stazione.id} stazione={stazione} />
        ))}
      </div>
    </section>
  )
}

export default Home
