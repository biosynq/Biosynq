// Il dettaglio di una stazione (tipo /stazione/2), una specie di "cartella clinica" del punto di misura.
// I dati arrivano dal backend con GET /api/v1/stazioni/{id} (vedi DettaglioStazioneDto)
// In alto chi è e come sta; a sinistra parametri, storico, nutrienti e colture;
// a destra consigli dell'AI e scheda tecnica (sensori, segnale, posizione).
import { useEffect, useState } from 'react'
import { useParams, useNavigate, Link } from 'react-router'
import { caricaDettaglio } from '../api.js'
import { etichette, valore, testoOffline, orarioItaliano, tempoFa, statoDi } from '../logica/testi.js'
import { sogliaComune } from '../logica/soglie.js'
import Tachimetro from '../components/Tachimetro.jsx'
import GraficoStorico from '../components/GraficoStorico.jsx'
import ConsigliAi from '../components/ConsigliAi.jsx'
import MisuraOra from '../components/MisuraOra.jsx'
import StatoConnessione from '../components/StatoConnessione.jsx'
import {
  IconaIndietro, IconaStazione, IconaMatita, IconaGoccia, IconaTermometro, IconaPh, IconaPioggia,
  IconaVento, IconaFulmine, IconaAllarme, IconaOffline, IconaFoglia, IconaPosizione, IconaOrologio,
  IconaSegnale, IconaCampi, IconaOk,
} from '../components/Icone.jsx'
import './Stazione.css'

// la qualità del segnale Wi-Fi a partire dai dBm. Sono numeri negativi e più sono vicini a 0 più il segnale è buono
// (-50 ottimo, -85 debole). I return sono in ordine, vale il primo che corrisponde
function qualitaSegnale(rssi) {
  if (rssi === null || rssi === undefined) return null
  if (rssi >= -60) return 'Ottimo'
  if (rssi >= -70) return 'Buono'
  if (rssi >= -80) return 'Discreto'
  return 'Debole'
}

// la prop utente è il profilo che arriva da App, ci serve solo per passare il piano ai grafici
function Stazione({ utente }) {
  // useParams legge le parti che cambiano nell'indirizzo, per /stazione/2 dà { id: '2' }
  const { id } = useParams()
  // il JSON che arriva, { carta, colture }. null finché non arriva
  const [dettaglio, setDettaglio] = useState(null)
  // true se il backend ha risposto 404 (stazione inesistente o di un altro utente)
  const [nonTrovata, setNonTrovata] = useState(false)
  const [errore, setErrore] = useState('')
  const vaiA = useNavigate()

  // tra le dipendenze c'è anche id, così passando da /stazione/2 a /stazione/3 la richiesta riparte
  useEffect(() => {
    async function carica() {
      try {
        setDettaglio(await caricaDettaglio(id))
      } catch (e) {
        if (e.stato === 401) vaiA('/login')
        // 404 se non esiste o non è tua, 400 se l'id non è un numero (tipo /stazione/abc). Per l'utente è uguale
        else if (e.stato === 404 || e.stato === 400) setNonTrovata(true)
        else setErrore(e.message)
      }
    }
    carica()
  }, [id, vaiA])

  // dei return anticipati, uno per ogni situazione: non trovata, errore, caricamento
  if (nonTrovata) {
    return (
      <div className="pannello vuoto">
        <span className="icona-grande"><IconaStazione dimensione={32} /></span>
        <h3>Stazione non trovata</h3>
        <p>La stazione non esiste oppure appartiene a un altro account.</p>
        <button onClick={() => vaiA('/')}>Torna alla panoramica</button>
      </div>
    )
  }

  if (errore) {
    return (
      <>
        <div className="briciole"><Link to="/"><IconaIndietro dimensione={16} /> Panoramica</Link></div>
        <p className="messaggio-errore"><IconaAllarme dimensione={18} /> {errore}</p>
      </>
    )
  }

  if (dettaglio === null) {
    return (
      <div className="caricamento-pagina">
        <div className="scheletro" style={{ height: 150 }} />
        <div className="stazione-griglia">
          <div className="scheletro" style={{ height: 520 }} />
          <div className="scheletro" style={{ height: 420 }} />
        </div>
      </div>
    )
  }

  // da qui in poi i dati ci sono. Queste variabili servono solo a scrivere meno nel JSX
  const carta = dettaglio.carta
  // null se la stazione non ha ancora mandato misure
  const misura = carta.ultimaMisura
  const stato = statoDi(carta)
  const colture = dettaglio.colture

  // i 3 parametri col tachimetro, sono gli unici che hanno un minimo e un massimo nelle colture.
  // sogliaComune dà la zona che va bene per tutte le colture della stazione (la stessa dei grafici)
  const tachimetri = misura === null ? [] : [
    { nome: 'Umidità suolo', valore: misura.umiditaSuolo, unita: '%', Icona: IconaGoccia,
      soglia: sogliaComune(colture, (c) => [c.umidSuoloMin, c.umidSuoloMax]) },
    { nome: 'Temperatura aria', valore: misura.temperaturaAria, unita: ' °C', Icona: IconaTermometro,
      soglia: sogliaComune(colture, (c) => [c.tempAriaMin, c.tempAriaMax]) },
    { nome: 'pH suolo', valore: misura.phSuolo, unita: '', Icona: IconaPh,
      soglia: sogliaComune(colture, (c) => [c.phMin, c.phMax]) },
  ]

  // Gli altri parametri (senza soglia): piastrelle semplici
  const altri = misura === null ? [] : [
    { nome: 'Temperatura suolo', testo: valore(misura.temperaturaSuolo, ' °C'), Icona: IconaTermometro },
    { nome: 'Umidità aria', testo: valore(misura.umiditaAria, '%'), Icona: IconaVento },
    { nome: 'Conducibilità (EC)', testo: valore(misura.ecSuolo, ' µS/cm'), Icona: IconaFulmine },
    { nome: 'Pioggia 24 h', testo: `${carta.pioggia24hMm} mm`, Icona: IconaPioggia,
      nota: carta.staPiovendo ? 'Sta piovendo' : null },
  ]

  // i nutrienti sono valori indicativi, la sonda li stima dalla conducibilità e non li misura davvero.
  // nelle barre orizzontali la più lunga è quella del valore più alto, le altre in proporzione
  const nutrienti = misura === null ? [] : [
    { nome: 'Azoto', sigla: 'N', v: misura.azoto, classe: 'n' },
    { nome: 'Fosforo', sigla: 'P', v: misura.fosforo, classe: 'p' },
    { nome: 'Potassio', sigla: 'K', v: misura.potassio, classe: 'k' },
  ]
  // il × 1.15 lascia un po' di spazio in fondo alla barra più lunga, l'1 all'inizio evita di dividere per zero
  const scalaNutrienti = Math.max(1, ...nutrienti.map((n) => n.v ?? 0)) * 1.15

  // gli avvisi sotto l'intestazione: offline, il motivo del colore, i sensori guasti (FE-10).
  // usiamo === false e non !misura.dhtOk perché se l'informazione manca (null) non vogliamo dire "guasto"
  const avvisi = []
  if (carta.offline) avvisi.push({ tono: 'grigio', Icona: IconaOffline, testo: testoOffline(carta.ultimoContatto) })
  else if (carta.causaStato) avvisi.push({ tono: stato === 'rosso' ? 'rosso' : 'giallo', Icona: IconaAllarme, testo: carta.causaStato })
  if (misura && misura.dhtOk === false) avvisi.push({ tono: 'giallo', Icona: IconaAllarme, testo: "Sensore dell'aria non disponibile" })
  if (misura && misura.npkOk === false) avvisi.push({ tono: 'giallo', Icona: IconaAllarme, testo: 'Sonda del suolo non disponibile' })

  const segnale = misura ? qualitaSegnale(misura.rssi) : null

  return (
    <>
      <div className="briciole">
        <Link to="/"><IconaIndietro dimensione={16} /> Panoramica</Link>
        <span>/</span>
        <span>{carta.nome}</span>
      </div>

      {/* ===== INTESTAZIONE ===== */}
      <section className={`stazione-testa testa-${stato}`}>
        <div className="stazione-identita">
          <span className="stazione-avatar"><IconaStazione dimensione={28} /></span>
          <div>
            <div className="stazione-nome">
              <h1>{carta.nome}</h1>
              <span className={`badge badge-${stato}`}>{etichette[stato]}</span>
              {/* è collegata adesso? se i dati sono vecchi di ore l'etichetta qui sopra dice già "offline" */}
              {!carta.offline && <StatoConnessione idStazione={id} />}
            </div>
            <div className="stazione-meta">
              {carta.nomeCampo && <span><IconaCampi dimensione={15} /> {carta.nomeCampo}</span>}
              {carta.colture.length > 0 && <span><IconaFoglia dimensione={15} /> {carta.colture.join(', ')}</span>}
              <span>
                <IconaOrologio dimensione={15} />
                {misura ? `Aggiornata ${tempoFa(misura.dataRicezione)} · ${orarioItaliano(misura.dataRicezione)}` : 'Nessuna misura'}
              </span>
            </div>
          </div>
        </div>
        <div className="pagina-azioni">
          {/* con alArrivo={setDettaglio}, quando arriva la misura nuova la pagina fa vedere i valori aggiornati */}
          <MisuraOra idStazione={id} offline={carta.offline}
                     ultimaRicezione={misura?.dataRicezione} alArrivo={setDettaglio} />
          <button type="button" onClick={() => vaiA(`/stazione/${id}/modifica`)}>
            <IconaMatita dimensione={17} /> Modifica
          </button>
        </div>
      </section>

      {avvisi.length > 0 && (
        <div className="stazione-avvisi">
          {avvisi.map((a) => (
            <div key={a.testo} className={`avviso avviso-${a.tono}`}><a.Icona dimensione={18} />{a.testo}</div>
          ))}
        </div>
      )}

      <div className="stazione-griglia">
        {/* ===== COLONNA PRINCIPALE ===== */}
        <div className="stazione-colonna">
          {misura === null ? (
            <div className="pannello vuoto">
              <span className="icona-grande"><IconaOrologio dimensione={32} /></span>
              <h3>In attesa dei primi dati</h3>
              <p>Questa stazione non ha ancora inviato misure. Di solito arrivano entro un'ora dall'attivazione.</p>
            </div>
          ) : (
            <section className="pannello">
              <div className="pannello-testa">
                <div>
                  <h2><span className="icona-tondo"><IconaGoccia dimensione={18} /></span>Parametri chiave</h2>
                  <p>Confronto con le soglie ideali comuni a tutte le colture</p>
                </div>
              </div>
              <div className="stazione-tachimetri">
                {/* {...t} passa in un colpo nome, valore, unita, soglia e Icona. spento è true se la stazione è offline, e allora è tutto grigio */}
                {tachimetri.map((t) => (
                  <Tachimetro key={t.nome} {...t} spento={carta.offline} />
                ))}
              </div>

              <div className="stazione-altri">
                {altri.map(({ nome, testo, Icona, nota }) => (
                  <div key={nome} className="piastrella">
                    <span className="piastrella-icona"><Icona dimensione={18} /></span>
                    <div>
                      <span>{nome}</span>
                      <strong>{testo}</strong>
                      {nota && <em>{nota}</em>}
                    </div>
                  </div>
                ))}
              </div>
            </section>
          )}

          {/* il grafico le misure se le chiede da solo. Le colture gli servono per la zona ideale,
              giorniStorico per bloccare i periodi che il piano non ha, ultimaRicezione per aggiornarsi dopo "Misura ora".
              con ?. se utente o piano non ci sono viene undefined invece di dare errore */}
          <GraficoStorico
            idStazione={id}
            nomeStazione={carta.nome}
            colture={colture}
            giorniStorico={utente?.piano?.giorniStorico}
            ultimaRicezione={misura?.dataRicezione}
          />

          <div className="stazione-coppia">
            {misura !== null && (
              <section className="pannello">
                <div className="pannello-testa">
                  <div>
                    <h2><span className="icona-tondo"><IconaFoglia dimensione={18} /></span>Nutrienti</h2>
                    <p>Valori indicativi stimati dalla sonda</p>
                  </div>
                </div>
                <ul className="nutrienti">
                  {nutrienti.map((n) => (
                    <li key={n.sigla}>
                      <span className={`nutriente-sigla ${n.classe}`}>{n.sigla}</span>
                      <div className="nutriente-corpo">
                        <div className="nutriente-riga">
                          <span>{n.nome}</span>
                          <strong>{valore(n.v, ' mg/kg')}</strong>
                        </div>
                        <span className="nutriente-barra">
                          <span className={n.classe} style={{ width: `${((n.v ?? 0) / scalaNutrienti) * 100}%` }} />
                        </span>
                      </div>
                    </li>
                  ))}
                </ul>
              </section>
            )}

            <section className="pannello">
              <div className="pannello-testa">
                <div>
                  <h2><span className="icona-tondo"><IconaCampi dimensione={18} /></span>Colture</h2>
                  <p>Stato di ogni coltura rispetto alle sue soglie</p>
                </div>
              </div>
              <ul className="colture">
                {colture.map((c) => {
                  // ogni coltura ha il suo stato, che il backend calcola sull'ultima misura
                  const s = c.stato.toLowerCase()
                  return (
                    <li key={c.coltura.idColtura} className={`coltura coltura-${s}`}>
                      <div className="coltura-testa">
                        <strong>{c.coltura.nomeColtura}</strong>
                        <span className={`badge badge-${s}`}>{etichette[s]}</span>
                      </div>
                      {c.causa && <p className="coltura-causa">{c.causa}</p>}
                      <div className="coltura-soglie">
                        <span><IconaGoccia dimensione={13} /> {c.coltura.umidSuoloMin}–{c.coltura.umidSuoloMax}%</span>
                        <span><IconaPh dimensione={13} /> {c.coltura.phMin}–{c.coltura.phMax}</span>
                        <span><IconaTermometro dimensione={13} /> {c.coltura.tempAriaMin}–{c.coltura.tempAriaMax} °C</span>
                      </div>
                    </li>
                  )
                })}
              </ul>
            </section>
          </div>
        </div>

        {/* ===== COLONNA LATERALE ===== */}
        <aside className="stazione-lato">
          {/* anche i consigli se li chiede da solo. Con la stazione offline il bottone per chiederne uno è spento */}
          <ConsigliAi idStazione={id} offline={carta.offline} />

          <section className="pannello scheda-tecnica">
            <div className="pannello-testa">
              <h2><span className="icona-tondo azzurro"><IconaSegnale dimensione={18} /></span>Scheda tecnica</h2>
            </div>
            <dl>
              <div><dt>ID stazione</dt><dd>#{carta.idStazione}</dd></div>
              {/* la versione del programma della stazione, la manda lei quando si registra (trattino se non si sa) */}
              <div><dt>Firmware</dt><dd>{dettaglio.firmwareVersion ? `v${dettaglio.firmwareVersion}` : '—'}</dd></div>
              <div><dt>Ultimo contatto</dt><dd>{carta.ultimoContatto ? orarioItaliano(carta.ultimoContatto) : '—'}</dd></div>
              <div>
                {/* tre casi: ancora nessuna misura (trattino, non lo sappiamo), guasto, funziona */}
                <dt>Sensore aria</dt>
                <dd>{misura === null ? '—' : misura.dhtOk === false
                  ? <span className="ko"><IconaAllarme dimensione={14} /> Guasto</span>
                  : <span className="ok"><IconaOk dimensione={14} /> Operativo</span>}</dd>
              </div>
              <div>
                <dt>Sonda suolo</dt>
                <dd>{misura === null ? '—' : misura.npkOk === false
                  ? <span className="ko"><IconaAllarme dimensione={14} /> Guasta</span>
                  : <span className="ok"><IconaOk dimensione={14} /> Operativa</span>}</dd>
              </div>
              {segnale && (
                <div>
                  <dt>Segnale Wi-Fi</dt>
                  <dd>{segnale} <span className="tenue">({misura.rssi} dBm)</span></dd>
                </div>
              )}
              <div>
                <dt>Posizione</dt>
                <dd>
                  {carta.latitudine != null
                    ? <Link to="/mappa"><IconaPosizione dimensione={14} /> {carta.latitudine.toFixed(4)}, {carta.longitudine.toFixed(4)}</Link>
                    : <Link to={`/stazione/${id}/modifica`}>Imposta posizione</Link>}
                </dd>
              </div>
            </dl>
          </section>
        </aside>
      </div>
    </>
  )
}

export default Stazione
