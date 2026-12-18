// Pagina dei campi (FE-7): l'utente vede i suoi campi, ne crea di nuovi, li rinomina e li elimina.
// Un campo è un appezzamento che contiene una o più stazioni (tabella campi).
// Serve PRIMA di "Aggiungi stazione": quando si attiva una stazione si sceglie in quale campo metterla.
import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router'
import { caricaCampi, creaCampo, rinominaCampo, eliminaCampo, salvaPerimetro } from '../api.js'
import DisegnoPerimetro from '../components/DisegnoPerimetro.jsx'
import './Campi.css'

// "1 stazione" ma "0 stazioni", "3 stazioni". Funzione normale (non un componente): restituisce testo.
function testoStazioni(numero) {
  return numero === 1 ? '1 stazione' : `${numero} stazioni`
}

function Campi() {
  // I campi ricevuti dal backend: null = non ancora arrivati, [] = nessun campo.
  const [campi, setCampi] = useState(null)
  // Errore del CARICAMENTO: senza elenco la pagina mostra solo il messaggio.
  const [errore, setErrore] = useState('')
  // Errore di un'AZIONE (crea, rinomina, elimina): l'elenco resta visibile e sopra compare l'avviso.
  const [avviso, setAvviso] = useState('')
  // Testo della casella "Nuovo campo".
  const [nuovoNome, setNuovoNome] = useState('')
  // Angoli disegnati sulla mappa del modulo "Nuovo campo": [] = nessuno (il perimetro è facoltativo).
  const [nuoviPunti, setNuoviPunti] = useState([])
  // Quale campo si sta rinominando (il suo id); null = nessuno. Uno alla volta.
  const [idInModifica, setIdInModifica] = useState(null)
  // Testo della casella di rinomina.
  const [nomeInModifica, setNomeInModifica] = useState('')
  // Di quale campo si sta disegnando il perimetro (il suo id); null = nessuno. Come la rinomina: uno alla volta.
  const [idPerimetro, setIdPerimetro] = useState(null)
  // Gli angoli sulla mappa di quel campo, mentre li si modifica (non ancora salvati).
  const [puntiInModifica, setPuntiInModifica] = useState([])
  // true mentre aspettiamo il backend: tutti i bottoni spenti (niente doppi clic).
  const [inInvio, setInInvio] = useState(false)

  const vaiA = useNavigate()

  // Come nella Home: chiediamo i campi una volta sola, quando la pagina compare.
  useEffect(() => {
    async function carica() {
      try {
        setCampi(await caricaCampi())
      } catch (e) {
        if (e.stato === 401) {
          vaiA('/login')
        } else {
          setErrore(e.message)
        }
      }
    }
    carica()
  }, [vaiA])

  // Pezzo in comune alle 3 azioni: dal codice dell'errore alla frase per l'utente.
  // Il 409 vuol dire cose diverse a seconda dell'azione, per questo la frase la passa chi chiama.
  // (Il backend non manda il suo messaggio nel JSON, vedi prove del 3/12: scegliamo noi la frase.)
  function gestisciErrore(e, frase409) {
    if (e.stato === 401) {
      vaiA('/login')
    } else if (e.stato === 409) {
      setAvviso(frase409)
    } else if (e.stato === 403) {
      // 403 arriva solo dalla CREAZIONE: il piano non permette altri campi (Free = 1 campo)
      // (con il Pro i campi sono illimitati: in pratica succede solo con il Free)
      setAvviso('Il piano Free include un solo campo. Passa al piano Pro per crearne quanti vuoi.')
    } else if (e.stato === 400) {
      setAvviso('Scrivi un nome (al massimo 50 caratteri)')   // es. solo spazi: @NotBlank nel backend
    } else if (e.stato === 404) {
      setAvviso('Campo non trovato: ricarica la pagina')       // es. eliminato da un'altra finestra
    } else {
      setAvviso(e.message)                                      // es. "Server non raggiungibile"
    }
  }

  // ----- CREA -----
  async function crea(evento) {
    evento.preventDefault()   // il modulo non deve ricaricare la pagina (come nel Login)
    setAvviso('')

    // 1 o 2 angoli = disegno lasciato a metà: meglio fermarsi che creare il campo senza perimetro.
    // (0 angoli va bene: il perimetro è facoltativo.)
    if (nuoviPunti.length > 0 && nuoviPunti.length < 3) {
      setAvviso('Per il perimetro servono almeno 3 angoli (oppure toglili con "Annulla ultimo punto")')
      return
    }

    setInInvio(true)
    try {
      // Richiesta 1: crea il campo col solo nome. Il backend risponde con il campo nuovo, che ha il suo id.
      let campo = await creaCampo(nuovoNome)

      // Richiesta 2 (solo se c'è un disegno): salva il perimetro su quel campo, usando l'id appena ricevuto.
      // Ha un try/catch tutto suo: se fallisce, il campo ESISTE già (la richiesta 1 è andata),
      // quindi non va trattato come "campo non creato": lo mostriamo comunque e avvisiamo.
      if (nuoviPunti.length >= 3) {
        try {
          campo = await salvaPerimetro(campo.idCampo, nuoviPunti)   // stesso campo, ora col perimetro
        } catch {
          setAvviso('Campo creato, ma il perimetro non è stato salvato: potrai disegnarlo di nuovo più tardi')
        }
      }

      // Lo aggiungiamo in fondo all'elenco senza richiedere tutto. Ricaricando la pagina torna in ordine alfabetico.
      setCampi([...campi, campo])
      setNuovoNome('')        // svuota la casella
      setNuoviPunti([])       // svuota la mappa
    } catch (e) {
      gestisciErrore(e, 'Hai già un campo con questo nome')
    } finally {
      setInInvio(false)
    }
  }

  // ----- RINOMINA (in 3 momenti: apri, salva, annulla) -----

  // Clic su "Rinomina": quella riga diventa una casella, già riempita con il nome attuale.
  function iniziaRinomina(campo) {
    setAvviso('')
    setIdPerimetro(null)      // se era aperta una mappa, la chiude: una modifica alla volta
    setIdInModifica(campo.idCampo)
    setNomeInModifica(campo.nomeCampo)
  }

  // Clic su "Annulla": nessuna riga in modifica, niente parte verso il backend.
  function annullaRinomina() {
    setIdInModifica(null)
  }

  async function salvaRinomina(evento) {
    evento.preventDefault()
    setAvviso('')
    setInInvio(true)
    try {
      const aggiornato = await rinominaCampo(idInModifica, nomeInModifica)
      // .map() rifà l'elenco uguale, ma al posto del campo rinominato mette quello aggiornato.
      setCampi(campi.map((c) => (c.idCampo === aggiornato.idCampo ? aggiornato : c)))
      setIdInModifica(null)   // la riga torna normale
    } catch (e) {
      gestisciErrore(e, 'Hai già un altro campo con questo nome')
    } finally {
      setInInvio(false)
    }
  }

  // ----- PERIMETRO DI UN CAMPO ESISTENTE (stessi 3 momenti della rinomina) -----

  // Clic su "Disegna/Modifica perimetro": sotto la riga si apre la mappa con il perimetro attuale.
  // ?? = "se a sinistra c'è null, usa la destra": campo senza perimetro → mappa vuota.
  function iniziaPerimetro(campo) {
    setAvviso('')
    setIdInModifica(null)     // se era aperta una rinomina, la chiude
    setIdPerimetro(campo.idCampo)
    setPuntiInModifica(campo.perimetro ?? [])
  }

  // Clic su "Annulla": la mappa si chiude e il perimetro salvato resta quello di prima.
  function annullaPerimetro() {
    setIdPerimetro(null)
  }

  async function salvaDisegno() {
    setAvviso('')
    setInInvio(true)
    try {
      const aggiornato = await salvaPerimetro(idPerimetro, puntiInModifica)
      // Stesso trucco della rinomina: nell'elenco sostituiamo solo il campo aggiornato.
      setCampi(campi.map((c) => (c.idCampo === aggiornato.idCampo ? aggiornato : c)))
      setIdPerimetro(null)    // la mappa si chiude
    } catch (e) {
      gestisciErrore(e, 'Perimetro non salvato')
    } finally {
      setInInvio(false)
    }
  }

  // ----- ELIMINA -----
  async function elimina(campo) {
    const conferma = window.confirm(`Vuoi davvero eliminare il campo "${campo.nomeCampo}"?`)
    if (!conferma) {
      return
    }
    setAvviso('')
    setInInvio(true)
    try {
      await eliminaCampo(campo.idCampo)   // 204: nessun dato indietro
      // .filter() tiene solo i campi con un id DIVERSO da quello eliminato.
      setCampi(campi.filter((c) => c.idCampo !== campo.idCampo))
    } catch (e) {
      gestisciErrore(e, 'Il campo contiene ancora delle stazioni: spostale prima in un altro campo')
    } finally {
      setInInvio(false)
    }
  }

  // ----- DISEGNO -----

  if (errore) {
    return (
      <section>
        <h2>I miei campi</h2>
        <p className="messaggio-errore">{errore}</p>
      </section>
    )
  }

  if (campi === null) {
    return (
      <section>
        <h2>I miei campi</h2>
        <p>Caricamento…</p>
      </section>
    )
  }

  return (
    <section className="campi">
      <h2>I miei campi</h2>
      <p>Un campo raccoglie una o più stazioni (per esempio "Uliveto nord").</p>

      {/* Modulo per creare: Invio o clic su "Crea" → onSubmit → crea() */}
      <form className="campi-nuovo" onSubmit={crea}>
        <label htmlFor="nuovo-campo">Nuovo campo</label>
        {/* required e maxLength = stessi controlli del backend (NomeCampoDto), fatti prima dal browser */}
        <input
          id="nuovo-campo"
          value={nuovoNome}
          onChange={(e) => setNuovoNome(e.target.value)}
          placeholder="Nome del campo"
          required
          maxLength={50}
        />
        {/* La mappa occupa tutta la riga (vedi .campi-mappa nel CSS), sotto la casella del nome. */}
        <div className="campi-mappa">
          <p className="campi-nota">
            Facoltativo: clicca sulla mappa gli angoli del campo per disegnarne il perimetro.
          </p>
          <DisegnoPerimetro punti={nuoviPunti} alCambio={setNuoviPunti} />
        </div>
        <button type="submit" disabled={inInvio}>Crea</button>
      </form>

      {avviso && <p className="messaggio-errore">{avviso}</p>}

      {campi.length === 0 ? (
        <p>Non hai ancora campi.</p>
      ) : (
        <ul className="campi-elenco">
          {campi.map((campo) => (
            <li key={campo.idCampo} className="campi-riga">
              {/* Ogni riga ha due "facce": in modifica (casella + Salva/Annulla) oppure normale. */}
              {campo.idCampo === idInModifica ? (
                <form className="campi-rinomina" onSubmit={salvaRinomina}>
                  {/* aria-label = etichetta letta dai lettori di schermo, al posto di un <label> visibile */}
                  <input
                    aria-label="Nuovo nome del campo"
                    value={nomeInModifica}
                    onChange={(e) => setNomeInModifica(e.target.value)}
                    required
                    maxLength={50}
                    autoFocus
                  />
                  <button type="submit" disabled={inInvio}>Salva</button>
                  <button type="button" onClick={annullaRinomina} disabled={inInvio}>Annulla</button>
                </form>
              ) : (
                <>
                  <span className="campi-nome">{campo.nomeCampo}</span>
                  <span className="campi-stazioni">{testoStazioni(campo.numeroStazioni)}</span>
                  <button type="button" onClick={() => iniziaRinomina(campo)} disabled={inInvio}>
                    Rinomina
                  </button>
                  {/* Spento se il campo ha stazioni: il backend risponderebbe comunque 409. */}
                  <button
                    type="button"
                    onClick={() => elimina(campo)}
                    disabled={inInvio || campo.numeroStazioni > 0}
                  >
                    Elimina
                  </button>
                  {/* Il testo dipende da cosa c'è già: perimetro null → "Disegna", altrimenti "Modifica". */}
                  <button type="button" onClick={() => iniziaPerimetro(campo)} disabled={inInvio}>
                    {campo.perimetro ? 'Modifica perimetro' : 'Disegna perimetro'}
                  </button>

                  {/* Mappa aperta solo sotto il campo scelto. campi-mappa = tutta la larghezza → va a capo. */}
                  {campo.idCampo === idPerimetro && (
                    <div className="campi-mappa">
                      <DisegnoPerimetro punti={puntiInModifica} alCambio={setPuntiInModifica} />
                      <div className="campi-mappa-bottoni">
                        {/* Spento con meno di 3 angoli: il backend risponderebbe 400. */}
                        <button
                          type="button"
                          onClick={salvaDisegno}
                          disabled={inInvio || puntiInModifica.length < 3}
                        >
                          Salva perimetro
                        </button>
                        <button type="button" onClick={annullaPerimetro} disabled={inInvio}>
                          Annulla
                        </button>
                      </div>
                    </div>
                  )}
                </>
              )}
            </li>
          ))}
        </ul>
      )}

      <p className="campi-nota">Puoi eliminare solo i campi senza stazioni.</p>
    </section>
  )
}

export default Campi
