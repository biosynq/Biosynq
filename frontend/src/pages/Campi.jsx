// I miei campi (FE-7): l'utente vede i suoi campi come schede, ne crea di nuovi, li rinomina, li elimina
// e ne disegna il perimetro sulla mappa (PUT /api/v1/campi/{id}/perimetro).
// Un campo è un pezzo di terra con dentro una o più stazioni. Serve prima di "Aggiungi stazione",
// perché quando si attiva una stazione si sceglie in quale campo metterla
import { Fragment, useEffect, useState } from 'react'
import { Link, useNavigate } from 'react-router'
import { caricaCampi, creaCampo, rinominaCampo, eliminaCampo, salvaPerimetro } from '../api.js'
import DisegnoPerimetro from '../components/DisegnoPerimetro.jsx'
import { IconaCampi, IconaPiu, IconaMatita, IconaCestino, IconaStazione, IconaAllarme, IconaMappa, IconaChiudi } from '../components/Icone.jsx'
import './Campi.css'

// "1 stazione" ma "0 stazioni", "3 stazioni". È una funzione normale e non un componente, restituisce un testo
function testoStazioni(numero) {
  return numero === 1 ? '1 stazione' : `${numero} stazioni`
}

// Disegnino del perimetro nella copertina della scheda: gli angoli (lat/lng) vengono
// rimpiccioliti dentro un riquadro 100×60, così si riconosce la forma del campo.
function FormaCampo({ perimetro }) {
  const lat = perimetro.map((p) => p.lat)
  const lng = perimetro.map((p) => p.lng)
  // i bordi del campo: il punto più a sud, più a nord, più a ovest e più a est.
  // Math.min(...lat) spacchetta l'elenco e prende il numero più piccolo
  const minLat = Math.min(...lat), maxLat = Math.max(...lat)
  const minLng = Math.min(...lng), maxLng = Math.max(...lng)
  // la stessa scala sui due assi, sennò un campo lungo e stretto diventerebbe quadrato.
  // 84 e 48 sono lo spazio che si può usare nel riquadro lasciando un margine, || 1 evita di dividere per zero
  const scala = Math.min(84 / (maxLng - minLng || 1), 48 / (maxLat - minLat || 1))
  const larg = (maxLng - minLng) * scala
  const alt = (maxLat - minLat) * scala
  const punti = perimetro
    .map((p) => {
      // 50 e 30 sono il centro del riquadro, così la forma finisce in mezzo
      const x = 50 - larg / 2 + (p.lng - minLng) * scala
      const y = 30 + alt / 2 - (p.lat - minLat) * scala   // la latitudine cresce verso l'alto, la y verso il basso
      // SVG vuole i punti scritti come testo, tipo "12.5,30.0 40.1,22.3 ..."
      return `${x.toFixed(1)},${y.toFixed(1)}`
    })
    .join(' ')
  return (
    <svg className="campo-forma" viewBox="0 0 100 60" aria-hidden="true">
      <polygon points={punti} />
    </svg>
  )
}

// il messaggio del limite del piano, lo confrontiamo con l'avviso per far vedere accanto il link ai piani
const FRASE_LIMITE_CAMPI = 'Il piano Free include un solo campo. Passa al piano Pro per crearne quanti vuoi.'

function Campi() {
  // i campi che arrivano dal backend: null se non sono ancora arrivati, [] se non ce ne sono
  const [campi, setCampi] = useState(null)
  // errore nel caricare: senza elenco la pagina fa vedere solo il messaggio
  const [errore, setErrore] = useState('')
  // errore in un'azione (crea, rinomina, elimina): l'elenco resta e sopra compare l'avviso
  const [avviso, setAvviso] = useState('')
  // il testo della casella "Nuovo campo"
  const [nuovoNome, setNuovoNome] = useState('')
  // Angoli del perimetro del campo NUOVO (facoltativo) e se la sua mappa è aperta
  const [nuoviPunti, setNuoviPunti] = useState([])
  const [disegnoNuovo, setDisegnoNuovo] = useState(false)
  // quale campo si sta rinominando (il suo id, null se nessuno) e il testo della casella
  const [idInModifica, setIdInModifica] = useState(null)
  const [nomeInModifica, setNomeInModifica] = useState('')
  // Campo ESISTENTE di cui si sta disegnando il perimetro (una mappa alla volta)
  const [idPerimetro, setIdPerimetro] = useState(null)
  const [puntiInModifica, setPuntiInModifica] = useState([])
  // true mentre aspettiamo il backend, così tutti i bottoni sono spenti e niente doppi clic
  const [inInvio, setInInvio] = useState(false)
  const vaiA = useNavigate()

  // chiediamo i campi una volta sola, quando la pagina compare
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

  // dal codice dell'errore alla frase per l'utente, la usano tutte le azioni.
  // il 409 vuol dire cose diverse a seconda dell'azione, per questo la sua frase la passa chi chiama.
  // il 403 arriva solo quando si crea: il piano non permette altri campi. 404 se è stato eliminato da un'altra finestra.
  // anche il 400 cambia: per nome e rinomina è il nome sbagliato, per il perimetro sono gli angoli.
  // il = '...' nei parametri è un valore di default: se chi chiama non passa frase400 si usa quella del nome
  function gestisciErrore(e, frase409, frase400 = 'Scrivi un nome (al massimo 50 caratteri)') {
    if (e.stato === 401) vaiA('/login')
    else if (e.stato === 409) setAvviso(frase409)
    else if (e.stato === 403) setAvviso(FRASE_LIMITE_CAMPI)
    else if (e.stato === 400) setAvviso(frase400)
    else if (e.stato === 404) setAvviso('Campo non trovato: ricarica la pagina')
    else setAvviso(e.message)
  }

  // Creare un campo
  async function crea(evento) {
    // preventDefault perché sennò il modulo ricaricherebbe la pagina (lo fa l'HTML di suo)
    evento.preventDefault()
    setAvviso('')

    // 1 o 2 angoli non fanno un perimetro: meglio dirlo subito che creare un campo a metà
    if (nuoviPunti.length > 0 && nuoviPunti.length < 3) {
      setAvviso('Per il perimetro servono almeno 3 angoli (oppure toglili con "Annulla ultimo punto")')
      return
    }

    setInInvio(true)
    try {
      // prima richiesta: crea il campo col nome e basta. Il backend risponde col campo nuovo, che ha il suo id.
      // let e non const perché se c'è un disegno qui sotto lo sostituiamo con la versione col perimetro
      let campo = await creaCampo(nuovoNome)

      // seconda richiesta, solo se c'è un disegno: salva il perimetro con l'id appena arrivato.
      // ha un try/catch suo perché se fallisce il campo esiste già, quindi lo facciamo vedere lo stesso e avvisiamo
      if (nuoviPunti.length >= 3) {
        try {
          campo = await salvaPerimetro(campo.idCampo, nuoviPunti)
        } catch {
          setAvviso('Campo creato, ma il perimetro non è stato salvato: potrai disegnarlo di nuovo più tardi')
        }
      }

      // un array nuovo coi campi di prima più quello appena creato, poi svuotiamo il modulo.
      // se non fosse un array nuovo React non si accorgerebbe che è cambiato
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

  // Rinominare: apri (con la casella già piena col nome di adesso), salva, annulla
  function iniziaRinomina(campo) {
    setAvviso('')
    setIdPerimetro(null)      // se era aperta una mappa la chiude, una modifica alla volta
    setIdInModifica(campo.idCampo)
    setNomeInModifica(campo.nomeCampo)
  }

  async function salvaRinomina(evento) {
    evento.preventDefault()
    setAvviso('')
    setInInvio(true)
    try {
      const aggiornato = await rinominaCampo(idInModifica, nomeInModifica)
      // map rifà l'elenco uguale, solo che al posto del campo rinominato mette quello aggiornato
      setCampi(campi.map((c) => (c.idCampo === aggiornato.idCampo ? aggiornato : c)))
      setIdInModifica(null)
    } catch (e) {
      gestisciErrore(e, 'Hai già un altro campo con questo nome')
    } finally {
      setInInvio(false)
    }
  }

  // Il perimetro di un campo che c'è già, funziona come la rinomina.
  // gli angoli si cambiano in puntiInModifica, che è una copia: "Annulla" la butta e il perimetro salvato resta com'era
  function iniziaPerimetro(campo) {
    setAvviso('')
    setIdInModifica(null)     // se era aperta una rinomina la chiude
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
      gestisciErrore(e, 'Perimetro non salvato', 'Perimetro non valido: servono da 3 a 100 angoli')
    } finally {
      setInInvio(false)
    }
  }

  // Eliminare un campo
  // window.confirm apre la finestrella del browser con OK e Annulla, e dà true solo con OK
  async function elimina(campo) {
    if (!window.confirm(`Vuoi davvero eliminare il campo "${campo.nomeCampo}"?`)) return
    setAvviso('')
    setInInvio(true)
    try {
      await eliminaCampo(campo.idCampo)
      // filter tiene solo i campi con un id diverso da quello eliminato
      setCampi(campi.filter((c) => c.idCampo !== campo.idCampo))
    } catch (e) {
      gestisciErrore(e, 'Il campo contiene ancora delle stazioni: spostale prima in un altro campo')
    } finally {
      setInInvio(false)
    }
  }

  // i numeri del riepilogo in alto. reduce somma le stazioni di tutti i campi partendo da 0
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
      {/* mentre carica, tre rettangoli grigi al posto delle schede */}
      {!errore && campi === null && (
        <div className="campi-griglia">
          {[1, 2, 3].map((n) => <div key={n} className="scheletro" style={{ height: 170 }} />)}
        </div>
      )}

      {!errore && campi !== null && (
        <>
          {avviso && (
            <p className="messaggio-errore">
              <IconaAllarme dimensione={18} /> {avviso}
              {avviso === FRASE_LIMITE_CAMPI && <>&nbsp;<Link to="/piani">Vedi i piani</Link></>}
            </p>
          )}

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

            {/* una scheda per campo, più la mappa se è quello in modifica: sono due elementi vicini e serve un contenitore.
                Fragment è un contenitore che nella pagina non crea niente, però può avere la key che vuole map */}
            {campi.map((campo) => (
              <Fragment key={campo.idCampo}>
                <article className={`campo-scheda ${campo.idCampo === idPerimetro ? 'in-disegno' : ''}`}>
                  {/* Copertina: la forma del perimetro se c'è, altrimenti filari stilizzati */}
                  <div className={`campo-copertina copertina-${campo.idCampo % 4} ${campo.perimetro ? 'con-forma' : ''}`} aria-hidden="true">
                    {campo.perimetro && <FormaCampo perimetro={campo.perimetro} />}
                    <span className="campo-copertina-icona"><IconaCampi dimensione={22} /></span>
                  </div>

                  {/* la scheda ha due facce: in modifica (casella con Salva e Annulla) oppure normale */}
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
