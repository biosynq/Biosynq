// Strumenti di React Router
import { BrowserRouter, Routes, Route, Link } from 'react-router'

// Le pagine dell'app
import Home from './pages/Home.jsx'
import Stazione from './pages/Stazione.jsx'
import Login from './pages/Login.jsx'

// App = fa da centralino e sceglie quale pagina mostrare
function App() {
  return (
    // BrowserRouter tiene d'occhio l'indirizzo nella barra del browser
    <BrowserRouter>
      <main>
        {/* Parte fissa: si vede in TUTTE le pagine */}
        <h1>BIOSYNQ</h1>
        <nav>
          {/* Link al posto di <a>: cambia pagina senza ricaricare (SPA) */}
          <Link to="/">Home</Link> |{' '}
          <Link to="/login">Login</Link>
        </nav>

        {/* Parte che cambia: Routes mostra solo la Route che corrisponde all'indirizzo */}
        <Routes>
          <Route path="/" element={<Home />} />
          {/* :id = parte variabile dell'indirizzo (/stazione/1, /stazione/2, ...) */}
          <Route path="/stazione/:id" element={<Stazione />} />
          <Route path="/login" element={<Login />} />
        </Routes>

        <footer>
          <p>Progetto BIOSYNQ - Politecnico di Bari</p>
        </footer>
      </main>
    </BrowserRouter>
  )
}

export default App
