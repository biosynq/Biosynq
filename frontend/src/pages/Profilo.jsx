// Il profilo: i dati dell'utente, la chiave per collegare le stazioni (Copia e Genera nuova) e il piano.
// Il profilo non lo chiede al backend perché ce l'ha già App (fa GET /api/v1/auth/me quando si apre il sito)
// e ce lo passa come prop. L'unica richiesta parte da "Genera una nuova chiave"
import { useState } from 'react'
import { Link, useNavigate } from 'react-router'
import { rigeneraChiave } from '../api.js'
import { iniziali } from '../logica/testi.js'
import { IconaChiave, IconaCopia, IconaOk, IconaProfilo, IconaScudo, IconaCalendario, IconaAllarme, IconaFoglia, IconaStazione, IconaCampi, IconaAi } from '../components/Icone.jsx'
import './Profilo.css'

// setUtente serve ad aggiornare App col profilo che ha la chiave nuova
function Profilo({ utente, setUtente }) {
  // copiata resta true per 2 secondi dopo "Copia", inInvio è true mentre il backend crea la chiave
  const [copiata, setCopiata] = useState(false)
  const [inInvio, setInInvio] = useState(false)
  const [errore, setErrore] = useState('')
  const vaiA = useNavigate()

  async function copia() {
    try {
      // navigator.clipboard sono gli appunti del computer (come Cmd+C). Funziona solo su localhost o su https
      await navigator.clipboard.writeText(utente.chiaveUtenteStazioni)
      setCopiata(true)
      // dopo 2000 millisecondi la scritta torna "Copia"
      setTimeout(() => setCopiata(false), 2000)
    } catch {
      setErrore('Copia non riuscita: seleziona la chiave e copiala a mano')
    }
  }

  async function generaNuova() {
    // window.confirm apre la finestrella con OK e Annulla, se si preme Annulla ci fermiamo qui
    if (!window.confirm('Vuoi davvero generare una nuova chiave? Quella vecchia non servirà più per collegare stazioni nuove.')) return
    setErrore('')
    setInInvio(true)
    try {
      // il backend risponde col profilo aggiornato, App lo riceve e questa pagina si ridisegna con la chiave nuova
      setUtente(await rigeneraChiave())
    } catch (e) {
      if (e.stato === 401) vaiA('/login')
      else setErrore(e.message)
    } finally {
      setInInvio(false)
    }
  }

  // con dateStyle 'long' la data viene tipo "2 dicembre 2026"
  const iscritto = new Date(utente.dataCreazione).toLocaleDateString('it-IT', { dateStyle: 'long' })

  return (
    <>
      <div className="pagina-testa">
        <div>
          <span className="occhiello">Account</span>
          <h1>Profilo</h1>
          <p>I tuoi dati e le credenziali per collegare nuove stazioni.</p>
        </div>
      </div>

      <div className="profilo-griglia">
        {/* Scheda identità */}
        <section className="pannello profilo-identita">
          <div className="profilo-copertina" aria-hidden="true" />
          <span className="avatar profilo-avatar">{iniziali(utente.nomeUtente)}</span>
          <h2>{utente.nomeUtente}</h2>
          <p>{utente.email}</p>
          <span className="badge badge-verde">Account attivo</span>

          {/* <dl> è un elenco di coppie nome e valore: <dt> è il nome, <dd> il valore */}
          <dl className="profilo-dati">
            <div><dt><IconaProfilo dimensione={15} /> Nome</dt><dd>{utente.nomeUtente}</dd></div>
            <div><dt><IconaCalendario dimensione={15} /> Iscritto dal</dt><dd>{iscritto}</dd></div>
          </dl>
        </section>

        <div className="profilo-colonna">
        {/* Chiave stazioni */}
        <section className="pannello">
          <div className="pannello-testa">
            <div>
              <h2><span className="icona-tondo"><IconaChiave dimensione={18} /></span>Chiave per le stazioni</h2>
              <p>Da inserire nel portale Wi-Fi della stazione per collegarla al tuo account.</p>
            </div>
          </div>

          <div className="chiave">
            {/* in <code> i caratteri sono tutti larghi uguali e la chiave si legge meglio */}
            <code>{utente.chiaveUtenteStazioni}</code>
            <button type="button" onClick={copia}>
              {copiata ? <><IconaOk dimensione={16} /> Copiata</> : <><IconaCopia dimensione={16} /> Copia</>}
            </button>
          </div>

          <div className="avviso avviso-azzurro profilo-info">
            <IconaScudo dimensione={18} />
            <div>
              <strong>Tienila riservata.</strong> Chi conosce la chiave può collegare stazioni al tuo account.
              Se pensi che sia stata vista da altri, generane una nuova: le stazioni già collegate continuano a funzionare.
            </div>
          </div>

          <div className="profilo-rigenera">
            <button type="button" onClick={generaNuova} disabled={inInvio}>
              {inInvio ? 'Generazione in corso…' : 'Genera una nuova chiave'}
            </button>
          </div>

          {errore && <p className="messaggio-errore"><IconaAllarme dimensione={18} /> {errore}</p>}
        </section>

        {/* Piano: arriva già dentro il profilo (GET /api/v1/auth/me), come la chiave.
            utente.piano può essere null se l'utente non ha un abbonamento: allora non mostriamo niente. */}
        {utente.piano && (
          <section className="pannello profilo-piano">
            <div className="pannello-testa">
              <div>
                <h2><span className="icona-tondo azzurro"><IconaFoglia dimensione={18} /></span>Il mio piano</h2>
                <p>Cosa è incluso nel tuo abbonamento.</p>
              </div>
              <span className={`piano-nome ${Number(utente.piano.costo) === 0 ? '' : 'pro'}`}>{utente.piano.nome}</span>
            </div>

            <div className="piano-voci">
              <div>
                <IconaStazione dimensione={18} />
                <span>Stazioni</span>
                {/* Singolare o plurale col ternario: "1 stazione" / "10 stazioni" */}
                <strong>{utente.piano.maxStazioni} {utente.piano.maxStazioni === 1 ? 'stazione' : 'stazioni'}</strong>
              </div>
              <div>
                <IconaCampi dimensione={18} />
                <span>Campi</span>
                {/* 999 nel database = "senza limite" */}
                <strong>
                  {utente.piano.maxCampi >= 999
                    ? 'illimitati'
                    : `${utente.piano.maxCampi} ${utente.piano.maxCampi === 1 ? 'campo' : 'campi'}`}
                </strong>
              </div>
              <div>
                <IconaCalendario dimensione={18} />
                <span>Storico</span>
                <strong>ultimi {utente.piano.giorniStorico} giorni</strong>
              </div>
              <div>
                <IconaAi dimensione={18} />
                <span>Consigli AI</span>
                <strong>
                  {utente.piano.maxAnalisiAi} {utente.piano.maxAnalisiAi === 1 ? 'richiesta' : 'richieste'} / giorno per stazione
                </strong>
              </div>
            </div>

            <div className="piano-costo">
              <span>Costo</span>
              {/* toLocaleString mette la virgola: 9.9 → "9,90" */}
              <strong>
                {Number(utente.piano.costo) === 0
                  ? 'Gratuito'
                  : `${Number(utente.piano.costo).toLocaleString('it-IT', { minimumFractionDigits: 2 })} € al mese`}
              </strong>
            </div>

            {/* verso la pagina dei piani, chi è Free vede anche "Passa al piano Pro" (che porta al team vendite).
                lo stile di .piano-bottone sta in PianiAcquisti.css (il CSS importato da una pagina vale in tutto il sito) */}
            <div className="piano-azioni">
              {Number(utente.piano.costo) === 0 && (
                <Link to="/contatta?tipo=pro" className="piano-bottone">Passa al piano Pro</Link>
              )}
              <Link to="/piani">Confronta i piani</Link>
            </div>
          </section>
        )}
        </div>
      </div>
    </>
  )
}

export default Profilo
