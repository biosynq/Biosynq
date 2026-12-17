// Pagina del profilo: dati dell'utente + chiave per collegare le stazioni (Copia e Genera nuova).
// NON chiede il profilo al backend: lo ha già App (GET /api/v1/auth/me all'apertura del sito)
// e ce lo passa come prop. L'unica richiesta parte da "Genera una nuova chiave".
import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router'
import { rigeneraChiave } from '../api.js'
import './Profilo.css'

// utente    = il profilo (undefined = App sta ancora chiedendo, null = nessuno è entrato)
// setUtente = per aggiornare App con il profilo che contiene la chiave nuova
function Profilo({ utente, setUtente }) {
  const [copiata, setCopiata] = useState(false)   // true per 2 secondi dopo "Copia"
  const [inInvio, setInInvio] = useState(false)   // true mentre il backend genera la chiave
  const [errore, setErrore] = useState('')

  const vaiA = useNavigate()

  // Se nessuno è entrato → al login. Si fa in useEffect perché cambiare pagina
  // durante il disegno del componente non è permesso.
  // [utente, vaiA] = ricontrolla quando cambia utente (es. da undefined a null).
  useEffect(() => {
    if (utente === null) {
      vaiA('/login')
    }
  }, [utente, vaiA])

  async function copia() {
    try {
      // navigator.clipboard = gli "appunti" del computer (come Cmd+C).
      // Funziona solo su localhost o su https (Render sarà https).
      await navigator.clipboard.writeText(utente.chiaveUtenteStazioni)
      setCopiata(true)
      // setTimeout = "esegui questa funzione tra 2000 millisecondi": la scritta torna "Copia".
      setTimeout(() => setCopiata(false), 2000)
    } catch {
      setErrore('Copia non riuscita: seleziona la chiave e copiala a mano')
    }
  }

  async function generaNuova() {
    // window.confirm = finestra del browser con OK / Annulla: restituisce true solo con OK.
    const conferma = window.confirm(
      'Vuoi davvero generare una nuova chiave? Quella vecchia non servirà più per collegare stazioni nuove.'
    )
    if (!conferma) {
      return
    }

    setErrore('')
    setInInvio(true)
    try {
      const profilo = await rigeneraChiave()
      // App riceve il profilo nuovo → ridisegna anche questa pagina con la chiave nuova.
      setUtente(profilo)
    } catch (e) {
      if (e.stato === 401) {
        vaiA('/login')
      } else {
        setErrore(e.message)
      }
    } finally {
      setInInvio(false)
    }
  }

  // Finché non sappiamo chi è entrato (o mentre si va al login) non c'è niente da mostrare.
  if (!utente) {
    return (
      <section>
        <h2>Il mio profilo</h2>
        <p>Caricamento…</p>
      </section>
    )
  }

  return (
    <section className="profilo">
      <h2>Il mio profilo</h2>

      {/* <dl> = elenco di coppie "nome → valore": <dt> è il nome, <dd> il valore */}
      <dl className="profilo-dati">
        <dt>Nome</dt>
        <dd>{utente.nomeUtente}</dd>
        <dt>Email</dt>
        <dd>{utente.email}</dd>
        <dt>Iscritto dal</dt>
        {/* dateStyle 'long' = "2 dicembre 2026" */}
        <dd>{new Date(utente.dataCreazione).toLocaleDateString('it-IT', { dateStyle: 'long' })}</dd>
      </dl>

      {/* Il piano arriva già dentro il profilo (GET /api/v1/auth/me), come la chiave.
          utente.piano può essere null solo se l'utente non ha un abbonamento: allora non mostriamo niente. */}
      {utente.piano && (
        <>
          <h3>Il mio piano: {utente.piano.nome}</h3>
          {/* Stessa griglia "nome → valore" dei dati qui sopra (classe profilo-dati) */}
          <dl className="profilo-dati">
            {/* Singolare o plurale col ternario: "1 stazione" / "10 stazioni" */}
            <dt>Stazioni</dt>
            <dd>{utente.piano.maxStazioni} {utente.piano.maxStazioni === 1 ? 'stazione' : 'stazioni'}</dd>
            <dt>Campi</dt>
            {/* 999 nel database = "senza limite": all'utente scriviamo "illimitati" */}
            <dd>
              {utente.piano.maxCampi >= 999
                ? 'illimitati'
                : `${utente.piano.maxCampi} ${utente.piano.maxCampi === 1 ? 'campo' : 'campi'}`}
            </dd>
            <dt>Storico</dt>
            <dd>grafici degli ultimi {utente.piano.giorniStorico} giorni</dd>
            <dt>Consigli AI</dt>
            <dd>
              {utente.piano.maxAnalisiAi} {utente.piano.maxAnalisiAi === 1 ? 'richiesta' : 'richieste'} al giorno per stazione
            </dd>
            <dt>Costo</dt>
            {/* Number(...) perché costo arriva come numero (0 o 9.9); toLocaleString mette la virgola: "9,90" */}
            <dd>
              {Number(utente.piano.costo) === 0
                ? 'gratuito'
                : `${Number(utente.piano.costo).toLocaleString('it-IT', { minimumFractionDigits: 2 })} € al mese`}
            </dd>
          </dl>
        </>
      )}

      <h3>Chiave per le stazioni</h3>
      <p>La inserisci nel portale Wi-Fi della stazione per collegarla al tuo account.</p>

      <div className="profilo-chiave">
        {/* <code> = testo con caratteri tutti larghi uguali: la chiave si legge meglio */}
        <code>{utente.chiaveUtenteStazioni}</code>
        <button type="button" onClick={copia}>
          {copiata ? 'Copiata' : 'Copia'}
        </button>
      </div>

      <button type="button" onClick={generaNuova} disabled={inInvio}>
        {inInvio ? 'Generazione in corso…' : 'Genera una nuova chiave'}
      </button>
      <p className="profilo-nota">Le stazioni già collegate continuano a funzionare.</p>

      {errore && <p className="messaggio-errore">{errore}</p>}
    </section>
  )
}

export default Profilo
