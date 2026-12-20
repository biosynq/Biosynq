// PROFILO: scheda account e chiave per collegare le stazioni. Logica invariata.
import { useState } from 'react'
import { useNavigate } from 'react-router'
import { rigeneraChiave } from '../api.js'
import { iniziali } from '../logica/testi.js'
import { IconaChiave, IconaCopia, IconaOk, IconaProfilo, IconaScudo, IconaCalendario, IconaAllarme, IconaFoglia, IconaStazione, IconaCampi, IconaAi } from '../components/Icone.jsx'
import './Profilo.css'

function Profilo({ utente, setUtente }) {
  const [copiata, setCopiata] = useState(false)
  const [inInvio, setInInvio] = useState(false)
  const [errore, setErrore] = useState('')
  const vaiA = useNavigate()

  async function copia() {
    try {
      await navigator.clipboard.writeText(utente.chiaveUtenteStazioni)
      setCopiata(true)
      setTimeout(() => setCopiata(false), 2000)
    } catch {
      setErrore('Copia non riuscita: seleziona la chiave e copiala a mano')
    }
  }

  async function generaNuova() {
    if (!window.confirm('Vuoi davvero generare una nuova chiave? Quella vecchia non servirà più per collegare stazioni nuove.')) return
    setErrore('')
    setInInvio(true)
    try {
      setUtente(await rigeneraChiave())
    } catch (e) {
      if (e.stato === 401) vaiA('/login')
      else setErrore(e.message)
    } finally {
      setInInvio(false)
    }
  }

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
          </section>
        )}
        </div>
      </div>
    </>
  )
}

export default Profilo
