// I MIEI CAMPI: i campi dell'azienda come schede, con creazione, rinomina, eliminazione
// e disegno del perimetro sulla mappa (PUT /api/v1/campi/{id}/perimetro).
// Logica del team invariata (CampoController nel backend), presentazione nuova.
import { Fragment, useEffect, useState } from 'react'
import { useNavigate } from 'react-router'
import { caricaCampi, creaCampo, rinominaCampo, eliminaCampo, salvaPerimetro } from '../api.js'
import DisegnoPerimetro from '../components/DisegnoPerimetro.jsx'
import { IconaCampi, IconaPiu, IconaMatita, IconaCestino, IconaStazione, IconaAllarme, IconaMappa, IconaChiudi } from '../components/Icone.jsx'
import './Campi.css'

function testoStazioni(numero) {
  return numero === 1 ? '1 stazione' : `${numero} stazioni`
}

// Disegnino del perimetro nella copertina della scheda: gli angoli (lat/lng) vengono
// "stirati" dentro un riquadro 100×60, così si riconosce la forma del campo.
function FormaCampo({ perimetro }) {
  const lat = perimetro.map((p) => p.lat)
  const lng = perimetro.map((p) => p.lng)
  const minLat = Math.min(...lat), maxLat = Math.max(...lat)
  const minLng = Math.min(...lng), maxLng = Math.max(...lng)
  // Stessa scala sui due assi (altrimenti un campo lungo e stretto diventerebbe quadrato)
  const scala = Math.min(84 / (maxLng - minLng || 1), 48 / (maxLat - minLat || 1))
  const larg = (maxLng - minLng) * scala
  const alt = (maxLat - minLat) * scala
  const punti = perimetro
    .map((p) => {
      const x = 50 - larg / 2 + (p.lng - minLng) * scala
      const y = 30 + alt / 2 - (p.lat - minLat) * scala   // la latitudine cresce verso l'alto, la y verso il basso
      return `${x.toFixed(1)},${y.toFixed(1)}`
    })
    .join(' ')
  return (
    <svg className="campo-forma" viewBox="0 0 100 60" aria-hidden="true">
      <polygon points={punti} />
    </svg>
  )
}

function Campi() {
  const [campi, setCampi] = useState(null)
  const [errore, setErrore] = useState('')
  const [avviso, setAvviso] = useState('')
  const [nuovoNome, setNuovoNome] = useState('')
  // Angoli del perimetro del campo NUOVO (facoltativo) e se la sua mappa è aperta
  const [nuoviPunti, setNuoviPunti] = useState([])
  const [disegnoNuovo, setDisegnoNuovo] = useState(false)
  const [idInModifica, setIdInModifica] = useState(null)
  const [nomeInModifica, setNomeInModifica] = useState('')
  // Campo ESISTENTE di cui si sta disegnando il perimetro (una mappa alla volta)
  const [idPerimetro, setIdPerimetro] = useState(null)
  const [puntiInModifica, setPuntiInModifica] = useState([])
  const [inInvio, setInInvio] = useState(false)
  const vaiA = useNavigate()

  useEffect(() => {
    async function carica() {
      try {
        setCampi(await caricaCampi())
      } catch (e) {
        if (e.stato === 401) vaiA('/login')
        else setErrore(e.message)
      }
    }
    carica()
  }, [vaiA])

  function gestisciErrore(e, frase409) {
    if (e.stato === 401) vaiA('/login')
    else if (e.stato === 409) setAvviso(frase409)
    else if (e.stato === 403) setAvviso('Il piano Free include un solo campo. Passa al piano Pro per crearne quanti vuoi.')
    else if (e.stato === 400) setAvviso('Scrivi un nome (al massimo 50 caratteri)')
    else if (e.stato === 404) setAvviso('Campo non trovato: ricarica la pagina')
    else setAvviso(e.message)
  }

  async function crea(evento) {
    evento.preventDefault()
    setAvviso('')

    // 1 o 2 angoli non fanno un perimetro: meglio dirlo subito che creare un campo a metà
    if (nuoviPunti.length > 0 && nuoviPunti.length < 3) {
      setAvviso('Per il perimetro servono almeno 3 angoli (oppure toglili con "Annulla ultimo punto")')
      return
    }

    setInInvio(true)
    try {
      let campo = await creaCampo(nuovoNome)

      // Perimetro disegnato: seconda richiesta. Se fallisce il campo resta (senza perimetro).
      if (nuoviPunti.length >= 3) {
        try {
          campo = await salvaPerimetro(campo.idCampo, nuoviPunti)
        } catch {
          setAvviso('Campo creato, ma il perimetro non è stato salvato: potrai disegnarlo di nuovo più tardi')
        }
      }

      setCampi([...campi, campo])
      setNuovoNome('')
      setNuoviPunti([])
      setDisegnoNuovo(false)
    } catch (e) {
      gestisciErrore(e, 'Hai già un campo con questo nome')
    } finally {
      setInInvio(false)
    }
  }

  function apriDisegnoNuovo() {
    setAvviso('')
    setIdPerimetro(null)      // una mappa alla volta
    setDisegnoNuovo(true)
  }

  function iniziaRinomina(campo) {
    setAvviso('')
    setIdPerimetro(null)      // se era aperta una mappa, la chiude: una modifica alla volta
    setIdInModifica(campo.idCampo)
    setNomeInModifica(campo.nomeCampo)
  }

  async function salvaRinomina(evento) {
    evento.preventDefault()
    setAvviso('')
    setInInvio(true)
    try {
      const aggiornato = await rinominaCampo(idInModifica, nomeInModifica)
      setCampi(campi.map((c) => (c.idCampo === aggiornato.idCampo ? aggiornato : c)))
      setIdInModifica(null)
    } catch (e) {
      gestisciErrore(e, 'Hai già un altro campo con questo nome')
    } finally {
      setInInvio(false)
    }
  }

  function iniziaPerimetro(campo) {
    setAvviso('')
    setIdInModifica(null)     // se era aperta una rinomina, la chiude
    setDisegnoNuovo(false)
    setIdPerimetro(campo.idCampo)
    setPuntiInModifica(campo.perimetro ?? [])   // null = mai disegnato → si parte da zero
  }

  async function salvaDisegno() {
    setAvviso('')
    setInInvio(true)
    try {
      const aggiornato = await salvaPerimetro(idPerimetro, puntiInModifica)
      setCampi(campi.map((c) => (c.idCampo === aggiornato.idCampo ? aggiornato : c)))
      setIdPerimetro(null)
    } catch (e) {
      gestisciErrore(e, 'Perimetro non salvato')
    } finally {
      setInInvio(false)
    }
  }

  async function elimina(campo) {
    if (!window.confirm(`Vuoi davvero eliminare il campo "${campo.nomeCampo}"?`)) return
    setAvviso('')
    setInInvio(true)
    try {
      await eliminaCampo(campo.idCampo)
      setCampi(campi.filter((c) => c.idCampo !== campo.idCampo))
    } catch (e) {
      gestisciErrore(e, 'Il campo contiene ancora delle stazioni: spostale prima in un altro campo')
    } finally {
      setInInvio(false)
    }
  }

  const totaleStazioni = campi ? campi.reduce((s, c) => s + c.numeroStazioni, 0) : 0
  const disegnati = campi ? campi.filter((c) => c.perimetro != null).length : 0

  return (
    <>
      <div className="pagina-testa">
        <div>
          <span className="occhiello">Gestione</span>
          <h1>Campi</h1>
          <p>Raggruppa le stazioni per appezzamento e disegnane il perimetro sulla mappa.</p>
        </div>
        {campi && campi.length > 0 && (
          <div className="campi-sommario">
            <div><strong>{campi.length}</strong><span>campi</span></div>
            <div><strong>{totaleStazioni}</strong><span>stazioni assegnate</span></div>
            <div><strong>{disegnati}</strong><span>perimetri disegnati</span></div>
          </div>
        )}
      </div>

      {errore && <p className="messaggio-errore"><IconaAllarme dimensione={18} /> {errore}</p>}
      {!errore && campi === null && (
        <div className="campi-griglia">
          {[1, 2, 3].map((n) => <div key={n} className="scheletro" style={{ height: 170 }} />)}
        </div>
      )}

      {!errore && campi !== null && (
        <>
          {avviso && <p className="messaggio-errore"><IconaAllarme dimensione={18} /> {avviso}</p>}

          <div className="campi-griglia">
            {/* Prima scheda: crea un nuovo campo */}
            <form className="campo-scheda campo-nuovo" onSubmit={crea}>
              <span className="campo-nuovo-icona"><IconaPiu dimensione={22} /></span>
              <label htmlFor="nuovo-campo">Nuovo campo</label>
              <input id="nuovo-campo" value={nuovoNome} onChange={(e) => setNuovoNome(e.target.value)}
                     placeholder="Nome del campo" required maxLength={50} />
              {/* type="button": dentro un form un bottone senza type farebbe "submit" (creerebbe il campo) */}
              <button type="button" className="piccolo" onClick={apriDisegnoNuovo} disabled={disegnoNuovo}>
                <IconaMappa dimensione={15} />
                {nuoviPunti.length === 0 ? 'Disegna perimetro (facoltativo)' : `Perimetro: ${nuoviPunti.length} angoli`}
              </button>
              <button type="submit" disabled={inInvio}>Crea campo</button>
            </form>

            {/* Mappa del campo nuovo: occupa tutta la riga, subito sotto la scheda "Nuovo campo" */}
            {disegnoNuovo && (
              <section className="pannello campo-disegno">
                <div className="pannello-testa">
                  <div>
                    <h2><span className="icona-tondo azzurro"><IconaMappa dimensione={18} /></span>Perimetro del nuovo campo</h2>
                    <p>Clicca sulla mappa gli angoli del campo, uno dopo l'altro. Si salva insieme al campo.</p>
                  </div>
                  <button type="button" className="bottone-fantasma piccolo" onClick={() => setDisegnoNuovo(false)}>
                    <IconaChiudi dimensione={15} /> Chiudi
                  </button>
                </div>
                <DisegnoPerimetro punti={nuoviPunti} alCambio={setNuoviPunti} />
              </section>
            )}

            {campi.map((campo) => (
              <Fragment key={campo.idCampo}>
                <article className={`campo-scheda ${campo.idCampo === idPerimetro ? 'in-disegno' : ''}`}>
                  {/* Copertina: la forma del perimetro se c'è, altrimenti filari stilizzati */}
                  <div className={`campo-copertina copertina-${campo.idCampo % 4} ${campo.perimetro ? 'con-forma' : ''}`} aria-hidden="true">
                    {campo.perimetro && <FormaCampo perimetro={campo.perimetro} />}
                    <span className="campo-copertina-icona"><IconaCampi dimensione={22} /></span>
                  </div>

                  {campo.idCampo === idInModifica ? (
                    <form className="campo-rinomina" onSubmit={salvaRinomina}>
                      <input aria-label="Nuovo nome del campo" value={nomeInModifica}
                             onChange={(e) => setNomeInModifica(e.target.value)} required maxLength={50} autoFocus />
                      <div className="campo-azioni">
                        <button type="submit" className="piccolo" disabled={inInvio}>Salva</button>
                        <button type="button" className="piccolo" onClick={() => setIdInModifica(null)} disabled={inInvio}>Annulla</button>
                      </div>
                    </form>
                  ) : (
                    <>
                      <div className="campo-corpo">
                        <h3>{campo.nomeCampo}</h3>
                        <span className="campo-stazioni"><IconaStazione dimensione={14} /> {testoStazioni(campo.numeroStazioni)}</span>
                        <span className={`campo-perimetro ${campo.perimetro ? 'si' : ''}`}>
                          <IconaMappa dimensione={14} /> {campo.perimetro ? `Perimetro: ${campo.perimetro.length} angoli` : 'Perimetro non disegnato'}
                        </span>
                      </div>
                      <div className="campo-azioni">
                        <button type="button" className="piccolo" onClick={() => iniziaRinomina(campo)} disabled={inInvio}>
                          <IconaMatita dimensione={15} /> Rinomina
                        </button>
                        <button type="button" className="piccolo" onClick={() => iniziaPerimetro(campo)} disabled={inInvio}>
                          <IconaMappa dimensione={15} /> {campo.perimetro ? 'Perimetro' : 'Disegna'}
                        </button>
                        {/* Spento se il campo ha stazioni: il backend risponderebbe comunque 409 */}
                        <button type="button" className="piccolo bottone-pericolo" onClick={() => elimina(campo)}
                                disabled={inInvio || campo.numeroStazioni > 0}
                                title={campo.numeroStazioni > 0 ? 'Sposta prima le stazioni in un altro campo' : 'Elimina il campo'}>
                          <IconaCestino dimensione={15} />
                        </button>
                      </div>
                    </>
                  )}
                </article>

                {/* Mappa del perimetro: tutta la riga, subito sotto la scheda del campo scelto */}
                {campo.idCampo === idPerimetro && (
                  <section className="pannello campo-disegno">
                    <div className="pannello-testa">
                      <div>
                        <h2><span className="icona-tondo azzurro"><IconaMappa dimensione={18} /></span>Perimetro di «{campo.nomeCampo}»</h2>
                        <p>Clicca sulla mappa gli angoli del campo. Servono almeno 3 angoli.</p>
                      </div>
                    </div>
                    <DisegnoPerimetro punti={puntiInModifica} alCambio={setPuntiInModifica} />
                    <div className="campo-disegno-azioni">
                      {/* Spento con meno di 3 angoli: il backend risponderebbe 400 */}
                      <button type="submit" onClick={salvaDisegno} disabled={inInvio || puntiInModifica.length < 3}>
                        Salva perimetro
                      </button>
                      <button type="button" onClick={() => setIdPerimetro(null)} disabled={inInvio}>Annulla</button>
                    </div>
                  </section>
                )}
              </Fragment>
            ))}
          </div>

          <p className="campi-nota">Puoi eliminare solo i campi senza stazioni.</p>
        </>
      )}
    </>
  )
}

export default Campi
