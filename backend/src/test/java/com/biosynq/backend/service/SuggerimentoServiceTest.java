package com.biosynq.backend.service;

import com.biosynq.backend.dto.RispostaAiDto;
import com.biosynq.backend.entity.Abbonamento;
import com.biosynq.backend.entity.Coltura;
import com.biosynq.backend.entity.Misura;
import com.biosynq.backend.entity.Piano;
import com.biosynq.backend.entity.Stazione;
import com.biosynq.backend.entity.StazioneColtura;
import com.biosynq.backend.entity.Suggerimento;
import com.biosynq.backend.entity.Utente;
import com.biosynq.backend.repository.AbbonamentoRepository;
import com.biosynq.backend.repository.ColturaRepository;
import com.biosynq.backend.repository.MisuraRepository;
import com.biosynq.backend.repository.PianoRepository;
import com.biosynq.backend.repository.StazioneColturaRepository;
import com.biosynq.backend.repository.StazioneRepository;
import com.biosynq.backend.repository.SuggerimentoRepository;
import com.biosynq.backend.repository.UtenteRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

// Suite di test completa per verificare tutti i requisiti e casi limite di SuggerimentoService:
// 1) Regola delle 3 letture consecutive (uguali, peggiorative, migliorative, verde)
// 2) Cooldown 24h e scavalcamento solo su peggioramento GIALLO -> ROSSO
// 3) Blocco backend per stazione Offline (409 Conflict)
// 4) Limite richieste AI letto dal Piano dell'utente (Free/Pro e fallback default 3)
// 5) Vincolo NPK nelle systemInstruction, allineamento urgenza e Fallback AI-4
@ExtendWith(MockitoExtension.class)
class SuggerimentoServiceTest {

    @Mock private SuggerimentoRepository suggerimentoRepository;
    @Mock private StazioneRepository stazioneRepository;
    @Mock private StazioneColturaRepository stazioneColturaRepository;
    @Mock private ColturaRepository colturaRepository;
    @Mock private MisuraRepository misuraRepository;
    @Mock private UtenteRepository utenteRepository;
    @Mock private AbbonamentoRepository abbonamentoRepository;
    @Mock private PianoRepository pianoRepository;
    @Mock private LlmClient llmClient;

    private StatoService statoService;
    private ObjectMapper objectMapper;
    private SuggerimentoService suggerimentoService;

    private Stazione stazione;
    private Coltura olivo;
    private Utente utente;

    @BeforeEach
    void setUp() {
        // Usiamo i veri StatoService e ObjectMapper per testare il calcolo reale dei colori e del JSON!
        statoService = new StatoService();
        objectMapper = new ObjectMapper();
        suggerimentoService = new SuggerimentoService(
                suggerimentoRepository,
                stazioneRepository,
                stazioneColturaRepository,
                colturaRepository,
                misuraRepository,
                utenteRepository,
                abbonamentoRepository,
                pianoRepository,
                statoService,
                llmClient,
                objectMapper
        );

        utente = new Utente();
        utente.setIdUtente(3L);
        utente.setEmail("mirko@biosynq.it");

        stazione = new Stazione();
        stazione.setIdStazione(10L);
        stazione.setIdUtente(3L);
        stazione.setNome("Stazione Test Olivo");
        stazione.setIntervalloMisurazioneMs(3600000); // 1 ora -> offline dopo 3 ore
        stazione.setUltimoContatto(OffsetDateTime.now().minusMinutes(10)); // Online!

        // Olivo: umidità ideale 15-35% (ampiezza 20 -> GIALLO tra 10-15% o 35-40%, ROSSO < 10% o > 40%)
        olivo = new Coltura();
        olivo.setIdColtura(1L);
        olivo.setNomeColtura("Olivo");
        olivo.setUmidSuoloMin(15.0);
        olivo.setUmidSuoloMax(35.0);
        olivo.setPhMin(6.0);
        olivo.setPhMax(8.0);
        olivo.setTempAriaMin(5.0);
        olivo.setTempAriaMax(35.0);
        olivo.setTempGelo(2.0);
    }

    private Misura creaMisuraConUmidita(double umiditaSuolo, int minutiFa) {
        Misura m = new Misura();
        m.setIdStazione(10L);
        m.setUmiditaSuolo(umiditaSuolo); // 25.0 = VERDE, 12.0 = GIALLO, 8.0 = ROSSO
        m.setPhSuolo(7.0);
        m.setTemperaturaAria(20.0);
        m.setTemperaturaSuolo(15.0);
        m.setAzoto(40);
        m.setFosforo(25);
        m.setPotassio(110);
        m.setDataRicezione(OffsetDateTime.now().minusMinutes(minutiFa));
        return m;
    }

    private void mockColturaOlivo() {
        when(stazioneColturaRepository.findByIdStazione(10L))
                .thenReturn(List.of(new StazioneColtura(10L, 1L)));
        when(colturaRepository.findAllById(List.of(1L)))
                .thenReturn(List.of(olivo));
    }

    // =====================================================================
    // TEST PUNTO 1: REGOLA DELLE 3 LETTURE CONSECUTIVE
    // =====================================================================

    @Test
    void analisiAutomatica_solo2LettureGialleDopoVerde_nonParte() {
        mockColturaOlivo();
        // M1 = VERDE (25%), M2 = GIALLO (12%), M3 = GIALLO (12%) -> siamo solo a 2 letture!
        Misura m1 = creaMisuraConUmidita(25.0, 120);
        Misura m2 = creaMisuraConUmidita(12.0, 60);
        Misura m3 = creaMisuraConUmidita(12.0, 0);

        when(misuraRepository.findTop2ByIdStazioneAndDataRicezioneBeforeOrderByDataRicezioneDesc(10L, m3.getDataRicezione()))
                .thenReturn(List.of(m2, m1)); // ordine DESC: prima M2 (penultima), poi M1 (terzultima)

        suggerimentoService.analisiAutomatica(stazione, m3);

        verifyNoInteractions(llmClient);
    }

    @Test
    void analisiAutomatica_3LettureGialleConsecutive_parte() {
        mockColturaOlivo();
        // M1 = GIALLO, M2 = GIALLO, M3 = GIALLO -> 3ª lettura consecutiva -> DEVE PARTIRE!
        Misura m1 = creaMisuraConUmidita(12.0, 120);
        Misura m2 = creaMisuraConUmidita(12.0, 60);
        Misura m3 = creaMisuraConUmidita(12.0, 0);

        when(misuraRepository.findTop2ByIdStazioneAndDataRicezioneBeforeOrderByDataRicezioneDesc(10L, m3.getDataRicezione()))
                .thenReturn(List.of(m2, m1));
        when(suggerimentoRepository.findFirstByIdStazioneAndTipoAnalisiOrderByDataCreazioneDesc(10L, "AUTOMATICA"))
                .thenReturn(Optional.empty());
        when(llmClient.generaConsiglio(anyString(), anyString()))
                .thenReturn(new RispostaAiDto("ATTENZIONE", "Titolo test", "Testo test"));
        when(suggerimentoRepository.save(any(Suggerimento.class))).thenAnswer(i -> i.getArgument(0));

        suggerimentoService.analisiAutomatica(stazione, m3);

        verify(llmClient, times(1)).generaConsiglio(anyString(), anyString());
        verify(suggerimentoRepository, times(1)).save(any(Suggerimento.class));
    }

    @Test
    void analisiAutomatica_peggioramentoGialloGialloRosso_parteSubitoAllaTerza() {
        mockColturaOlivo();
        // M1 = GIALLO (12%), M2 = GIALLO (12%), M3 = ROSSO (8%) -> il conto continua (1->2->3) -> DEVE PARTIRE!
        Misura m1 = creaMisuraConUmidita(12.0, 120);
        Misura m2 = creaMisuraConUmidita(12.0, 60);
        Misura m3 = creaMisuraConUmidita(8.0, 0);

        when(misuraRepository.findTop2ByIdStazioneAndDataRicezioneBeforeOrderByDataRicezioneDesc(10L, m3.getDataRicezione()))
                .thenReturn(List.of(m2, m1));
        when(suggerimentoRepository.findFirstByIdStazioneAndTipoAnalisiOrderByDataCreazioneDesc(10L, "AUTOMATICA"))
                .thenReturn(Optional.empty());
        // Anche se l'AI sbagliasse e rispondesse INFO, il service deve allineare a PERICOLO (perché stato = ROSSO)
        when(llmClient.generaConsiglio(anyString(), anyString()))
                .thenReturn(new RispostaAiDto("INFO", "Stress idrico grave", "Testo tecnico"));
        when(suggerimentoRepository.save(any(Suggerimento.class))).thenAnswer(i -> i.getArgument(0));

        suggerimentoService.analisiAutomatica(stazione, m3);

        ArgumentCaptor<Suggerimento> captor = ArgumentCaptor.forClass(Suggerimento.class);
        verify(suggerimentoRepository).save(captor.capture());
        assertEquals("PERICOLO", captor.getValue().getUrgenza());
    }

    @Test
    void analisiAutomatica_miglioramentoRossoGialloGiallo_contoRiparteDa1_nonParte() {
        mockColturaOlivo();
        // M1 = ROSSO (8%), M2 = GIALLO (12% -> migliora, conto riparte da 1!), M3 = GIALLO (12% -> conto a 2!)
        // NON deve partire perché su M3 siamo solo a 2 dopo il miglioramento!
        Misura m1 = creaMisuraConUmidita(8.0, 120);
        Misura m2 = creaMisuraConUmidita(12.0, 60);
        Misura m3 = creaMisuraConUmidita(12.0, 0);

        when(misuraRepository.findTop2ByIdStazioneAndDataRicezioneBeforeOrderByDataRicezioneDesc(10L, m3.getDataRicezione()))
                .thenReturn(List.of(m2, m1));

        suggerimentoService.analisiAutomatica(stazione, m3);

        verifyNoInteractions(llmClient);
    }

    @Test
    void analisiAutomatica_cooldownBloccaStessoStato_maLasciaPassarePeggioramentoGialloARosso() {
        mockColturaOlivo();
        Misura m1 = creaMisuraConUmidita(12.0, 120);
        Misura m2 = creaMisuraConUmidita(12.0, 60);
        Misura m3Gialla = creaMisuraConUmidita(12.0, 0);

        // Ultima analisi automatica fatta 2 ore fa (ancora in cooldown 24h) con stato GIALLO
        Suggerimento precedenteGiallo = new Suggerimento();
        precedenteGiallo.setDataCreazione(OffsetDateTime.now().minusHours(2));
        precedenteGiallo.setParametriPassati("{\"statoCalcolato\": \"GIALLO\"}");

        when(suggerimentoRepository.findFirstByIdStazioneAndTipoAnalisiOrderByDataCreazioneDesc(10L, "AUTOMATICA"))
                .thenReturn(Optional.of(precedenteGiallo));
        when(misuraRepository.findTop2ByIdStazioneAndDataRicezioneBeforeOrderByDataRicezioneDesc(eq(10L), any()))
                .thenReturn(List.of(m2, m1));

        // Caso A: M3 è ancora GIALLA -> bloccata dal cooldown!
        suggerimentoService.analisiAutomatica(stazione, m3Gialla);
        verifyNoInteractions(llmClient);

        // Caso B: M3 peggiora a ROSSA (8%) -> scavalca il cooldown e chiama Gemini!
        Misura m3Rossa = creaMisuraConUmidita(8.0, 0);
        when(llmClient.generaConsiglio(anyString(), anyString()))
                .thenReturn(new RispostaAiDto("PERICOLO", "Peggioramento critico", "Testo"));
        when(suggerimentoRepository.save(any(Suggerimento.class))).thenAnswer(i -> i.getArgument(0));

        suggerimentoService.analisiAutomatica(stazione, m3Rossa);
        verify(llmClient, times(1)).generaConsiglio(anyString(), anyString());
    }

    // =====================================================================
    // TEST PUNTO 2, 3, 4: OFFLINE, PIANO UTENTE E VINCOLO NPK NEL PROMPT
    // =====================================================================

    @Test
    void richiediAnalisiManuale_stazioneOffline_lancia409Conflict() {
        when(utenteRepository.findByEmail("mirko@biosynq.it")).thenReturn(Optional.of(utente));
        when(stazioneRepository.findByIdStazioneAndIdUtente(10L, 3L)).thenReturn(Optional.of(stazione));

        // Ultimo contatto 4 ore fa (oltre il limite di 3 * 1h = 3 ore) -> OFFLINE!
        stazione.setUltimoContatto(OffsetDateTime.now().minusHours(4));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> suggerimentoService.richiediAnalisiManuale("mirko@biosynq.it", 10L));

        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
        verifyNoInteractions(llmClient);
    }

    @Test
    void limiteGiornalieroUtente_leggeDalPianoAttivoOUsaFallback3() {
        // Caso 1: Nessun abbonamento attivo -> fallback a 3
        when(abbonamentoRepository.findByIdUtenteAndStato(3L, "ATTIVO")).thenReturn(Optional.empty());
        assertEquals(3, suggerimentoService.limiteGiornalieroUtente(3L));

        // Caso 2: Abbonamento attivo con Piano Pro (max_analisi_ai = 10) -> restituisce 10!
        Abbonamento abbonamento = new Abbonamento();
        abbonamento.setIdPiano(2L);
        Piano pianoPro = new Piano();
        pianoPro.setIdPiano(2L);
        pianoPro.setMaxAnalisiAi(10);

        when(abbonamentoRepository.findByIdUtenteAndStato(3L, "ATTIVO")).thenReturn(Optional.of(abbonamento));
        when(pianoRepository.findById(2L)).thenReturn(Optional.of(pianoPro));

        assertEquals(10, suggerimentoService.limiteGiornalieroUtente(3L));
    }

    @Test
    void richiediAnalisiManuale_verificaPromptNpkEFallbackAi4() {
        when(utenteRepository.findByEmail("mirko@biosynq.it")).thenReturn(Optional.of(utente));
        when(stazioneRepository.findByIdStazioneAndIdUtente(10L, 3L)).thenReturn(Optional.of(stazione));
        when(abbonamentoRepository.findByIdUtenteAndStato(3L, "ATTIVO")).thenReturn(Optional.empty());
        when(suggerimentoRepository.countByIdStazioneAndTipoAnalisiAndDataCreazioneAfter(eq(10L), eq("MANUALE"), any()))
                .thenReturn(0L);
        when(misuraRepository.findFirstByIdStazioneOrderByDataRicezioneDesc(10L))
                .thenReturn(Optional.of(creaMisuraConUmidita(8.5, 5)));
        mockColturaOlivo();

        // Catturiamo la systemInstruction per verificare che contenga la regola sull'NPK stimato!
        ArgumentCaptor<String> sysCaptor = ArgumentCaptor.forClass(String.class);
        when(llmClient.generaConsiglio(sysCaptor.capture(), anyString()))
                .thenThrow(new RuntimeException("Simulazione errore 503 Gemini"));

        // Simuliamo che nel DB non ci sia nessun suggerimento precedente -> deve attivarsi il fallback di default (AI-4)
        when(suggerimentoRepository.findFirstByIdStazioneOrderByDataCreazioneDesc(10L))
                .thenReturn(Optional.empty());

        Suggerimento risultato = suggerimentoService.richiediAnalisiManuale("mirko@biosynq.it", 10L);

        assertTrue(sysCaptor.getValue().contains("NON consigliare MAI concimi o fertilizzanti basandoti solo sui valori NPK"));
        assertEquals("PERICOLO", risultato.getUrgenza());
        assertEquals("Servizio AI temporaneamente non disponibile", risultato.getTitolo());
    }
}
