// La pagina 404, compare quando l'indirizzo non corrisponde a nessuna Route di App.jsx
import { useNavigate } from 'react-router'
import { IconaFoglia } from '../components/Icone.jsx'

function NonTrovata() {
  const vaiA = useNavigate()
  return (
    <div className="pannello vuoto" style={{ marginTop: 24, padding: '72px 24px' }}>
      <span className="icona-grande"><IconaFoglia dimensione={34} /></span>
      <h3 style={{ fontSize: '2.2rem', margin: '10px 0 0' }}>404</h3>
      <h3>Pagina non trovata</h3>
      <p>L'indirizzo che hai scritto non esiste, oppure la pagina è stata spostata.</p>
      <button onClick={() => vaiA('/')}>Torna alla panoramica</button>
    </div>
  )
}

export default NonTrovata
