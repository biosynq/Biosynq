// Logo di BIOSYNQ: una foglia di vetro con le nervature che finiscono in "nodi",
// come i collegamenti di un circuito (bio + synq = natura + dati sincronizzati).
// Il simbolo è un'immagine PNG con lo sfondo trasparente, ritagliata dal logo ufficiale
// (src/assets/logo-biosynq-completo.jpg). Importarla così fa gestire il file a Vite,
// che gli dà un nome con un codice (es. logo-simbolo-a1b2c3.png): il browser non usa una copia vecchia in cache.
import './Logo.css'
import simbolo from '../assets/logo-simbolo.png'

// Solo il simbolo (la foglia). dimensione = lato in pixel.
export function SimboloLogo({ dimensione = 40 }) {
  return (
    <img
      className="logo-simbolo"
      src={simbolo}
      width={dimensione}
      height={dimensione}
      alt=""            // decorativo: il nome BIOSYNQ è già scritto accanto (i lettori di schermo lo saltano)
    />
  )
}

// Simbolo + scritta. chiaro = scritta bianca (per gli sfondi scuri, es. barra laterale).
// "= false", "= 40", "= true" sono i valori usati se la pagina non passa quella proprietà.
function Logo({ chiaro = false, dimensione = 40, sottotitolo = true }) {
  return (
    <div className={chiaro ? 'logo logo-chiaro' : 'logo'}>
      <SimboloLogo dimensione={dimensione} />
      <div className="logo-testo">
        <span className="logo-nome">BIOSYNQ</span>
        {/* Lo slogan del logo ufficiale */}
        {sottotitolo && <span className="logo-sottotitolo">Understand nature, predict change.</span>}
      </div>
    </div>
  )
}

export default Logo
