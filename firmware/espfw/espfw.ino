// =====================================================================================
// Stazione meteo e suolo BIOSYNQ - ESP32-S3
// Wi-Fi, indirizzo del server e chiave si impostano dal portale di configurazione
// e restano nella memoria della scheda.
//
// TASTO BOOT:  3 secondi  = apre il portale di configurazione (le impostazioni restano)
//              10 secondi = ripristino di fabbrica (cancella tutto, anche ID e token)
//              oltre 30 s = nessun effetto: il tasto e' considerato bloccato
// =====================================================================================
#include <WiFi.h>
#include <WiFiClientSecure.h>
#include <WebServer.h>
#include <DNSServer.h>
#include <HTTPClient.h>
#include <Preferences.h>
#include <DHT.h>
#include <esp_wifi.h>
#include <nvs_flash.h>
#include <driver/gpio.h>
#include <esp_rom_sys.h>
#include <esp_task_wdt.h>   // watchdog
#include <esp_timer.h>
#include <LittleFS.h>       // file system nella flash, per le misure non ancora consegnate
#include <Update.h>         // scrittura di un nuovo firmware
#include <esp_ota_ops.h>
#include <mbedtls/sha256.h>
#include <mbedtls/pk.h>     // verifica della firma digitale

// ==================== 0. STRUTTURE DATI ====================
struct DatiSuolo {
  float umidita;
  float temperatura;
  float ph;
  int conducibilita;
  int azoto;
  int fosforo;
  int potassio;
  bool valido;
  bool phAffidabile;
};

// Misura nel formato scritto su file. "packed" elimina gli spazi vuoti tra i campi, cosi' il CRC copre solo i dati.
// ATTENZIONE: se si cambiano i campi va cambiato anche CODA_FILE, perche' il vecchio file non sarebbe leggibile.
struct __attribute__((packed)) MisuraSalvata {
  uint32_t seq;          // numero progressivo della misura
  uint32_t ora;          // momento della misura (secondi Unix)
  uint32_t scatti;       // scatti di pioggia dalla misura precedente
  float    tempAria, umidAria, tempSuolo, umidSuolo, phSuolo;
  int32_t  ecSuolo;
  int16_t  azoto, fosforo, potassio;
  bool     dhtOk, npkOk, phOk, forzata;
  uint16_t crc;          // codice di controllo: se non corrisponde, la misura si scarta
};

// Dati da ricordare dopo un riavvio. I campi nuovi vanno aggiunti in fondo, per poter leggere quelli gia' salvati.
struct StatoSalvato {
  uint32_t prossimaSeq   = 1;
  uint32_t ultimaInviata = 0;
  uint32_t scatti        = 0;        // pioggia non ancora inserita in una misura
  uint32_t ora           = 0;        // ora dell'ultimo salvataggio
  uint32_t ultimaMisura  = 0;        // ora dell'ultima misura
  uint32_t intervalloMs  = 60000;    // intervallo tra le misure, deciso dal server
  uint32_t heartbeatMs   = 15000;
  bool     attivo        = true;     // false = in pausa (deciso dal server)
};

// Proposta di aggiornamento ricevuta dal server
struct Aggiornamento {
  uint32_t build = 0;                // 0 = nessuna proposta
  uint32_t byteTotali = 0;
  String   sha256, firma;
};

// ==================== 1. PIN HARDWARE ====================
#define PIN_BOOT_RESET  0   // tasto BOOT della scheda
#define PIN_LED_G       4
#define PIN_LED_B       6
#define PIN_LED_R       7
#define PIN_DHT         5
#define DHT_TYPE        DHT11
#define PIN_RS485_RX    16
#define PIN_RS485_TX    17
#define PIN_RS485_DERE  18
#define PIN_PLUVIOMETRO 9

// ==================== 2. IMPOSTAZIONI FISSE ====================
#define FW_VERSION   "1.0.0"
// Numero di build: va aumentato di 1 a ogni versione da distribuire a distanza,
// perche' la stazione installa solo un numero piu' alto del proprio.
#define FW_BUILD     4
#define TESTO_(x)    #x
#define TESTO(x)     TESTO_(x)
#define FW_COMPLETO  FW_VERSION "+" TESTO(FW_BUILD)   // es. "1.0.0+4"

// Password della rete Wi-Fi di configurazione (minimo 8 caratteri), modificabile dal portale.
// Sta in "segreti.h", escluso da git: copiare "segreti.h.example" e scriverla prima di compilare.
// Le versioni distribuite a distanza sono pubbliche e si compilano senza: la scheda usa quella
// ricevuta con il primo caricamento via USB (vedi passwordDiFabbrica).
#ifdef RILASCIO_OTA
  #define AP_PASS_DEFAULT ""
#else
  #include "segreti.h"   // definisce AP_PASS_DEFAULT
#endif

// Diagnostica sul monitor seriale (115200 baud). Non stampa mai chiavi o token.
#define DEBUG_SERIAL 1

// Versione di calibrazione: invia le letture della sonda a una pagina web circa ogni secondo.
// Si attiva solo compilando con "node firmware/pubblica.mjs --calibrazione".
// Usa http perche' sono numeri di prova non riservati e l'invio e' piu' veloce.
#define URL_CALIBRAZIONE "http://barberio.altervista.org/esp/calibrazione.php"

#define PH_DIVISORE  10.0   // la sonda invia il pH moltiplicato per 10
// Correzione della conducibilita' (EC): la sonda segna un valore troppo alto, in modo proporzionale.
// Prove con soluzioni note: 1000 uS/cm -> letti 1407; 1950 -> 2859; acqua distillata -> 0.
// Il fattore vale per questa sonda: un'altra va calibrata di nuovo.
#define EC_FATTORE   0.69

#define DBG(...) do { if (DEBUG_SERIAL && Serial) { Serial.printf(__VA_ARGS__); } } while (0)

const float         MM_PER_SCATTO_DEFAULT       = 0.2794;
const unsigned long INTERVALLO_REGISTRAZIONE_MS = 30000;
const unsigned long PORTALE_INATTIVITA_MS       = 600000;   // il portale si chiude dopo 10 minuti di inattivita'
const int           RISPOSTA_MAX                = 4096;     // risposte del server piu' lunghe vengono ignorate
// Watchdog: la scheda si riavvia se il programma resta bloccato per 4 minuti.
// L'operazione piu' lunga e' un invio https, che nel caso peggiore dura circa 133 s
// (5 di collegamento, 120 di accordo TLS, 8 di risposta): un limite piu' corto riavvierebbe una stazione sana.
const uint32_t      WATCHDOG_MS                 = 240000;
// Oltre questo tempo il tasto BOOT e' considerato bloccato o guasto
const unsigned long TASTO_BLOCCATO_MS           = 30000;
const uint32_t      ORA_MINIMA                  = 1700000000UL;  // novembre 2023: un valore piu' basso indica un'ora non valida
const uint32_t      PROVA_MASSIMA_S             = 600;           // tempo massimo per confermare un firmware nuovo
const uint32_t      CODA_MASSIMA                = 2000;          // misure conservate senza rete (83 giorni, una ogni ora)
#define CODA_FILE   "/coda1.bin"
#define CODA_TMP    "/coda1.tmp"

// Chiave pubblica per verificare la firma degli aggiornamenti. Quella privata non e' nel repository.
static const char CHIAVE_PUBBLICA_FIRMWARE[] =
  "-----BEGIN PUBLIC KEY-----\n"
  "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEEs3J7pX6lSsOGN2cs7+m6WZH64j3\n"
  "MLpWmjzlIlejmNDqdny3LYXR7SPKmFbbEGII3LC28tunO/pSI52hxgsN7A==\n"
  "-----END PUBLIC KEY-----\n";

// --- Configurazione salvata in memoria, modificabile dal portale ---
String cfgUrl     = "";      // indirizzo del server (https://...)
String cfgApiKey  = "";      // chiave di registrazione, inviata solo nel pacchetto di registrazione
String cfgCaExtra = "";      // certificato CA personalizzato (facoltativo)
String cfgApPass  = "";      // password della rete del portale
float  cfgMmScatto = MM_PER_SCATTO_DEFAULT;
bool   cfgHttpOk   = false;  // consente http:// non cifrato (solo per prove)

// --- Stato di funzionamento ---
unsigned long ultimoHeartbeatMs      = 0;
unsigned long ultimoCheckWiFiMs      = 0;
unsigned long ultimoTentativoRegMs   = 0;
unsigned long attesaRegistrazioneMs  = INTERVALLO_REGISTRAZIONE_MS;
unsigned long ultimaRispostaMs       = 0;   // ultima risposta ricevuta da un server
unsigned long ultimoRipristinoMs     = 0;
unsigned long offlineDalMs           = 0;
unsigned long ultimaAttivitaPortaleMs = 0;
bool forzaLetturaImmediata = false;
bool serverOk              = false;   // true = l'ultimo contatto col server e' riuscito
bool daRegistrare          = false;   // true = il server non ci ha riconosciuti
String rispostaServer      = "";
Aggiornamento aggiornamento;

// --- Identita' della stazione: il MAC e' fisso, id e token li assegna il server ---
String   macStazione   = "";
uint32_t idStazione    = 0;    // 0 = non ancora registrata
String   tokenStazione = "";
String   csrfPortale   = "";

DHT dht(PIN_DHT, DHT_TYPE);
Preferences memoria;
WebServer serverAP(80);
DNSServer dnsServer;

// ==================== 2b. AUTORITA' DI CERTIFICAZIONE ACCETTATE (HTTPS) ====================
// Con https la stazione accetta solo server con un certificato firmato da una di queste autorita'
// (Let's Encrypt, Google, DigiCert, Sectigo, Amazon) o da quella inserita nel portale.
// La data di scadenza non viene controllata, quindi non serve conoscere l'ora per collegarsi.
// Se il server cambiasse autorita', il firmware va aggiornato prima.
static const char CA_RADICE[] = R"PEM(
-----BEGIN CERTIFICATE-----
MIIFazCCA1OgAwIBAgIRAIIQz7DSQONZRGPgu2OCiwAwDQYJKoZIhvcNAQELBQAw
TzELMAkGA1UEBhMCVVMxKTAnBgNVBAoTIEludGVybmV0IFNlY3VyaXR5IFJlc2Vh
cmNoIEdyb3VwMRUwEwYDVQQDEwxJU1JHIFJvb3QgWDEwHhcNMTUwNjA0MTEwNDM4
WhcNMzUwNjA0MTEwNDM4WjBPMQswCQYDVQQGEwJVUzEpMCcGA1UEChMgSW50ZXJu
ZXQgU2VjdXJpdHkgUmVzZWFyY2ggR3JvdXAxFTATBgNVBAMTDElTUkcgUm9vdCBY
MTCCAiIwDQYJKoZIhvcNAQEBBQADggIPADCCAgoCggIBAK3oJHP0FDfzm54rVygc
h77ct984kIxuPOZXoHj3dcKi/vVqbvYATyjb3miGbESTtrFj/RQSa78f0uoxmyF+
0TM8ukj13Xnfs7j/EvEhmkvBioZxaUpmZmyPfjxwv60pIgbz5MDmgK7iS4+3mX6U
A5/TR5d8mUgjU+g4rk8Kb4Mu0UlXjIB0ttov0DiNewNwIRt18jA8+o+u3dpjq+sW
T8KOEUt+zwvo/7V3LvSye0rgTBIlDHCNAymg4VMk7BPZ7hm/ELNKjD+Jo2FR3qyH
B5T0Y3HsLuJvW5iB4YlcNHlsdu87kGJ55tukmi8mxdAQ4Q7e2RCOFvu396j3x+UC
B5iPNgiV5+I3lg02dZ77DnKxHZu8A/lJBdiB3QW0KtZB6awBdpUKD9jf1b0SHzUv
KBds0pjBqAlkd25HN7rOrFleaJ1/ctaJxQZBKT5ZPt0m9STJEadao0xAH0ahmbWn
OlFuhjuefXKnEgV4We0+UXgVCwOPjdAvBbI+e0ocS3MFEvzG6uBQE3xDk3SzynTn
jh8BCNAw1FtxNrQHusEwMFxIt4I7mKZ9YIqioymCzLq9gwQbooMDQaHWBfEbwrbw
qHyGO0aoSCqI3Haadr8faqU9GY/rOPNk3sgrDQoo//fb4hVC1CLQJ13hef4Y53CI
rU7m2Ys6xt0nUW7/vGT1M0NPAgMBAAGjQjBAMA4GA1UdDwEB/wQEAwIBBjAPBgNV
HRMBAf8EBTADAQH/MB0GA1UdDgQWBBR5tFnme7bl5AFzgAiIyBpY9umbbjANBgkq
hkiG9w0BAQsFAAOCAgEAVR9YqbyyqFDQDLHYGmkgJykIrGF1XIpu+ILlaS/V9lZL
ubhzEFnTIZd+50xx+7LSYK05qAvqFyFWhfFQDlnrzuBZ6brJFe+GnY+EgPbk6ZGQ
3BebYhtF8GaV0nxvwuo77x/Py9auJ/GpsMiu/X1+mvoiBOv/2X/qkSsisRcOj/KK
NFtY2PwByVS5uCbMiogziUwthDyC3+6WVwW6LLv3xLfHTjuCvjHIInNzktHCgKQ5
ORAzI4JMPJ+GslWYHb4phowim57iaztXOoJwTdwJx4nLCgdNbOhdjsnvzqvHu7Ur
TkXWStAmzOVyyghqpZXjFaH3pO3JLF+l+/+sKAIuvtd7u+Nxe5AW0wdeRlN8NwdC
jNPElpzVmbUq4JUagEiuTDkHzsxHpFKVK7q4+63SM1N95R1NbdWhscdCb+ZAJzVc
oyi3B43njTOQ5yOf+1CceWxG1bQVs5ZufpsMljq4Ui0/1lvh+wjChP4kqKOJ2qxq
4RgqsahDYVvTH9w7jXbyLeiNdd8XM2w9U/t7y0Ff/9yi0GE44Za4rF2LN9d11TPA
mRGunUHBcnWEvgJBQl9nJEiU0Zsnvgc/ubhPgXRR4Xq37Z0j4r7g1SgEEzwxA57d
emyPxgcYxn/eR44/KJ4EBs+lVDR3veyJm+kXQ99b21/+jh5Xos1AnX5iItreGCc=
-----END CERTIFICATE-----
-----BEGIN CERTIFICATE-----
MIICGzCCAaGgAwIBAgIQQdKd0XLq7qeAwSxs6S+HUjAKBggqhkjOPQQDAzBPMQsw
CQYDVQQGEwJVUzEpMCcGA1UEChMgSW50ZXJuZXQgU2VjdXJpdHkgUmVzZWFyY2gg
R3JvdXAxFTATBgNVBAMTDElTUkcgUm9vdCBYMjAeFw0yMDA5MDQwMDAwMDBaFw00
MDA5MTcxNjAwMDBaME8xCzAJBgNVBAYTAlVTMSkwJwYDVQQKEyBJbnRlcm5ldCBT
ZWN1cml0eSBSZXNlYXJjaCBHcm91cDEVMBMGA1UEAxMMSVNSRyBSb290IFgyMHYw
EAYHKoZIzj0CAQYFK4EEACIDYgAEzZvVn4CDCuwJSvMWSj5cz3es3mcFDR0HttwW
+1qLFNvicWDEukWVEYmO6gbf9yoWHKS5xcUy4APgHoIYOIvXRdgKam7mAHf7AlF9
ItgKbppbd9/w+kHsOdx1ymgHDB/qo0IwQDAOBgNVHQ8BAf8EBAMCAQYwDwYDVR0T
AQH/BAUwAwEB/zAdBgNVHQ4EFgQUfEKWrt5LSDv6kviejM9ti6lyN5UwCgYIKoZI
zj0EAwMDaAAwZQIwe3lORlCEwkSHRhtFcP9Ymd70/aTSVaYgLXTWNLxBo1BfASdW
tL4ndQavEi51mI38AjEAi/V3bNTIZargCyzuFJ0nN6T5U6VR5CmD1/iQMVtCnwr1
/q4AaOeMSQ+2b1tbFfLn
-----END CERTIFICATE-----
-----BEGIN CERTIFICATE-----
MIIFVzCCAz+gAwIBAgINAgPlk28xsBNJiGuiFzANBgkqhkiG9w0BAQwFADBHMQsw
CQYDVQQGEwJVUzEiMCAGA1UEChMZR29vZ2xlIFRydXN0IFNlcnZpY2VzIExMQzEU
MBIGA1UEAxMLR1RTIFJvb3QgUjEwHhcNMTYwNjIyMDAwMDAwWhcNMzYwNjIyMDAw
MDAwWjBHMQswCQYDVQQGEwJVUzEiMCAGA1UEChMZR29vZ2xlIFRydXN0IFNlcnZp
Y2VzIExMQzEUMBIGA1UEAxMLR1RTIFJvb3QgUjEwggIiMA0GCSqGSIb3DQEBAQUA
A4ICDwAwggIKAoICAQC2EQKLHuOhd5s73L+UPreVp0A8of2C+X0yBoJx9vaMf/vo
27xqLpeXo4xL+Sv2sfnOhB2x+cWX3u+58qPpvBKJXqeqUqv4IyfLpLGcY9vXmX7w
Cl7raKb0xlpHDU0QM+NOsROjyBhsS+z8CZDfnWQpJSMHobTSPS5g4M/SCYe7zUjw
TcLCeoiKu7rPWRnWr4+wB7CeMfGCwcDfLqZtbBkOtdh+JhpFAz2weaSUKK0Pfybl
qAj+lug8aJRT7oM6iCsVlgmy4HqMLnXWnOunVmSPlk9orj2XwoSPwLxAwAtcvfaH
szVsrBhQf4TgTM2S0yDpM7xSma8ytSmzJSq0SPly4cpk9+aCEI3oncKKiPo4Zor8
Y/kB+Xj9e1x3+naH+uzfsQ55lVe0vSbv1gHR6xYKu44LtcXFilWr06zqkUspzBmk
MiVOKvFlRNACzqrOSbTqn3yDsEB750Orp2yjj32JgfpMpf/VjsPOS+C12LOORc92
wO1AK/1TD7Cn1TsNsYqiA94xrcx36m97PtbfkSIS5r762DL8EGMUUXLeXdYWk70p
aDPvOmbsB4om3xPXV2V4J95eSRQAogB/mqghtqmxlbCluQ0WEdrHbEg8QOB+DVrN
VjzRlwW5y0vtOUucxD/SVRNuJLDWcfr0wbrM7Rv1/oFB2ACYPTrIrnqYNxgFlQID
AQABo0IwQDAOBgNVHQ8BAf8EBAMCAYYwDwYDVR0TAQH/BAUwAwEB/zAdBgNVHQ4E
FgQU5K8rJnEaK0gnhS9SZizv8IkTcT4wDQYJKoZIhvcNAQEMBQADggIBAJ+qQibb
C5u+/x6Wki4+omVKapi6Ist9wTrYggoGxval3sBOh2Z5ofmmWJyq+bXmYOfg6LEe
QkEzCzc9zolwFcq1JKjPa7XSQCGYzyI0zzvFIoTgxQ6KfF2I5DUkzps+GlQebtuy
h6f88/qBVRRiClmpIgUxPoLW7ttXNLwzldMXG+gnoot7TiYaelpkttGsN/H9oPM4
7HLwEXWdyzRSjeZ2axfG34arJ45JK3VmgRAhpuo+9K4l/3wV3s6MJT/KYnAK9y8J
ZgfIPxz88NtFMN9iiMG1D53Dn0reWVlHxYciNuaCp+0KueIHoI17eko8cdLiA6Ef
MgfdG+RCzgwARWGAtQsgWSl4vflVy2PFPEz0tv/bal8xa5meLMFrUKTX5hgUvYU/
Z6tGn6D/Qqc6f1zLXbBwHSs09dR2CQzreExZBfMzQsNhFRAbd03OIozUhfJFfbdT
6u9AWpQKXCBfTkBdYiJ23//OYb2MI3jSNwLgjt7RETeJ9r/tSQdirpLsQBqvFAnZ
0E6yove+7u7Y/9waLd64NnHi/Hm3lCXRSHNboTXns5lndcEZOitHTtNCjv0xyBZm
2tIMPNuzjsmhDYAPexZ3FL//2wmUspO8IFgV6dtxQ/PeEMMA3KgqlbbC1j+Qa3bb
bP6MvPJwNQzcmRk13NfIRmPVNnGuV/u3gm3c
-----END CERTIFICATE-----
-----BEGIN CERTIFICATE-----
MIICCTCCAY6gAwIBAgINAgPlwGjvYxqccpBQUjAKBggqhkjOPQQDAzBHMQswCQYD
VQQGEwJVUzEiMCAGA1UEChMZR29vZ2xlIFRydXN0IFNlcnZpY2VzIExMQzEUMBIG
A1UEAxMLR1RTIFJvb3QgUjQwHhcNMTYwNjIyMDAwMDAwWhcNMzYwNjIyMDAwMDAw
WjBHMQswCQYDVQQGEwJVUzEiMCAGA1UEChMZR29vZ2xlIFRydXN0IFNlcnZpY2Vz
IExMQzEUMBIGA1UEAxMLR1RTIFJvb3QgUjQwdjAQBgcqhkjOPQIBBgUrgQQAIgNi
AATzdHOnaItgrkO4NcWBMHtLSZ37wWHO5t5GvWvVYRg1rkDdc/eJkTBa6zzuhXyi
QHY7qca4R9gq55KRanPpsXI5nymfopjTX15YhmUPoYRlBtHci8nHc8iMai/lxKvR
HYqjQjBAMA4GA1UdDwEB/wQEAwIBhjAPBgNVHRMBAf8EBTADAQH/MB0GA1UdDgQW
BBSATNbrdP9JNqPV2Py1PsVq8JQdjDAKBggqhkjOPQQDAwNpADBmAjEA6ED/g94D
9J+uHXqnLrmvT/aDHQ4thQEd0dlq7A/Cr8deVl5c1RxYIigL9zC2L7F8AjEA8GE8
p/SgguMh1YQdc4acLa/KNJvxn7kjNuK8YAOdgLOaVsjh4rsUecrNIdSUtUlD
-----END CERTIFICATE-----
-----BEGIN CERTIFICATE-----
MIIDjjCCAnagAwIBAgIQAzrx5qcRqaC7KGSxHQn65TANBgkqhkiG9w0BAQsFADBh
MQswCQYDVQQGEwJVUzEVMBMGA1UEChMMRGlnaUNlcnQgSW5jMRkwFwYDVQQLExB3
d3cuZGlnaWNlcnQuY29tMSAwHgYDVQQDExdEaWdpQ2VydCBHbG9iYWwgUm9vdCBH
MjAeFw0xMzA4MDExMjAwMDBaFw0zODAxMTUxMjAwMDBaMGExCzAJBgNVBAYTAlVT
MRUwEwYDVQQKEwxEaWdpQ2VydCBJbmMxGTAXBgNVBAsTEHd3dy5kaWdpY2VydC5j
b20xIDAeBgNVBAMTF0RpZ2lDZXJ0IEdsb2JhbCBSb290IEcyMIIBIjANBgkqhkiG
9w0BAQEFAAOCAQ8AMIIBCgKCAQEAuzfNNNx7a8myaJCtSnX/RrohCgiN9RlUyfuI
2/Ou8jqJkTx65qsGGmvPrC3oXgkkRLpimn7Wo6h+4FR1IAWsULecYxpsMNzaHxmx
1x7e/dfgy5SDN67sH0NO3Xss0r0upS/kqbitOtSZpLYl6ZtrAGCSYP9PIUkY92eQ
q2EGnI/yuum06ZIya7XzV+hdG82MHauVBJVJ8zUtluNJbd134/tJS7SsVQepj5Wz
tCO7TG1F8PapspUwtP1MVYwnSlcUfIKdzXOS0xZKBgyMUNGPHgm+F6HmIcr9g+UQ
vIOlCsRnKPZzFBQ9RnbDhxSJITRNrw9FDKZJobq7nMWxM4MphQIDAQABo0IwQDAP
BgNVHRMBAf8EBTADAQH/MA4GA1UdDwEB/wQEAwIBhjAdBgNVHQ4EFgQUTiJUIBiV
5uNu5g/6+rkS7QYXjzkwDQYJKoZIhvcNAQELBQADggEBAGBnKJRvDkhj6zHd6mcY
1Yl9PMWLSn/pvtsrF9+wX3N3KjITOYFnQoQj8kVnNeyIv/iPsGEMNKSuIEyExtv4
NeF22d+mQrvHRAiGfzZ0JFrabA0UWTW98kndth/Jsw1HKj2ZL7tcu7XUIOGZX1NG
Fdtom/DzMNU+MeKNhJ7jitralj41E6Vf8PlwUHBHQRFXGU7Aj64GxJUTFy8bJZ91
8rGOmaFvE7FBcf6IKshPECBV1/MUReXgRPTqh5Uykw7+U0b6LJ3/iyK5S9kJRaTe
pLiaWN0bfVKfjllDiIGknibVb63dDcY3fe0Dkhvld1927jyNxF1WW6LZZm6zNTfl
MrY=
-----END CERTIFICATE-----
-----BEGIN CERTIFICATE-----
MIIF3jCCA8agAwIBAgIQAf1tMPyjylGoG7xkDjUDLTANBgkqhkiG9w0BAQwFADCB
iDELMAkGA1UEBhMCVVMxEzARBgNVBAgTCk5ldyBKZXJzZXkxFDASBgNVBAcTC0pl
cnNleSBDaXR5MR4wHAYDVQQKExVUaGUgVVNFUlRSVVNUIE5ldHdvcmsxLjAsBgNV
BAMTJVVTRVJUcnVzdCBSU0EgQ2VydGlmaWNhdGlvbiBBdXRob3JpdHkwHhcNMTAw
MjAxMDAwMDAwWhcNMzgwMTE4MjM1OTU5WjCBiDELMAkGA1UEBhMCVVMxEzARBgNV
BAgTCk5ldyBKZXJzZXkxFDASBgNVBAcTC0plcnNleSBDaXR5MR4wHAYDVQQKExVU
aGUgVVNFUlRSVVNUIE5ldHdvcmsxLjAsBgNVBAMTJVVTRVJUcnVzdCBSU0EgQ2Vy
dGlmaWNhdGlvbiBBdXRob3JpdHkwggIiMA0GCSqGSIb3DQEBAQUAA4ICDwAwggIK
AoICAQCAEmUXNg7D2wiz0KxXDXbtzSfTTK1Qg2HiqiBNCS1kCdzOiZ/MPans9s/B
3PHTsdZ7NygRK0faOca8Ohm0X6a9fZ2jY0K2dvKpOyuR+OJv0OwWIJAJPuLodMkY
tJHUYmTbf6MG8YgYapAiPLz+E/CHFHv25B+O1ORRxhFnRghRy4YUVD+8M/5+bJz/
Fp0YvVGONaanZshyZ9shZrHUm3gDwFA66Mzw3LyeTP6vBZY1H1dat//O+T23LLb2
VN3I5xI6Ta5MirdcmrS3ID3KfyI0rn47aGYBROcBTkZTmzNg95S+UzeQc0PzMsNT
79uq/nROacdrjGCT3sTHDN/hMq7MkztReJVni+49Vv4M0GkPGw/zJSZrM233bkf6
c0Plfg6lZrEpfDKEY1WJxA3Bk1QwGROs0303p+tdOmw1XNtB1xLaqUkL39iAigmT
Yo61Zs8liM2EuLE/pDkP2QKe6xJMlXzzawWpXhaDzLhn4ugTncxbgtNMs+1b/97l
c6wjOy0AvzVVdAlJ2ElYGn+SNuZRkg7zJn0cTRe8yexDJtC/QV9AqURE9JnnV4ee
UB9XVKg+/XRjL7FQZQnmWEIuQxpMtPAlR1n6BB6T1CZGSlCBst6+eLf8ZxXhyVeE
Hg9j1uliutZfVS7qXMYoCAQlObgOK6nyTJccBz8NUvXt7y+CDwIDAQABo0IwQDAd
BgNVHQ4EFgQUU3m/WqorSs9UgOHYm8Cd8rIDZsswDgYDVR0PAQH/BAQDAgEGMA8G
A1UdEwEB/wQFMAMBAf8wDQYJKoZIhvcNAQEMBQADggIBAFzUfA3P9wF9QZllDHPF
Up/L+M+ZBn8b2kMVn54CVVeWFPFSPCeHlCjtHzoBN6J2/FNQwISbxmtOuowhT6KO
VWKR82kV2LyI48SqC/3vqOlLVSoGIG1VeCkZ7l8wXEskEVX/JJpuXior7gtNn3/3
ATiUFJVDBwn7YKnuHKsSjKCaXqeYalltiz8I+8jRRa8YFWSQEg9zKC7F4iRO/Fjs
8PRF/iKz6y+O0tlFYQXBl2+odnKPi4w2r78NBc5xjeambx9spnFixdjQg3IM8WcR
iQycE0xyNN+81XHfqnHd4blsjDwSXWXavVcStkNr/+XeTWYRUc+ZruwXtuhxkYze
Sf7dNXGiFSeUHM9h4ya7b6NnJSFd5t0dCy5oGzuCr+yDZ4XUmFF0sbmZgIn/f3gZ
XHlKYC6SQK5MNyosycdiyA5d9zZbyuAlJQG03RoHnHcAP9Dc1ew91Pq7P8yF1m9/
qS3fuQL39ZeatTXaw2ewh0qpKJ4jjv9cJ2vhsE/zB+4ALtRZh8tSQZXq9EfX7mRB
VXyNWQKV3WKdwrnuWih0hKWbt5DHDAff9Yk2dDLWKMGwsAvgnEzDHNb842m1R0aB
L6KCq9NjRHDEjf8tM7qtj3u1cIiuPhnPQCjY/MiQu12ZIvVS5ljFH4gxQ+6IHdfG
jjxDah2nGN59PRbxYvnKkKj9
-----END CERTIFICATE-----
-----BEGIN CERTIFICATE-----
MIICjzCCAhWgAwIBAgIQXIuZxVqUxdJxVt7NiYDMJjAKBggqhkjOPQQDAzCBiDEL
MAkGA1UEBhMCVVMxEzARBgNVBAgTCk5ldyBKZXJzZXkxFDASBgNVBAcTC0plcnNl
eSBDaXR5MR4wHAYDVQQKExVUaGUgVVNFUlRSVVNUIE5ldHdvcmsxLjAsBgNVBAMT
JVVTRVJUcnVzdCBFQ0MgQ2VydGlmaWNhdGlvbiBBdXRob3JpdHkwHhcNMTAwMjAx
MDAwMDAwWhcNMzgwMTE4MjM1OTU5WjCBiDELMAkGA1UEBhMCVVMxEzARBgNVBAgT
Ck5ldyBKZXJzZXkxFDASBgNVBAcTC0plcnNleSBDaXR5MR4wHAYDVQQKExVUaGUg
VVNFUlRSVVNUIE5ldHdvcmsxLjAsBgNVBAMTJVVTRVJUcnVzdCBFQ0MgQ2VydGlm
aWNhdGlvbiBBdXRob3JpdHkwdjAQBgcqhkjOPQIBBgUrgQQAIgNiAAQarFRaqflo
I+d61SRvU8Za2EurxtW20eZzca7dnNYMYf3boIkDuAUU7FfO7l0/4iGzzvfUinng
o4N+LZfQYcTxmdwlkWOrfzCjtHDix6EznPO/LlxTsV+zfTJ/ijTjeXmjQjBAMB0G
A1UdDgQWBBQ64QmG1M8ZwpZ2dEl23OA1xmNjmjAOBgNVHQ8BAf8EBAMCAQYwDwYD
VR0TAQH/BAUwAwEB/zAKBggqhkjOPQQDAwNoADBlAjA2Z6EWCNzklwBBHU6+4WMB
zzuqQhFkoJ2UOQIReVx7Hfpkue4WQrO/isIJxOzksU0CMQDpKmFHjFJKS04YcPbW
RNZu9YO6bVi9JNlWSOrvxKJGgYhqOkbRqZtNyWHa0V1Xahg=
-----END CERTIFICATE-----
-----BEGIN CERTIFICATE-----
MIIDQTCCAimgAwIBAgITBmyfz5m/jAo54vB4ikPmljZbyjANBgkqhkiG9w0BAQsF
ADA5MQswCQYDVQQGEwJVUzEPMA0GA1UEChMGQW1hem9uMRkwFwYDVQQDExBBbWF6
b24gUm9vdCBDQSAxMB4XDTE1MDUyNjAwMDAwMFoXDTM4MDExNzAwMDAwMFowOTEL
MAkGA1UEBhMCVVMxDzANBgNVBAoTBkFtYXpvbjEZMBcGA1UEAxMQQW1hem9uIFJv
b3QgQ0EgMTCCASIwDQYJKoZIhvcNAQEBBQADggEPADCCAQoCggEBALJ4gHHKeNXj
ca9HgFB0fW7Y14h29Jlo91ghYPl0hAEvrAIthtOgQ3pOsqTQNroBvo3bSMgHFzZM
9O6II8c+6zf1tRn4SWiw3te5djgdYZ6k/oI2peVKVuRF4fn9tBb6dNqcmzU5L/qw
IFAGbHrQgLKm+a/sRxmPUDgH3KKHOVj4utWp+UhnMJbulHheb4mjUcAwhmahRWa6
VOujw5H5SNz/0egwLX0tdHA114gk957EWW67c4cX8jJGKLhD+rcdqsq08p8kDi1L
93FcXmn/6pUCyziKrlA4b9v7LWIbxcceVOF34GfID5yHI9Y/QCB/IIDEgEw+OyQm
jgSubJrIqg0CAwEAAaNCMEAwDwYDVR0TAQH/BAUwAwEB/zAOBgNVHQ8BAf8EBAMC
AYYwHQYDVR0OBBYEFIQYzIU07LwMlJQuCFmcx7IQTgoIMA0GCSqGSIb3DQEBCwUA
A4IBAQCY8jdaQZChGsV2USggNiMOruYou6r4lK5IpDB/G/wkjUu0yKGX9rbxenDI
U5PMCCjjmCXPI6T53iHTfIUJrU6adTrCC2qJeHZERxhlbI1Bjjt/msv0tadQ1wUs
N+gDS63pYaACbvXy8MWy7Vu33PqUXHeeE6V/Uq2V8viTO96LXFvKWlJbYK8U90vv
o/ufQJVtMVT8QtPHRh8jrdkPSHCa2XV4cdFyQzR1bldZwgJcJmApzyMZFo6IQ6XU
5MsI+yMRQ+hDKXJioaldXgjUkK642M4UwtBV8ob2xJNDd2ZhwLnoQdeXeGADbkpy
rqXRfboQnoZsG4q5WTP468SQvvG5
-----END CERTIFICATE-----
)PEM";

// ==================== 3. INTERRUPT PLUVIOMETRO ====================
volatile unsigned long scattiPioggia   = 0;
volatile unsigned long ultimoScattoMs  = 0;
volatile bool          flagFlashPluvio = false;

void IRAM_ATTR isrPluviometro() {
  unsigned long ora = millis();
  if (ora - ultimoScattoMs <= 300) return;          // antirimbalzo del contatto
  // Filtro contro i disturbi: il contatto deve restare chiuso (LOW) per circa 5 ms
  for (int i = 0; i < 10; i++) {
    esp_rom_delay_us(500);
    if (gpio_get_level((gpio_num_t)PIN_PLUVIOMETRO) != 0) return;
  }
  scattiPioggia = scattiPioggia + 1;
  ultimoScattoMs = ora;
  flagFlashPluvio = true;
}

// ==================== 3b. MEMORIA CHE RESISTE AI RIAVVII ====================
// Quello che non si puo' perdere con un riavvio o un blackout sta nella memoria flash:
//  - NVS (Preferences): i pochi dati di StatoSalvato
//  - LittleFS: il file CODA_FILE con le misure non ancora consegnate
StatoSalvato stato;                       // copia in RAM; si scrive in memoria con salvaStato()

uint32_t oraBase       = 0;               // ora (secondi Unix) dell'accensione
bool     oraCerta      = false;           // true = ora ricevuta dal server, false = stimata
uint32_t primaSeqAvvio = 1;               // numero della prima misura di questa accensione
unsigned long ultimoSalvataggioMs = 0;

bool     codaPronta   = false;            // false = file system non disponibile
uint32_t codaTesta    = 0;                // posizione nel file della prima misura da consegnare
uint32_t codaInAttesa = 0;                // numero di misure da consegnare

uint16_t calcolaCRC16(const uint8_t *buffer, uint8_t length);   // definita nella sezione 8

// Come millis(), ma non vale mai 0: nelle variabili che la usano 0 significa "mai successo".
unsigned long adessoMs() {
  unsigned long m = millis();
  return m == 0 ? 0xFFFFFFFFUL : m;       // al posto di 0 il valore precedente, cioe' 1 ms prima
}

// Secondi dall'accensione. millis() si azzera dopo 49 giorni, questo contatore no.
uint32_t uptimeS() {
  return (uint32_t)(esp_timer_get_time() / 1000000LL);
}

// Ora attuale in secondi Unix
uint32_t oraAttuale() {
  return oraBase + uptimeS();
}

void salvaStato() {
  noInterrupts();                         // evita che il pluviometro cambi il contatore durante la copia
  stato.scatti = scattiPioggia;
  interrupts();
  stato.ora = oraAttuale();
  Preferences p;
  p.begin("meteo_dati", false);
  p.putBytes("stato", &stato, sizeof(stato));   // se manca la corrente resta il valore precedente
  p.end();
  ultimoSalvataggioMs = millis();
}

// Limita le scritture per non consumare la flash: al massimo una al minuto se piove,
// altrimenti una ogni 10 minuti per ricordare l'ora.
void salvaStatoSeServe() {
  unsigned long passati = millis() - ultimoSalvataggioMs;
  if ((scattiPioggia != stato.scatti && passati >= 60000UL) || passati >= 600000UL) salvaStato();
}

// Da usare al posto di ESP.restart(): prima salva pioggia e ora.
void riavvia() {
  salvaStato();
  ESP.restart();
}

// Codice di controllo della misura, calcolato su tutti i byte tranne il campo crc
uint16_t improntaMisura(const MisuraSalvata& m) {
  return calcolaCRC16((const uint8_t*)&m, sizeof(m) - sizeof(m.crc));
}

// Riscrive la coda in un file nuovo che poi sostituisce il vecchio: se manca la corrente a meta', resta valido il vecchio.
// Serve a eliminare le misure piu' vecchie (daScartare) e a correggere l'ora di quelle fatte con l'ora stimata.
bool riscriviCoda(uint32_t daScartare, int32_t correzioneOra) {
  if (!codaPronta || !LittleFS.exists(CODA_FILE)) return true;
  File da = LittleFS.open(CODA_FILE, "r");
  File a  = LittleFS.open(CODA_TMP, "w");
  bool ok = da && a;
  uint32_t tenute = 0;
  MisuraSalvata m;
  while (ok && da.read((uint8_t*)&m, sizeof(m)) == sizeof(m)) {
    if (improntaMisura(m) != m.crc || m.seq <= stato.ultimaInviata) continue;   // rovinata o gia' consegnata
    if (daScartare > 0) { daScartare--; continue; }
    if (correzioneOra != 0 && m.seq >= primaSeqAvvio) {
      m.ora += correzioneOra;
      m.crc = improntaMisura(m);
    }
    ok = a.write((const uint8_t*)&m, sizeof(m)) == sizeof(m);
    tenute++;
  }
  if (da) da.close();
  if (a)  a.close();
  if (!ok || !LittleFS.rename(CODA_TMP, CODA_FILE)) {
    LittleFS.remove(CODA_TMP);
    DBG("Coda: riscrittura non riuscita\n");
    return false;
  }
  codaTesta    = 0;
  codaInAttesa = tenute;
  return true;
}

// Regola l'orologio con l'ora che il server manda in ogni risposta.
void sincronizzaOra(uint32_t oraServer) {
  if (oraServer < ORA_MINIMA) return;                  // ora assente o non valida: resta la stima
  uint32_t nuovaBase = oraServer - uptimeS();
  // La prima volta si corregge anche l'ora delle misure in coda fatte dopo l'accensione
  if (!oraCerta) {
    int32_t correzione = (int32_t)(nuovaBase - oraBase);
    if (codaInAttesa > 0 && stato.prossimaSeq > primaSeqAvvio) riscriviCoda(0, correzione);
    oraCerta = true;
    DBG("Ora ricevuta dal server (correzione di %ld s)\n", (long)correzione);
  }
  oraBase = nuovaBase;
}

// All'accensione rilegge lo stato e controlla la coda.
void caricaStato() {
  Preferences p;
  p.begin("meteo_dati", false);
  size_t n = p.getBytesLength("stato");
  // n puo' essere piu' piccolo se lo stato e' di un firmware precedente: i campi nuovi restano ai valori iniziali
  if (n > 0 && n <= sizeof(stato)) p.getBytes("stato", &stato, n);
  p.end();

  codaPronta = LittleFS.begin(true);                   // true = formatta il file system se non e' leggibile
  if (!codaPronta) DBG("ATTENZIONE: disco interno non disponibile, le misure non consegnate andranno perse\n");

  uint32_t ultimaSeq = 0, ultimaOra = 0;
  if (codaPronta && LittleFS.exists(CODA_FILE)) {
    File f = LittleFS.open(CODA_FILE, "r");
    MisuraSalvata m;
    uint32_t pos = 0, dimensione = f ? f.size() : 0;
    while (f && f.read((uint8_t*)&m, sizeof(m)) == sizeof(m)) {
      if (improntaMisura(m) == m.crc) {
        ultimaSeq = m.seq;
        ultimaOra = m.ora;
        if (m.seq > stato.ultimaInviata) {
          if (codaInAttesa == 0) codaTesta = pos;
          codaInAttesa++;
        }
      }
      pos += sizeof(m);
    }
    if (f) f.close();
    if (codaInAttesa == 0)              LittleFS.remove(CODA_FILE);
    else if (pos != dimensione)         riscriviCoda(0, 0);   // misura incompleta in fondo: va tolta, sfaserebbe le successive
  }
  // Se la corrente e' mancata tra la scrittura della misura e salvaStato(), quella pioggia e' gia' nella misura:
  // il contatore si azzera per non contarla due volte e l'ora riprende da li'.
  if (ultimaSeq >= stato.prossimaSeq) {
    stato.prossimaSeq = ultimaSeq + 1;
    stato.scatti = 0;
    stato.ultimaMisura = ultimaOra;
    if (stato.ora < ultimaOra) stato.ora = ultimaOra;
  }
  scattiPioggia = stato.scatti;
  oraBase       = stato.ora;                           // stima: ora dell'ultimo salvataggio
  primaSeqAvvio = stato.prossimaSeq;
  DBG("Misure da consegnare: %lu, scatti di pioggia salvati: %lu\n", (unsigned long)codaInAttesa, (unsigned long)stato.scatti);
}

// Aggiunge una misura in fondo al file. Restituisce false se non e' stato possibile salvarla.
bool aggiungiInCoda(const MisuraSalvata& m) {
  if (!codaPronta) return false;
  // Coda piena: si eliminano le 100 misure piu' vecchie
  if (codaInAttesa >= CODA_MASSIMA && !riscriviCoda(100, 0)) return false;
  File f = LittleFS.open(CODA_FILE, "a");
  if (!f) return false;
  size_t scritti = f.write((const uint8_t*)&m, sizeof(m));
  f.close();                                           // la misura e' al sicuro solo dopo la chiusura del file
  if (scritti != sizeof(m)) {
    riscriviCoda(0, 0);                                // toglie l'eventuale parte incompleta
    return false;
  }
  codaInAttesa++;
  return true;
}

// Legge la prima misura da consegnare, saltando quelle rovinate.
bool leggiPrimaInCoda(MisuraSalvata& m) {
  File f = LittleFS.open(CODA_FILE, "r");
  bool trovata = false;
  if (f && f.seek(codaTesta)) {
    while (!trovata && f.read((uint8_t*)&m, sizeof(m)) == sizeof(m)) {
      trovata = improntaMisura(m) == m.crc && m.seq > stato.ultimaInviata;
      if (!trovata) codaTesta += sizeof(m);
    }
  }
  if (f) f.close();
  if (!trovata) { codaInAttesa = 0; codaTesta = 0; LittleFS.remove(CODA_FILE); }
  return trovata;
}

// Il server ha confermato la misura: si toglie dalla coda.
void togliDallaCoda(const MisuraSalvata& m) {
  stato.ultimaInviata = m.seq;
  salvaStato();
  codaTesta += sizeof(m);
  if (codaInAttesa > 0) codaInAttesa--;
  if (codaInAttesa == 0) { codaTesta = 0; LittleFS.remove(CODA_FILE); }
}

// ==================== 4. GESTIONE LED RGB ====================
// Accende i tre colori indicati e spegne gli altri
void setLED(bool r, bool g, bool b) {
  digitalWrite(PIN_LED_R, r ? HIGH : LOW);
  digitalWrite(PIN_LED_G, g ? HIGH : LOW);
  digitalWrite(PIN_LED_B, b ? HIGH : LOW);
}

void lampeggiaLED(bool r, bool g, bool b, int volte, int durataMs) {
  for (int i = 0; i < volte; i++) {
    setLED(r, g, b);
    delay(durataMs);
    setLED(false, false, false);
    delay(durataMs);
  }
}

// ==================== 4b. WATCHDOG ====================
// Timer hardware che riavvia la scheda se il programma non da' segni di vita per WATCHDOG_MS.
// Il segnale parte:
//  - a ogni giro di loop(), in automatico dopo enableLoopWDT()
//  - prima delle operazioni lunghe ma con una durata massima, con feedLoopWDT(): invio, Wi-Fi, portale
// Non va messo in un ciclo che potrebbe non finire: il blocco non verrebbe rilevato.
void attivaWatchdog() {
  esp_task_wdt_config_t cfg = {};
  cfg.timeout_ms     = WATCHDOG_MS;     // tempo massimo senza segnale
  cfg.idle_core_mask = 1 << 0;          // sorveglia anche il core 0, usato dal Wi-Fi
  cfg.trigger_panic  = true;            // allo scadere riavvia, invece di scrivere solo un avviso

  // Il watchdog e' gia' avviato dal core Arduino con un limite di 5 secondi, quindi va riconfigurato.
  // Se non riesce non si attiva la sorveglianza: con 5 secondi la scheda si riavvierebbe di continuo.
  if (esp_task_wdt_reconfigure(&cfg) != ESP_OK) {
    DBG("Watchdog NON attivato: configurazione non riuscita\n");
    return;
  }
  enableLoopWDT();                      // sorveglia anche setup() e loop()
}

// ==================== 5. MEMORIA: CONFIGURAZIONE, IDENTITA', TASTO BOOT ====================
// MAC della scheda, scritto in fabbrica nel chip, nel formato AA:BB:CC:DD:EE:FF
String leggiMAC() {
  uint64_t m = ESP.getEfuseMac();
  char b[18];
  snprintf(b, sizeof(b), "%02X:%02X:%02X:%02X:%02X:%02X",
           (uint8_t)m, (uint8_t)(m >> 8), (uint8_t)(m >> 16),
           (uint8_t)(m >> 24), (uint8_t)(m >> 32), (uint8_t)(m >> 40));
  return String(b);
}

// Cancella tutti i valori di uno spazio della memoria NVS
void cancellaSpazio(const char* nome) {
  memoria.begin(nome, false);
  memoria.clear();
  memoria.end();
}

// Password del portale ricevuta con il caricamento via USB. Sta in uno spazio che il ripristino di fabbrica
// non cancella, perche' i firmware arrivati a distanza non la contengono.
String passwordDiFabbrica() {
  String nelCodice = AP_PASS_DEFAULT;
  memoria.begin("meteo_fab", false);
  String p = memoria.getString("ap_pass", "");
  if (nelCodice.length() >= 8 && p != nelCodice) {
    p = nelCodice;
    memoria.putString("ap_pass", p);
  }
  if (p.length() < 8) {   // se manca se ne crea una casuale: la rete non deve mai restare aperta
    p = String((unsigned long)esp_random()) + String((unsigned long)esp_random());
    memoria.putString("ap_pass", p);
    DBG("Password del portale non trovata, creata questa: %s\n", p.c_str());
  }
  memoria.end();
  return p;
}

void leggiWiFiSalvato(String& ssid, String& pass) {
  memoria.begin("meteo_wifi", false);
  ssid = memoria.getString("ssid", "");
  pass = memoria.getString("pass", "");
  memoria.end();
}

void caricaConfig() {
  String fabbrica = passwordDiFabbrica();
  memoria.begin("meteo_cfg", false);
  cfgUrl      = memoria.getString("url", "");
  cfgApiKey   = memoria.getString("key", "");
  cfgCaExtra  = memoria.getString("ca", "");
  cfgApPass   = memoria.getString("ap_pass", fabbrica);
  cfgMmScatto = memoria.getFloat("mm", MM_PER_SCATTO_DEFAULT);
  cfgHttpOk   = memoria.getBool("http_ok", false);
  memoria.end();
  // Valori non validi: si torna a quelli predefiniti
  if (cfgApPass.length() < 8) cfgApPass = fabbrica;
  if (!(cfgMmScatto >= 0.01 && cfgMmScatto <= 5.0)) cfgMmScatto = MM_PER_SCATTO_DEFAULT;
}

void caricaIdentita() {
  memoria.begin("meteo_staz", false);
  idStazione    = memoria.getUInt("id", 0);
  tokenStazione = memoria.getString("token", "");
  memoria.end();
  if (tokenStazione.length() < 16) { idStazione = 0; tokenStazione = ""; }   // senza token va registrata di nuovo
}

void salvaIdentita(uint32_t id, const String& token) {
  memoria.begin("meteo_staz", false);
  memoria.putUInt("id", id);
  memoria.putString("token", token);
  memoria.end();
  idStazione    = id;
  tokenStazione = token;
}

void dimenticaIdentita() {
  cancellaSpazio("meteo_staz");
  idStazione    = 0;
  tokenStazione = "";
}

bool connessioneSicura() {
  return cfgUrl.startsWith("https://");
}

// Accetta solo caratteri stampabili, senza spazi, virgolette, apici, barre rovesciate o parentesi angolari
bool testoPulito(const String& s) {
  for (unsigned int i = 0; i < s.length(); i++) {
    unsigned char c = (unsigned char)s[i];
    if (c <= 0x20 || c >= 0x7F || c == '"' || c == '\\' || c == '\'' || c == '<' || c == '>') return false;
  }
  return true;
}

bool urlValido(const String& u, bool httpConsentito) {
  if (u.length() < 12 || u.length() > 200 || !testoPulito(u)) return false;
  if (u.startsWith("https://")) return true;
  return httpConsentito && u.startsWith("http://");
}

// Il comando si decide al rilascio: 3 secondi = portale, 10 secondi = ripristino di fabbrica
void controllaTastoBootReset() {
  // true = premuto da troppo tempo: si ignora finche' non viene rilasciato
  static bool tastoBloccato = false;

  if (digitalRead(PIN_BOOT_RESET) != LOW) {   // LOW = premuto
    tastoBloccato = false;
    return;
  }
  if (tastoBloccato) return;

  unsigned long t0 = millis();
  unsigned long durata = 0;
  // Si aspetta il rilascio perche' un riavvio con il tasto premuto porta la scheda in modalita' download
  while (digitalRead(PIN_BOOT_RESET) == LOW) {
    durata = millis() - t0;
    if (durata >= TASTO_BLOCCATO_MS) {
      // Tasto incastrato o guasto: si esce senza fare niente, altrimenti la stazione resterebbe ferma qui
      // e al rilascio perderebbe Wi-Fi e chiave con un ripristino non voluto
      tastoBloccato = true;
      setLED(false, false, false);
      DBG("Tasto BOOT premuto da oltre 30 secondi: ignorato fino al rilascio\n");
      return;
    }
    if (durata >= 10000)     setLED(true, false, false);   // rosso: ripristino di fabbrica
    else if (durata >= 3000) setLED(true, false, true);    // viola: portale di configurazione
    delay(50);
  }
  setLED(false, false, false);
  if (durata >= 10000) {
    cancellaSpazio("meteo_wifi");
    cancellaSpazio("meteo_cfg");
    cancellaSpazio("meteo_staz");
    cancellaSpazio("meteo_dati");
    LittleFS.remove(CODA_FILE);
    lampeggiaLED(true, false, false, 10, 100);
    ESP.restart();                         // non riavvia(), che salverebbe di nuovo lo stato appena cancellato
  } else if (durata >= 3000) {
    memoria.begin("meteo_cfg", false);
    memoria.putBool("portale", true);      // letto al prossimo avvio
    memoria.end();
    lampeggiaLED(true, false, true, 6, 120);
    riavvia();
  }
}

// ==================== 6. PORTALE DI CONFIGURAZIONE (rete protetta da password) ====================
// Rende innocui i caratteri speciali dell'HTML. Va usata per ogni testo esterno inserito nella pagina,
// ad esempio i nomi delle reti Wi-Fi, che potrebbero contenere codice.
String htmlEsc(const String& s) {
  String o;
  for (unsigned int i = 0; i < s.length(); i++) {
    char c = s[i];
    if (c == '&')       o += "&amp;";
    else if (c == '<')  o += "&lt;";
    else if (c == '>')  o += "&gt;";
    else if (c == '"')  o += "&quot;";
    else if (c == '\'') o += "&#39;";
    else if ((unsigned char)c < 0x20) o += ' ';
    else o += c;
  }
  return o;
}

// Invia una pagina con le intestazioni di sicurezza: niente cache, niente iframe, nessuna risorsa esterna
void inviaPagina(int codice, const String& html) {
  serverAP.sendHeader("Cache-Control", "no-store");
  serverAP.sendHeader("X-Frame-Options", "DENY");
  serverAP.sendHeader("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; form-action 'self'");
  serverAP.send(codice, "text/html", html);
}

// Parte iniziale comune a tutte le pagine: intestazione HTML e stile
String testaPagina() {
  String h = "<!DOCTYPE html><html lang='it'><head><meta charset='UTF-8'>";
  h += "<meta name='viewport' content='width=device-width,initial-scale=1'>";
  h += "<title>Setup Stazione Meteo</title><style>";
  h += "body{font-family:system-ui,-apple-system,sans-serif;background:#0f172a;color:#f8fafc;margin:0;padding:16px;}";
  h += ".box{max-width:440px;margin:0 auto;background:#1e293b;padding:22px;border-radius:16px;border:1px solid #334155;}";
  h += "h2{margin:0 0 6px 0;color:#38bdf8;font-size:1.4rem;}h3{margin:20px 0 8px 0;font-size:1rem;color:#38bdf8;}";
  h += "p{margin:0 0 12px 0;color:#94a3b8;font-size:0.88rem;}";
  h += ".net-list{max-height:200px;overflow-y:auto;margin-bottom:14px;border:1px solid #334155;border-radius:10px;background:#0f172a;}";
  h += ".net-item{padding:11px 14px;border-bottom:1px solid #1e293b;display:flex;justify-content:space-between;cursor:pointer;}";
  h += ".net-rssi{font-size:0.8rem;color:#38bdf8;}";
  h += "label{display:block;font-size:0.82rem;color:#cbd5e1;margin-bottom:4px;font-weight:600;}";
  h += "input[type=text],input[type=password],input[type=url],textarea{width:100%;padding:11px;margin-bottom:12px;border-radius:10px;border:1px solid #475569;background:#0f172a;color:#fff;box-sizing:border-box;font-size:1rem;}";
  h += "textarea{height:90px;font-family:monospace;font-size:0.75rem;}";
  h += ".chk{display:flex;gap:8px;align-items:flex-start;margin-bottom:12px;font-weight:400;}";
  h += ".btn{width:100%;padding:14px;border-radius:10px;border:none;background:#38bdf8;color:#0f172a;font-weight:700;font-size:1rem;}";
  h += ".err{color:#fca5a5;}.ok{color:#22c55e;}";
  h += "</style></head><body><div class='box'>";
  return h;
}

// Pagina con il modulo di configurazione. Chiave e password gia' salvate non vengono mai mostrate.
void gestisciPaginaCaptivePortal() {
  ultimaAttivitaPortaleMs = millis();
  int n = WiFi.scanNetworks();
  if (n > 20) n = 20;

  memoria.begin("meteo_wifi", false);
  String ssidAttuale = memoria.getString("ssid", "");
  memoria.end();

  String html = testaPagina();
  html += "<h2>Stazione Meteo IoT</h2>";
  html += "<p>Codice stazione (MAC): <b>" + macStazione + "</b><br>Firmware " FW_COMPLETO " &middot; ";
  if (idStazione > 0) html += "registrata con ID " + String(idStazione);
  else                html += "non ancora registrata";
  html += "</p>";

  html += "<form method='POST' action='/salva' autocomplete='off'>";
  html += "<input type='hidden' name='csrf' value='" + csrfPortale + "'>";

  html += "<h3>1. Rete Wi-Fi</h3><div class='net-list'>";
  if (n <= 0) {
    html += "<div style='padding:14px;color:#94a3b8;'>Nessuna rete trovata. Ricarica la pagina.</div>";
  } else {
    for (int i = 0; i < n; i++) {
      String s = htmlEsc(WiFi.SSID(i));
      html += "<div class='net-item' data-s='" + s + "' onclick='selNet(this)'><span>" + s + "</span>";
      html += "<span class='net-rssi'>" + String(WiFi.RSSI(i)) + " dBm</span></div>";
    }
  }
  html += "</div>";
  html += "<label>Nome rete (SSID)</label>";
  html += "<input type='text' id='ssid_in' name='ssid' maxlength='32' required value='" + htmlEsc(ssidAttuale) + "'>";
  html += "<label>Password Wi-Fi</label>";
  html += "<input type='password' id='pass_in' name='pass' maxlength='63' placeholder='";
  html += (ssidAttuale.length() > 0) ? "lascia vuoto per non cambiarla" : "password della rete";
  html += "'>";

  html += "<h3>2. Server</h3>";
  html += "<label>Indirizzo a cui inviare i dati</label>";
  html += "<input type='url' name='url' maxlength='200' required placeholder='https://...' value='" + htmlEsc(cfgUrl) + "'>";
  html += "<label>Chiave di registrazione (API key, minimo 16 caratteri)</label>";
  html += "<input type='password' name='key' maxlength='128' placeholder='";
  html += (cfgApiKey.length() > 0) ? "gia' impostata: lascia vuoto per non cambiarla" : "la stessa impostata sul server";
  html += "'>";
  html += "<label class='chk'><input type='checkbox' name='http_ok' value='1'";
  html += cfgHttpOk ? " checked" : "";
  html += "><span>Consenti indirizzo http:// NON cifrato (solo per prove: chiave e dati sono leggibili in rete)</span></label>";

  html += "<h3>3. Avanzate</h3>";
  html += "<label>Pluviometro: mm di pioggia per scatto</label>";
  html += "<input type='text' name='mm' maxlength='8' value='" + String(cfgMmScatto, 4) + "'>";
  html += "<label>Certificato CA personalizzato (PEM) - facoltativo</label>";
  html += "<textarea name='ca' maxlength='3500' placeholder='";
  html += (cfgCaExtra.length() > 0) ? "CA personalizzata gia' impostata: lascia vuoto per non cambiarla"
                                    : "Serve solo se il server usa una CA non comune. Se la imposti, la stazione si fida SOLO di questa.";
  html += "'></textarea>";
  if (cfgCaExtra.length() > 0) {
    html += "<label class='chk'><input type='checkbox' name='ca_rm' value='1'><span>Rimuovi la CA personalizzata</span></label>";
  }
  html += "<label>Nuova password di questa rete di configurazione</label>";
  html += "<input type='password' name='ap_pass' maxlength='63' placeholder='lascia vuoto per non cambiarla (min. 8)'>";

  html += "<button type='submit' class='btn'>Salva e riavvia</button></form></div>";
  html += "<script>function selNet(e){document.getElementById('ssid_in').value=e.dataset.s;document.getElementById('pass_in').focus();}</script>";
  html += "</body></html>";
  inviaPagina(200, html);
}

// Controlla i dati del modulo, li salva e riavvia. Se ce n'e' uno sbagliato non salva niente.
void gestisciSalvataggio() {
  ultimaAttivitaPortaleMs = millis();
  // Il codice csrf dimostra che il modulo arriva dalla pagina di questa sessione
  if (csrfPortale.length() == 0 || serverAP.arg("csrf") != csrfPortale) {
    inviaPagina(403, testaPagina() + "<h2 class='err'>Richiesta non valida</h2><p>Ricarica la pagina di configurazione.</p></div></body></html>");
    return;
  }

  String ssid = serverAP.arg("ssid");   ssid.trim();
  String pass = serverAP.arg("pass");
  String url  = serverAP.arg("url");    url.trim();
  String key  = serverAP.arg("key");    key.trim();
  String mmS  = serverAP.arg("mm");     mmS.trim();  mmS.replace(",", ".");
  String ca   = serverAP.arg("ca");     ca.trim();
  String apP  = serverAP.arg("ap_pass");
  bool httpOk = serverAP.arg("http_ok") == "1";
  bool caRm   = serverAP.arg("ca_rm") == "1";

  memoria.begin("meteo_wifi", false);
  String ssidVecchio = memoria.getString("ssid", "");
  String passVecchia = memoria.getString("pass", "");
  memoria.end();

  String errori = "";
  if (ssid.length() < 1 || ssid.length() > 32) errori += "<li>Nome della rete Wi-Fi mancante o troppo lungo.</li>";
  if (pass.length() == 0 && ssid == ssidVecchio) pass = passVecchia;          // campo vuoto = password invariata
  if (pass.length() > 0 && (pass.length() < 8 || pass.length() > 63)) errori += "<li>La password Wi-Fi deve avere da 8 a 63 caratteri.</li>";
  if (!urlValido(url, httpOk)) {
    errori += url.startsWith("http://") ? "<li>Indirizzo http:// non cifrato: usa https:// oppure spunta la casella per le prove.</li>"
                                        : "<li>Indirizzo del server non valido: deve iniziare con https://</li>";
  }
  if (key.length() == 0) key = cfgApiKey;                                       // campo vuoto = chiave invariata
  if (key.length() < 16 || key.length() > 128 || !testoPulito(key)) errori += "<li>La chiave di registrazione deve avere da 16 a 128 caratteri, senza spazi o virgolette.</li>";
  float mm = mmS.toFloat();
  if (!(mm >= 0.01 && mm <= 5.0)) errori += "<li>I mm per scatto devono essere tra 0.01 e 5.</li>";
  if (ca.length() > 0 && (ca.length() > 3500 || ca.indexOf("-----BEGIN CERTIFICATE-----") != 0 || ca.indexOf("-----END CERTIFICATE-----") == -1))
    errori += "<li>Il certificato CA non e' in formato PEM.</li>";
  if (apP.length() > 0 && (apP.length() < 8 || apP.length() > 63)) errori += "<li>La password di configurazione deve avere da 8 a 63 caratteri.</li>";

  if (errori.length() > 0) {
    inviaPagina(400, testaPagina() + "<h2 class='err'>Dati non salvati</h2><ul class='err'>" + errori +
                     "</ul><p>Torna indietro e correggi.</p></div></body></html>");
    return;
  }

  bool serverCambiato = (url != cfgUrl);

  memoria.begin("meteo_wifi", false);
  memoria.putString("ssid", ssid);
  memoria.putString("pass", pass);
  memoria.end();

  memoria.begin("meteo_cfg", false);
  memoria.putString("url", url);
  memoria.putString("key", key);
  memoria.putFloat("mm", mm);
  memoria.putBool("http_ok", httpOk);
  if (caRm)                 memoria.putString("ca", "");
  else if (ca.length() > 0) memoria.putString("ca", ca);
  if (apP.length() > 0)     memoria.putString("ap_pass", apP);
  memoria.putBool("portale", false);
  memoria.end();

  // Id e token valgono solo per il server che li ha assegnati: non vanno mandati a un altro
  if (serverCambiato) dimenticaIdentita();

  String ok = testaPagina() + "<h2 class='ok'>Configurazione salvata</h2><p>La stazione si riavvia e si collega alla rete <b>" +
              htmlEsc(ssid) + "</b>.<br>Lampeggio blu = collegamento in corso, 2 lampeggi verdi = collegata.</p></div></body></html>";
  inviaPagina(200, ok);
  delay(1500);
  riavvia();
}

bool lavoriSenzaRete();   // definita nella sezione 11

// Apre la rete Wi-Fi di configurazione e serve la pagina finche' non viene salvata o scade il tempo.
// Finisce sempre con un riavvio.
void avviaCaptivePortal() {
  WiFi.disconnect(true);
  delay(200);
  WiFi.mode(WIFI_AP_STA);

  // Codice csrf, diverso a ogni apertura del portale
  char b[17];
  snprintf(b, sizeof(b), "%08lx%08lx", (unsigned long)esp_random(), (unsigned long)esp_random());
  csrfPortale = String(b);

  // Richiesta esaudita: al prossimo avvio il portale non si riapre da solo
  memoria.begin("meteo_cfg", false);
  memoria.putBool("portale", false);
  memoria.end();

  IPAddress apIP(192, 168, 4, 1);
  WiFi.softAPConfig(apIP, apIP, IPAddress(255, 255, 255, 0));
  // Rete protetta WPA2, un solo dispositivo alla volta. Il nome finisce con le ultime 4 cifre del MAC.
  String nomeAP = "Stazione_Meteo_" + macStazione.substring(12, 14) + macStazione.substring(15, 17);
  WiFi.softAP(nomeAP.c_str(), cfgApPass.c_str(), 1, 0, 1);
  delay(300);
  WiFi.setTxPower(WIFI_POWER_11dBm);

  // Ogni nome cercato dal telefono porta alla scheda, cosi' il portale si apre da solo
  dnsServer.setErrorReplyCode(DNSReplyCode::NoError);
  dnsServer.start(53, "*", apIP);

  setLED(false, true, true); // ciano fisso: portale aperto

  // Indirizzi con cui i vari sistemi controllano se la rete ha accesso a internet
  serverAP.on("/", HTTP_GET, gestisciPaginaCaptivePortal);
  serverAP.on("/generate_204", HTTP_GET, gestisciPaginaCaptivePortal);        // Android
  serverAP.on("/gen_204", HTTP_GET, gestisciPaginaCaptivePortal);             // Android
  serverAP.on("/hotspot-detect.html", HTTP_GET, gestisciPaginaCaptivePortal); // Apple
  serverAP.on("/canonical.html", HTTP_GET, gestisciPaginaCaptivePortal);      // Firefox
  serverAP.on("/ncsi.txt", HTTP_GET, gestisciPaginaCaptivePortal);            // Windows
  serverAP.on("/connecttest.txt", HTTP_GET, gestisciPaginaCaptivePortal);     // Windows 10/11
  serverAP.on("/salva", HTTP_POST, gestisciSalvataggio);
  serverAP.onNotFound(gestisciPaginaCaptivePortal);
  serverAP.begin();

  ultimaAttivitaPortaleMs = millis();
  while (millis() - ultimaAttivitaPortaleMs < PORTALE_INATTIVITA_MS) {
    feedLoopWDT();   // il portale puo' restare aperto piu' del limite del watchdog
    dnsServer.processNextRequest();
    serverAP.handleClient();
    controllaTastoBootReset();
    if (lavoriSenzaRete()) setLED(false, true, true);   // le misure continuano anche qui; poi torna il ciano
    delay(5);
  }
  riavvia();
}

// ==================== 7. CONNESSIONE WI-FI ====================
// Prova a collegarsi per 18 secondi. Protocollo e potenza sono ridotti per limitare i picchi di corrente:
// con un alimentatore da 5 V debole la tensione scende e la scheda si riavvia o perde la rete.
bool connettiAlWiFiSalvato(const String& ssid, const String& pass) {
  feedLoopWDT();
  WiFi.disconnect(true);
  delay(200);
  WiFi.mode(WIFI_STA);
  WiFi.setSleep(false);   // il risparmio energetico della radio faceva cadere la connessione

  // Solo 802.11 b/g, che richiede meno corrente
  esp_wifi_set_protocol(WIFI_IF_STA, WIFI_PROTOCOL_11B | WIFI_PROTOCOL_11G);

  WiFi.begin(ssid.c_str(), pass.c_str());
  delay(100);
  WiFi.setTxPower(WIFI_POWER_11dBm);

  unsigned long t0 = millis();
  while (WiFi.status() != WL_CONNECTED && millis() - t0 < 18000) {
    controllaTastoBootReset();
    lampeggiaLED(false, false, true, 1, 150); // blu veloce: collegamento in corso
  }

  return (WiFi.status() == WL_CONNECTED);
}

// ==================== 8. LETTURA DELLA SONDA DEL SUOLO (MODBUS RTU) ====================
// CRC16 del protocollo Modbus, usato anche per controllare le misure salvate
uint16_t calcolaCRC16(const uint8_t *buffer, uint8_t length) {
  uint16_t crc = 0xFFFF;
  for (uint8_t pos = 0; pos < length; pos++) {
    crc ^= (uint16_t)buffer[pos];
    for (int i = 8; i != 0; i--) {
      if ((crc & 0x0001) != 0) { crc >>= 1; crc ^= 0xA001; }
      else crc >>= 1;
    }
  }
  return crc;
}

uint32_t baudSensore = 4800;   // ultima velocita' che ha funzionato (4800 o 9600)

// Legge i 7 registri della sonda. Restituisce false se non risponde o se il CRC e' errato.
bool interrogaModbus(uint32_t baud, int16_t *risultati) {
  Serial2.updateBaudRate(baud);
  delay(20);
  while (Serial2.available()) Serial2.read();   // elimina i byte rimasti da prima

  // Richiesta: dispositivo 1, funzione 3 (lettura), dal registro 0, 7 registri, CRC
  uint8_t frame[8] = {0x01, 0x03, 0x00, 0x00, 0x00, 0x07, 0, 0};
  uint16_t crc = calcolaCRC16(frame, 6);
  frame[6] = crc & 0xFF;
  frame[7] = crc >> 8;

  // RS485 usa gli stessi fili nei due sensi: DERE alto = trasmissione, basso = ricezione
  digitalWrite(PIN_RS485_DERE, HIGH);
  delayMicroseconds(300);
  Serial2.write(frame, 8);
  Serial2.flush();                              // aspetta che i byte siano partiti
  delayMicroseconds(1000);
  digitalWrite(PIN_RS485_DERE, LOW);

  // Risposta di 19 byte: 3 di intestazione, 14 di dati, 2 di CRC. Attesa massima 300 ms
  uint8_t rx[40];
  int n = 0;
  unsigned long t0 = millis();
  while (millis() - t0 < 300 && n < 40) {
    while (Serial2.available() && n < 40) rx[n++] = Serial2.read();
    if (n >= 19) {
      delay(5);
      while (Serial2.available() && n < 40) rx[n++] = Serial2.read();
      break;
    }
    delay(1);
  }
  DBG("RS485 a %lu baud: %d byte ricevuti\n", (unsigned long)baud, n);

  // L'intestazione 01 03 0E si cerca in tutto il buffer, perche' i disturbi possono aggiungere byte all'inizio
  for (int i = 0; i + 19 <= n; i++) {
    if (rx[i] == 0x01 && rx[i + 1] == 0x03 && rx[i + 2] == 0x0E) {
      uint16_t crcRic = ((uint16_t)rx[i + 18] << 8) | rx[i + 17];
      if (calcolaCRC16(rx + i, 17) == crcRic) {
        for (int j = 0; j < 7; j++) {
          risultati[j] = (int16_t)(((uint16_t)rx[i + 3 + j * 2] << 8) | rx[i + 4 + j * 2]);
        }
        return true;
      }
      DBG("CRC errato\n");
    }
  }
  return false;
}

// Valore centrale fra tre: esclude una lettura isolata sbagliata
int16_t mediana3(int16_t a, int16_t b, int16_t c) {
  if ((a >= b && a <= c) || (a <= b && a >= c)) return a;
  if ((b >= a && b <= c) || (b <= a && b >= c)) return b;
  return c;
}

// Raccoglie fino a 3 letture valide in 5 tentativi e le unisce in un solo risultato
DatiSuolo leggiSensoreNPK() {
  DatiSuolo d = {0, 0, 0, 0, 0, 0, 0, false, false};
  int16_t camp[3][7];
  int ok = 0;

  for (int t = 0; t < 5 && ok < 3; t++) {
    int16_t r[7];
    bool good = interrogaModbus(baudSensore, r);
    if (!good) {
      // Nessuna risposta: si prova l'altra velocita'
      uint32_t alt = (baudSensore == 4800) ? 9600 : 4800;
      if (interrogaModbus(alt, r)) { baudSensore = alt; good = true; }
    }
    if (good) { memcpy(camp[ok], r, sizeof(r)); ok++; }
    else if (ok == 0 && t >= 1) break;   // due tentativi a vuoto: la sonda non risponde
    delay(150);
  }
  if (ok == 0) { DBG("NPK: nessuna risposta\n"); return d; }

  int16_t m[7];
  for (int i = 0; i < 7; i++) {
    if (ok == 1)      m[i] = camp[0][i];
    else if (ok == 2) m[i] = (camp[0][i] + camp[1][i]) / 2;
    else              m[i] = mediana3(camp[0][i], camp[1][i], camp[2][i]);
  }
  DBG("REG grezzi: umid=%d temp=%d ec=%d ph=%d N=%d P=%d K=%d (campioni validi: %d)\n",
      m[0], m[1], m[2], m[3], m[4], m[5], m[6], ok);

  // Umidita' o EC fuori scala: si scarta tutta la lettura
  if (m[0] < 0 || m[0] > 1000 || m[2] < 0 || m[2] > 20000) { DBG("NPK: valori fuori scala\n"); return d; }

  d.umidita       = m[0] / 10.0;
  d.temperatura   = m[1] / 10.0;
  d.conducibilita = lround(m[2] * EC_FATTORE);   // es. 1407 -> 971
  d.ph            = m[3] / PH_DIVISORE;
  d.azoto         = m[4];
  d.fosforo       = m[5];
  d.potassio      = m[6];
  d.valido        = true;
  // In terreno asciutto (o in aria) il pH della sonda non ha significato, quindi non viene inviato
  d.phAffidabile  = (d.umidita >= 15.0 && d.ph >= 3.0 && d.ph <= 11.0);
  return d;
}

// ==================== 9. COMUNICAZIONE COL SERVER ====================
// Lettura delle risposte JSON senza una libreria: bastano pochi valori, tutti al primo livello.
// Restituisce la posizione in cui inizia il valore della chiave, -1 se la chiave non c'e'.
int posValoreJSON(const String& json, const String& chiave) {
  String k = "\"" + chiave + "\"";
  int len = json.length();
  int da = 0;
  while (true) {
    int p = json.indexOf(k, da);
    if (p == -1) return -1;
    int q = p + k.length();
    while (q < len && isspace((unsigned char)json[q])) q++;
    if (q < len && json[q] == ':') {
      q++;
      while (q < len && isspace((unsigned char)json[q])) q++;
      return q;
    }
    da = p + 1;
  }
}

bool haChiaveJSON(const String& json, const String& chiave) {
  return posValoreJSON(json, chiave) != -1;
}

// Restituisce il testo tra virgolette, vuoto se la chiave manca
String estraiStringaJSON(const String& json, const String& chiave) {
  int p = posValoreJSON(json, chiave);
  int len = json.length();
  if (p == -1 || p >= len || json[p] != '"') return "";
  String out;
  for (int i = p + 1; i < len; i++) {
    char c = json[i];
    if (c == '\\' && i + 1 < len) { out += json[++i]; continue; }
    if (c == '"') return out;
    out += c;
  }
  return "";
}

// Se la chiave manca restituisce false: per distinguere i due casi c'e' haChiaveJSON
bool estraiBoolJSON(const String& json, const String& chiave) {
  int p = posValoreJSON(json, chiave);
  return p != -1 && json.startsWith("true", p);
}

// Restituisce 0 se la chiave manca o il numero e' negativo
unsigned long estraiNumeroJSON(const String& json, const String& chiave) {
  int p = posValoreJSON(json, chiave);
  if (p == -1) return 0;
  if (json[p] == '"') p++;            // accetta anche "12" tra virgolette
  long v = json.substring(p).toInt();
  return v > 0 ? (unsigned long)v : 0;
}

// Prepara un testo (es. il nome della rete) da inserire in una stringa JSON
String jsonEsc(const String& s) {
  String o;
  for (unsigned int i = 0; i < s.length(); i++) {
    char c = s[i];
    if (c == '"' || c == '\\') { o += '\\'; o += c; }
    else if ((unsigned char)c < 0x20) o += ' ';
    else if ((unsigned char)c >= 0x80) o += '?';   // un accento non in UTF-8 renderebbe illeggibile il pacchetto
    else o += c;
  }
  return o;
}

// Coppia "nome":valore, con null se il sensore non ha risposto
String campo(const char* nome, float v, int dec, bool ok) {
  return String("\"") + nome + "\":" + (ok ? String(v, dec) : String("null"));
}

// Parte comune a tutti i pacchetti, senza la graffa di chiusura.
// La chiave di registrazione si invia solo per registrarsi, gli altri pacchetti usano id e token.
String intestazioneJSON(const char* tipo, bool registrazione) {
  String s = String("{\"tipo\":\"") + tipo + "\"";
  s += ",\"mac\":\"" + macStazione + "\"";
  if (registrazione) {
    s += ",\"api_key\":\"" + jsonEsc(cfgApiKey) + "\"";
  } else {
    s += ",\"id_stazione\":" + String(idStazione);
    s += ",\"token\":\"" + jsonEsc(tokenStazione) + "\"";
  }
  s += ",\"fw\":\"" FW_COMPLETO "\"";
  s += ",\"uptime_s\":" + String((unsigned long)uptimeS());
  if (oraCerta) s += ",\"ts\":" + String((unsigned long)oraAttuale());   // ora di invio
  s += ",\"rssi\":" + String(WiFi.RSSI());
  return s;
}

String campiRete() {
  return ",\"ip\":\"" + WiFi.localIP().toString() + "\",\"ssid\":\"" + jsonEsc(WiFi.SSID()) + "\"";
}

// Dati per capire a distanza i problemi di una stazione (il server li scrive nei log)
String campiDiagnosi() {
  const char* causa;
  switch (esp_reset_reason()) {
    case ESP_RST_POWERON:  causa = "corrente";     break;   // accensione o ritorno della corrente
    case ESP_RST_SW:       causa = "programmato";  break;   // riavvia()
    case ESP_RST_PANIC:    causa = "errore";       break;   // errore grave del programma
    case ESP_RST_TASK_WDT:
    case ESP_RST_INT_WDT:
    case ESP_RST_WDT:      causa = "watchdog";     break;   // programma bloccato
    case ESP_RST_BROWNOUT: causa = "tensione";     break;   // alimentazione insufficiente
    default:               causa = "altro";        break;
  }
  return String(",\"causa_riavvio\":\"") + causa + "\",\"memoria_minima\":" + String((unsigned long)ESP.getMinFreeHeap()) +
         ",\"misure_in_attesa\":" + String((unsigned long)codaInAttesa);
}

// Prepara il collegamento verso cfgUrl. Restituisce false se l'indirizzo non e' valido o http non e' consentito.
bool apriConnessione(HTTPClient& http, WiFiClientSecure& clienteTLS, WiFiClient& clienteChiaro) {
  if (connessioneSicura()) {
    clienteTLS.setCACert(cfgCaExtra.length() > 0 ? cfgCaExtra.c_str() : CA_RADICE);
    if (!http.begin(clienteTLS, cfgUrl)) return false;
  } else {
    if (!cfgHttpOk || !cfgUrl.startsWith("http://")) return false;   // http solo con il consenso dato nel portale
    if (!http.begin(clienteChiaro, cfgUrl)) return false;
  }
  http.addHeader("Content-Type", "application/json");
  return true;
}

// Invia un JSON al server e restituisce il codice HTTP. Con https il certificato viene verificato prima dell'invio.
// Un codice negativo indica un collegamento non riuscito, anche per un certificato non riconosciuto.
int postJSON(const String& corpo, String& risposta, uint16_t timeoutMs) {
  feedLoopWDT();     // nello stesso giro di loop possono esserci piu' invii: ognuno ha i suoi 4 minuti
  risposta = "";
  WiFiClientSecure clienteTLS;
  WiFiClient       clienteChiaro;
  HTTPClient http;
  if (!apriConnessione(http, clienteTLS, clienteChiaro)) return -100;
  http.setTimeout(timeoutMs);
  int codice = http.POST(corpo);
  if (codice > 0) ultimaRispostaMs = millis();   // qualunque risposta dimostra che la rete funziona
  if (codice > 0 && http.getSize() <= RISPOSTA_MAX) {
    risposta = http.getString();
    if ((int)risposta.length() > RISPOSTA_MAX) risposta = "";
  }
  http.end();
  return codice;
}

// Invia il MAC e la chiave di registrazione, riceve e salva id e token.
bool registraStazione() {
  String corpo = intestazioneJSON("registrazione", true);
  corpo += String(",\"modello\":\"") + ESP.getChipModel() + "\"";
  corpo += ",\"sensori\":[\"dht11\",\"suolo_7in1\",\"pluviometro\"]";
  corpo += ",\"mm_per_scatto\":" + String(cfgMmScatto, 4);
  corpo += campiRete();
  corpo += "}";

  String risposta;
  int codice = postJSON(corpo, risposta, 8000);
  DBG("Registrazione %s -> HTTP %d\n", macStazione.c_str(), codice);
  if (codice != 200) return false;

  unsigned long id = estraiNumeroJSON(risposta, "id_stazione");
  String token     = estraiStringaJSON(risposta, "token");
  if (id == 0 || token.length() < 16 || token.length() > 128) {
    DBG("Registrazione rifiutata: il server deve restituire id_stazione e un token di almeno 16 caratteri\n");
    return false;
  }
  if (idStazione == 0) stato.attivo = false;   // stazione nuova: nessuna misura finche' non viene attivata dal sito
  salvaIdentita((uint32_t)id, token);
  daRegistrare = false;
  DBG("Stazione registrata con ID %lu\n", id);
  return true;
}

// Esegue i comandi contenuti nella risposta a heartbeat e dati
void elaboraOrdiniServer(const String& risposta) {
  // Stazione non riconosciuta: va registrata di nuovo. Id e token attuali non si cancellano, perche' se la
  // registrazione viene rifiutata (es. chiave cambiata sul sito) sono l'unico modo per rientrare.
  if (estraiBoolJSON(risposta, "registrazione_richiesta")) {
    if (!daRegistrare) {
      DBG("Il server chiede una nuova registrazione\n");
      daRegistrare = true;
      ultimoTentativoRegMs = 0;
    }
    return;
  }
  sincronizzaOra(estraiNumeroJSON(risposta, "ora"));
  if (estraiBoolJSON(risposta, "forza_reboot")) {
    lampeggiaLED(true, false, true, 5, 100);
    riavvia();
  }
  // Se la chiave manca lo stato non cambia: una risposta incompleta non deve mettere in pausa la stazione
  StatoSalvato prima = stato;
  if (haChiaveJSON(risposta, "attivo")) {
    stato.attivo = estraiBoolJSON(risposta, "attivo");
  }
  unsigned long nuovoInt = estraiNumeroJSON(risposta, "intervallo_ms");
  if (nuovoInt >= 5000 && nuovoInt <= 86400000UL) stato.intervalloMs = nuovoInt;
  unsigned long nuovoHb = estraiNumeroJSON(risposta, "heartbeat_ms");
  if (nuovoHb >= 5000 && nuovoHb <= 3600000UL) stato.heartbeatMs = nuovoHb;
  // Si salvano per averli anche dopo un riavvio senza rete, ma solo se sono cambiati
  if (stato.attivo != prima.attivo || stato.intervalloMs != prima.intervalloMs || stato.heartbeatMs != prima.heartbeatMs) salvaStato();

  if (estraiBoolJSON(risposta, "forza_lettura")) {
    forzaLetturaImmediata = true;
  }
  if (estraiBoolJSON(risposta, "reset_pioggia")) {
    noInterrupts();
    scattiPioggia = 0;
    interrupts();
    salvaStato();
  }
  // Aggiornamento disponibile: lo installa aggiornaSeRichiesto()
  if (haChiaveJSON(risposta, "agg_build")) {
    aggiornamento.build      = estraiNumeroJSON(risposta, "agg_build");
    aggiornamento.byteTotali = estraiNumeroJSON(risposta, "agg_byte");
    aggiornamento.sha256     = estraiStringaJSON(risposta, "agg_sha256");
    aggiornamento.firma      = estraiStringaJSON(risposta, "agg_firma");
  }

  // Il cambio di rete a distanza si accetta solo su https:
  // in http chiunque si trovi sulla stessa rete potrebbe inviare un comando falso
  String nSSID = estraiStringaJSON(risposta, "nuovo_ssid");
  String nPass = estraiStringaJSON(risposta, "nuova_pass");
  if (nSSID.length() > 0 && !connessioneSicura()) {
    DBG("Cambio Wi-Fi da remoto ignorato: il collegamento non e' https\n");
    return;
  }
  if (nSSID.length() > 0 && nSSID.length() <= 32 && (nPass.length() == 0 || (nPass.length() >= 8 && nPass.length() <= 63))) {
    String vecchioSSID, vecchiaPass;
    leggiWiFiSalvato(vecchioSSID, vecchiaPass);

    // La rete nuova si salva solo se da li' si raggiunge il server: un errore di battitura
    // o una rete senza internet renderebbero la stazione irraggiungibile
    bool raggiunto = false;
    if (connettiAlWiFiSalvato(nSSID, nPass)) {
      for (int i = 0; i < 3 && !raggiunto; i++) {
        if (i > 0) delay(5000);
        String r;
        raggiunto = postJSON(intestazioneJSON("heartbeat", false) + campiRete() + "}", r, 8000) == 200;
        if (raggiunto && estraiBoolJSON(r, "forza_lettura")) forzaLetturaImmediata = true;   // il server lo invia una volta sola
      }
    }
    if (raggiunto) {
      memoria.begin("meteo_wifi", false);
      memoria.putString("ssid", nSSID);
      memoria.putString("pass", nPass);
      memoria.end();
      lampeggiaLED(false, true, false, 4, 150);
    } else {
      lampeggiaLED(true, false, false, 5, 150);
      connettiAlWiFiSalvato(vecchioSSID, vecchiaPass);
    }
    setLED(false, false, false);
  }
}

// ==================== 9b. MISURE: LETTURA, SALVATAGGIO, CONSEGNA ====================
// Percorso di ogni misura: sensori -> coda in memoria -> server -> eliminata dalla coda.
// Senza rete resta nella coda e viene inviata piu' tardi, con la sua ora originale.

// Legge tutti i sensori. Numero, ora, pioggia e CRC li aggiunge misuraSeDovuta().
MisuraSalvata leggiSensori() {
  MisuraSalvata m = {};
  setLED(true, true, false); // giallo fisso: lettura dei sensori
  delay(250);

  // DHT11: fino a 3 tentativi, a distanza di 2,1 secondi
  // (prima di 2 secondi la libreria restituirebbe di nuovo la lettura precedente)
  for (int i = 0; i < 3 && !m.dhtOk; i++) {
    if (i > 0) delay(2100);
    m.tempAria = dht.readTemperature();
    m.umidAria = dht.readHumidity();
    m.dhtOk = !isnan(m.tempAria) && !isnan(m.umidAria);
  }
  DBG("DHT11: %s T=%.1f U=%.1f\n", m.dhtOk ? "ok" : "ERRORE", (double)m.tempAria, (double)m.umidAria);

  DatiSuolo suolo = leggiSensoreNPK();
  if (!suolo.valido) lampeggiaLED(true, false, false, 3, 500); // rosso lento: la sonda del suolo non risponde
  m.npkOk     = suolo.valido;
  m.phOk      = suolo.valido && suolo.phAffidabile;
  m.tempSuolo = suolo.temperatura;
  m.umidSuolo = suolo.umidita;
  m.phSuolo   = suolo.ph;
  m.ecSuolo   = suolo.conducibilita;
  m.azoto     = suolo.azoto;
  m.fosforo   = suolo.fosforo;
  m.potassio  = suolo.potassio;
  setLED(false, false, false);
  return m;
}

// Invia una misura e restituisce il codice HTTP: 200 = ricevuta dal server
int inviaMisura(const MisuraSalvata& m) {
  setLED(true, false, true); // viola fisso: invio in corso
  String payload = intestazioneJSON("dati", false) + ",";
  // Ora della misura, non dell'invio. Se non e' valida si omette e il server usa la propria.
  if (m.ora >= ORA_MINIMA) payload += "\"ts_misura\":" + String((unsigned long)m.ora) + ",";
  payload += campo("temp_aria",  m.tempAria,  1, m.dhtOk) + ",";
  payload += campo("umid_aria",  m.umidAria,  1, m.dhtOk) + ",";
  payload += campo("temp_suolo", m.tempSuolo, 1, m.npkOk) + ",";
  payload += campo("umid_suolo", m.umidSuolo, 1, m.npkOk) + ",";
  payload += campo("ec_suolo",   m.ecSuolo,   0, m.npkOk) + ",";
  payload += campo("ph_suolo",   m.phSuolo,   2, m.phOk) + ",";
  payload += campo("azoto",      m.azoto,     0, m.npkOk) + ",";
  payload += campo("fosforo",    m.fosforo,   0, m.npkOk) + ",";
  payload += campo("potassio",   m.potassio,  0, m.npkOk) + ",";
  payload += "\"pioggia_mm\":" + String(m.scatti * cfgMmScatto, 4) + ",";
  payload += "\"scatti\":" + String((unsigned long)m.scatti) + ",";
  payload += "\"dht_ok\":" + String(m.dhtOk ? "true" : "false") + ",";
  payload += "\"npk_ok\":" + String(m.npkOk ? "true" : "false") + ",";
  payload += "\"forzata\":" + String(m.forzata ? "true" : "false");   // true = richiesta con "Misura ora"
  payload += "}";

  String risposta;
  int codice = postJSON(payload, risposta, 8000);
  DBG("Invio misura %lu -> HTTP %d (in attesa: %lu)\n", (unsigned long)m.seq, codice, (unsigned long)codaInAttesa);
  serverOk = (codice == 200);
  if (serverOk) lampeggiaLED(false, true, false, 3, 100);   // 3 verdi: ricevuta
  else          lampeggiaLED(true, false, false, 8, 120);   // rosso veloce: invio non riuscito
  rispostaServer = risposta;                                // i comandi si eseguono dopo aver aggiornato la coda
  return codice;
}

// true se e' il momento di fare una misura
bool misuraDovuta() {
#ifdef CALIBRAZIONE
  forzaLetturaImmediata = false;                            // in calibrazione non si salvano misure nel database
  return false;
#endif
  if (idStazione == 0) return false;                        // non ancora registrata
  if (forzaLetturaImmediata) return true;                   // richiesta con "Misura ora", anche se in pausa
  if (!stato.attivo) return false;                          // stazione in pausa
  uint32_t ora = oraAttuale();
  // Si confronta l'ora e non il tempo di accensione, cosi' un riavvio non fa ripartire l'attesa da zero.
  // La prima condizione copre il caso di un orologio tornato indietro.
  return ora < stato.ultimaMisura || ora - stato.ultimaMisura >= stato.intervalloMs / 1000;
}

// Se e' il momento, legge i sensori e salva la misura nella coda. Funziona anche senza rete.
bool misuraSeDovuta() {
  if (!misuraDovuta()) return false;
  bool forzata = forzaLetturaImmediata;
  forzaLetturaImmediata = false;

  MisuraSalvata m = leggiSensori();
  m.forzata = forzata;
  m.seq     = stato.prossimaSeq++;
  m.ora     = oraAttuale();
  stato.ultimaMisura = m.ora;
  noInterrupts();
  m.scatti = scattiPioggia;
  interrupts();
  m.crc = improntaMisura(m);                                // per ultimo, perche' copre tutti gli altri campi

  bool alSicuro = aggiungiInCoda(m);
  if (!alSicuro && WiFi.status() == WL_CONNECTED) {         // memoria non disponibile: si prova a inviarla subito
    alSicuro = inviaMisura(m) == 200;
    elaboraOrdiniServer(rispostaServer);
  }
  // La pioggia ora e' nella misura: si sottrae invece di azzerare, per non perdere gli scatti arrivati nel frattempo
  if (alSicuro) {
    noInterrupts();
    scattiPioggia -= m.scatti;
    interrupts();
  }
  salvaStato();
  return true;
}

// Invia una sola misura per giro di loop, dalla piu' vecchia, per non fermare heartbeat e tasto BOOT.
void consegnaMisura() {
  static uint8_t rifiuti = 0;
  MisuraSalvata m;
  if (!leggiPrimaInCoda(m)) return;
  int codice = inviaMisura(m);
  // Una misura che il server continua a rifiutare bloccherebbe tutte le altre, quindi alla fine si scarta:
  // dopo 10 risposte 400 (dati non validi) oppure 60 errori del server (500 e oltre)
  if (codice == 400) rifiuti += 6;
  else if (codice >= 500) rifiuti++;
  if (codice == 200 || rifiuti >= 60) {
    rifiuti = 0;
    togliDallaCoda(m);
  }
  if (codice > 0) elaboraOrdiniServer(rispostaServer);
}

// ==================== 9c. AGGIORNAMENTO DEL FIRMWARE A DISTANZA (OTA) ====================
// La flash ha due spazi per il programma: il firmware nuovo si scrive in quello libero, quindi un download
// interrotto non danneggia quello in uso. Poi la scheda si riavvia con la versione nuova "in prova":
//  - se legge i sensori e comunica con il server viene confermata
//  - se si blocca, si riavvia o non ci riesce in 10 minuti, il bootloader ripristina la precedente

// Il core Arduino confermerebbe la versione nuova appena avviata.
// Restituendo true la conferma resta a verificaVersioneInProva().
extern "C" bool verifyRollbackLater() { return true; }

bool versioneInProva = false;

// All'avvio controlla se la versione in uso e' ancora da confermare
void controllaSeInProva() {
  esp_ota_img_states_t s;
  versioneInProva = esp_ota_get_state_partition(esp_ota_get_running_partition(), &s) == ESP_OK && s == ESP_OTA_IMG_PENDING_VERIFY;
  if (versioneInProva) DBG("Versione nuova IN PROVA\n");
}

// Conferma la versione in prova oppure torna alla precedente
void verificaVersioneInProva() {
  if (!versioneInProva) return;
#ifdef CALIBRAZIONE
  if (uptimeS() < 180) return;                        // prima 3 minuti di invii, per scoprire eventuali blocchi
#endif
  if (serverOk) {
    leggiSensori();                                   // se la lettura blocca la scheda, il riavvio ripristina la precedente
    if (esp_ota_mark_app_valid_cancel_rollback() == ESP_OK) {
      versioneInProva = false;
      cancellaSpazio("meteo_agg");
      DBG("Versione nuova confermata\n");
    }
  } else if (uptimeS() > PROVA_MASSIMA_S) {
    DBG("Versione nuova non funzionante: torno alla precedente\n");
    salvaStato();
    esp_ota_mark_app_invalid_rollback_and_reboot();
  }
}

// Numero di volte in cui questa build e' stata installata senza essere confermata
uint8_t tentativiFalliti(uint32_t build) {
  Preferences p;
  p.begin("meteo_agg", false);
  uint8_t n = p.getUInt("build", 0) == build ? (uint8_t)p.getUInt("tent", 0) : 0;
  p.end();
  return n;
}

void segnaTentativo(uint32_t build) {
  uint8_t n = tentativiFalliti(build) + 1;
  Preferences p;
  p.begin("meteo_agg", false);
  p.putUInt("build", build);
  p.putUInt("tent", n);
  p.end();
}

// Converte un testo esadecimale ("0aff...") in byte. Restituisce quanti ne ha scritti, 0 se il testo non e' valido.
size_t daEsadecimale(const String& s, uint8_t* out, size_t massimo) {
  size_t n = s.length() / 2;
  if (s.length() % 2 != 0 || n > massimo) return 0;
  for (size_t i = 0; i < s.length(); i++) if (!isxdigit((unsigned char)s[i])) return 0;
  for (size_t i = 0; i < n; i++) out[i] = (uint8_t)strtoul(s.substring(i * 2, i * 2 + 2).c_str(), NULL, 16);
  return n;
}

// La firma dimostra che l'aggiornamento e' stato preparato da chi possiede la chiave privata, che non sta
// ne' sul server ne' su GitHub. La chiave pubblica nel firmware serve solo a verificare.
// Build, dimensione e hash sono firmati insieme: cambiandone uno la firma non e' piu' valida.
bool firmaValida(const Aggiornamento& a) {
  String testo = "biosynq|" + String((unsigned long)a.build) + "|" + String((unsigned long)a.byteTotali) + "|" + a.sha256;
  uint8_t impronta[32], firma[80];
  size_t lungFirma = daEsadecimale(a.firma, firma, sizeof(firma));
  if (lungFirma == 0) return false;
  mbedtls_sha256((const unsigned char*)testo.c_str(), testo.length(), impronta, 0);   // 0 = SHA-256

  mbedtls_pk_context chiave;
  mbedtls_pk_init(&chiave);
  // sizeof comprende lo zero finale della stringa, richiesto per il formato PEM
  bool ok = mbedtls_pk_parse_public_key(&chiave, (const unsigned char*)CHIAVE_PUBBLICA_FIRMWARE, sizeof(CHIAVE_PUBBLICA_FIRMWARE)) == 0 &&
            mbedtls_pk_verify(&chiave, MBEDTLS_MD_SHA256, impronta, sizeof(impronta), firma, lungFirma) == 0;
  mbedtls_pk_free(&chiave);
  return ok;
}

// Scarica il firmware nello spazio libero e ne calcola l'hash. Restituisce true se corrisponde a quello atteso.
bool scaricaFirmware(const Aggiornamento& a) {
  feedLoopWDT();
  WiFiClientSecure clienteTLS;
  WiFiClient       clienteChiaro;
  HTTPClient http;
  if (!apriConnessione(http, clienteTLS, clienteChiaro)) return false;
  http.useHTTP10(true);                               // con HTTP 1.0 il file arriva intero, non diviso in blocchi
  http.setTimeout(15000);
  int codice = http.POST(intestazioneJSON("firmware", false) + "}");
  int dimensione = http.getSize();                    // -1 = non dichiarata dal server: basta il controllo dell'hash
  if (codice != 200 || (dimensione != -1 && dimensione != (int)a.byteTotali) || !Update.begin(a.byteTotali, U_FLASH)) {
    DBG("Aggiornamento: download rifiutato (HTTP %d, %d byte)\n", codice, dimensione);
    http.end();
    return false;
  }

  mbedtls_sha256_context sha;
  mbedtls_sha256_init(&sha);
  mbedtls_sha256_starts(&sha, 0);
  static uint8_t blocco[1024];                        // static: 1 KB in meno sullo stack
  uint32_t scritti = 0;
  unsigned long inizio = millis(), ultimoDato = millis();
  NetworkClient* flusso = http.getStreamPtr();
  bool ok = flusso != NULL;
  while (ok && scritti < a.byteTotali) {
    int pronti = flusso->available();
    if (pronti > 0) {
      size_t quanti = min((uint32_t)min(pronti, (int)sizeof(blocco)), a.byteTotali - scritti);
      int letti = flusso->read(blocco, quanti);
      if (letti > 0) {
        mbedtls_sha256_update(&sha, blocco, letti);
        ok = Update.write(blocco, letti) == (size_t)letti;
        scritti += letti;
        ultimoDato = millis();
        feedLoopWDT();                                // solo quando arrivano dati, cosi' un blocco viene rilevato
      }
    } else {
      if (!flusso->connected() || millis() - ultimoDato > 15000UL) ok = false;
      delay(5);
    }
    if (millis() - inizio > 600000UL) ok = false;     // durata massima: 10 minuti
  }
  http.end();

  uint8_t calcolata[32], attesa[32];
  mbedtls_sha256_finish(&sha, calcolata);
  mbedtls_sha256_free(&sha);
  ok = ok && daEsadecimale(a.sha256, attesa, sizeof(attesa)) == 32 && memcmp(calcolata, attesa, 32) == 0;
  if (!ok) {
    Update.abort();                                   // il programma in uso non e' stato toccato
    DBG("Aggiornamento: download non riuscito dopo %lu byte\n", (unsigned long)scritti);
    return false;
  }
  return Update.end();                                // da qui il firmware nuovo e' quello da avviare
}

// Controlla la proposta del server e, se e' valida, la installa e riavvia
void aggiornaSeRichiesto() {
  static unsigned long ultimoTentativoMs = 0;
  if (aggiornamento.build == 0) return;               // nessuna proposta
  Aggiornamento a = aggiornamento;
  aggiornamento.build = 0;                            // il server la ripete a ogni heartbeat
  if (versioneInProva || !connessioneSicura()) return;            // solo su https e a versione attuale confermata
  if (a.build <= FW_BUILD) return;                                // mai una versione uguale o piu' vecchia
  if (ultimoTentativoMs != 0 && millis() - ultimoTentativoMs < 3600000UL) return;   // al massimo un tentativo all'ora
  if (tentativiFalliti(a.build) >= 3) return;                     // gia' installata 3 volte senza conferma
  ultimoTentativoMs = adessoMs();
  if (!firmaValida(a)) { DBG("Aggiornamento %lu RIFIUTATO: firma non valida\n", (unsigned long)a.build); return; }

  DBG("Aggiornamento alla versione %lu\n", (unsigned long)a.build);
  salvaStato();
  setLED(true, true, true);                           // bianco fisso: aggiornamento in corso
  bool ok = scaricaFirmware(a);
  setLED(false, false, false);
  if (!ok) return;
  segnaTentativo(a.build);
  riavvia();
}

// ==================== 9d. CALIBRAZIONE DELLA SONDA (solo con --calibrazione) ====================
#ifdef CALIBRAZIONE
// Invia una lettura della sonda al secondo circa alla pagina di calibrazione
void inviaCalibrazione() {
  static unsigned long ultimoInvioMs = 0;
  static WiFiClient cliente;                          // static: il collegamento resta aperto tra un invio e l'altro
  static HTTPClient http;
  // Si aspetta il primo heartbeat dopo l'accensione: l'aggiornamento a distanza ha la precedenza,
  // cosi' un difetto di questa funzione si puo' sempre correggere con una versione nuova
  if (ultimoHeartbeatMs == 0 || millis() - ultimoInvioMs < 1000) return;
  ultimoInvioMs = millis();

  // Una sola lettura, senza mediana ne' correzioni: serve il valore originale della sonda
  int16_t r[7] = {0};
  bool ok = interrogaModbus(baudSensore, r);
  if (!ok) {                                          // si prova l'altra velocita', come in leggiSensoreNPK()
    uint32_t alt = (baudSensore == 4800) ? 9600 : 4800;
    if (interrogaModbus(alt, r)) { baudSensore = alt; ok = true; }
  }
  String corpo = String("{\"ok\":") + (ok ? "1" : "0");
  corpo += ",\"umid\":" + String(r[0] / 10.0, 1);
  corpo += ",\"temp\":" + String(r[1] / 10.0, 1);
  corpo += ",\"ec\":"   + String(r[2]);
  corpo += ",\"ph\":"   + String(r[3] / PH_DIVISORE, 1);
  corpo += ",\"n\":"    + String(r[4]);
  corpo += ",\"p\":"    + String(r[5]);
  corpo += ",\"k\":"    + String(r[6]) + "}";

  http.setConnectTimeout(3000);                       // attesa breve: in caso di errore si riprova al giro successivo
  http.setTimeout(3000);
  if (!http.begin(cliente, URL_CALIBRAZIONE)) return;
  http.addHeader("Content-Type", "application/json");
  int codice = http.POST(corpo);
  if (codice > 0) http.getString();                   // va letta tutta per poter riusare il collegamento
  http.end();
  if (codice <= 0) cliente.stop();                    // collegamento caduto: il prossimo invio ne apre un altro
  DBG("Calibrazione -> HTTP %d\n", codice);
}
#endif

// ==================== 10. SETUP INIZIALE ====================
// Stack di setup e loop: 16 KB invece di 8, perche' la cifratura ne usa molto
SET_LOOP_TASK_STACK_SIZE(16 * 1024);

void setup() {
  // Memoria NVS: se e' illeggibile o di un formato diverso si cancella e si riparte da zero
  esp_err_t ret = nvs_flash_init();
  if (ret == ESP_ERR_NVS_NO_FREE_PAGES || ret == ESP_ERR_NVS_NEW_VERSION_FOUND) {
    nvs_flash_erase();
    nvs_flash_init();
  }

  if (DEBUG_SERIAL) Serial.begin(115200);
  attivaWatchdog();      // subito, per sorvegliare anche il resto dell'avvio

  pinMode(PIN_BOOT_RESET, INPUT_PULLUP);
  pinMode(PIN_LED_R, OUTPUT);
  pinMode(PIN_LED_G, OUTPUT);
  pinMode(PIN_LED_B, OUTPUT);
  setLED(false, false, false);

  pinMode(PIN_RS485_DERE, OUTPUT);
  digitalWrite(PIN_RS485_DERE, LOW);
  Serial2.begin(4800, SERIAL_8N1, PIN_RS485_RX, PIN_RS485_TX);
  dht.begin();

  macStazione = leggiMAC();
  caricaConfig();
  caricaIdentita();
  caricaStato();
  controllaSeInProva();

  // Il pluviometro si attiva prima del Wi-Fi: gli scatti si contano anche senza rete
  pinMode(PIN_PLUVIOMETRO, INPUT_PULLUP);
  delay(50);
  attachInterrupt(digitalPinToInterrupt(PIN_PLUVIOMETRO), isrPluviometro, FALLING);

  for (int i = 0; i < 3; i++) {
    controllaTastoBootReset();
    setLED(false, false, true);
    delay(150);
    setLED(false, false, false);
    delay(150);
  }
  DBG("\nStazione %s  fw %s  ID %lu  server %s\n", macStazione.c_str(), FW_COMPLETO,
      (unsigned long)idStazione, connessioneSicura() ? "https" : "NON cifrato o non impostato");

  String savedSSID, savedPass;
  leggiWiFiSalvato(savedSSID, savedPass);
  memoria.begin("meteo_cfg", false);
  bool portaleRichiesto = memoria.getBool("portale", false);
  memoria.end();

  // Il portale si apre se richiesto con il tasto BOOT o se la configurazione manca o non e' valida
  bool configCompleta = savedSSID.length() > 0 && urlValido(cfgUrl, cfgHttpOk) &&
                        (cfgApiKey.length() >= 16 || idStazione > 0);
  if (portaleRichiesto || !configCompleta) {
    avviaCaptivePortal();
  }

  // Se il Wi-Fi non risponde non si apre subito il portale: ci riprova il loop(),
  // che lo apre dopo 15 minuti senza rete
  if (!connettiAlWiFiSalvato(savedSSID, savedPass)) {
    delay(1000);
    connettiAlWiFiSalvato(savedSSID, savedPass);
  }
  if (WiFi.status() == WL_CONNECTED) {
    lampeggiaLED(false, true, false, 2, 150);
  }
  setLED(false, false, false);
}

// ==================== 11. LOOP OPERATIVO ====================
// Lavori da fare anche senza rete. Li richiama anche il portale mentre e' aperto.
bool lavoriSenzaRete() {
  salvaStatoSeServe();
  return misuraSeDovuta();
}

// Segnala al server che la stazione e' attiva ed esegue i comandi contenuti nella risposta
void eseguiHeartbeat() {
  String hb = intestazioneJSON("heartbeat", false) + campiRete() + campiDiagnosi() + "}";
  String risposta;
  int codice = postJSON(hb, risposta, 6000);
  serverOk = (codice == 200);
  if (serverOk) daRegistrare = false;                 // riconosciuta: non serve registrarsi di nuovo
  if (codice > 0) elaboraOrdiniServer(risposta);
  else DBG("Heartbeat non riuscito (%d)%s\n", codice, connessioneSicura() ? ": rete assente o certificato del server non valido" : "");
}

void loop() {
  controllaTastoBootReset();
  verificaVersioneInProva();

  // Lampeggio blu a ogni scatto del pluviometro
  if (flagFlashPluvio) {
    flagFlashPluvio = false;
    if (stato.attivo) {
      setLED(false, false, true);
      delay(50);
      setLED(false, false, false);
    }
  }

  // Le misure si fanno comunque: senza rete restano nella coda
  lavoriSenzaRete();

  // Senza Wi-Fi si prova a ricollegarsi e non si va oltre
  if (WiFi.status() != WL_CONNECTED) {
    serverOk = false;
    ultimaRispostaMs = millis();                      // il tempo senza risposte si conta solo con il Wi-Fi collegato
    if (offlineDalMs == 0) offlineDalMs = adessoMs();
    if (millis() - offlineDalMs > 900000UL) {         // 15 minuti senza rete: si apre il portale
      avviaCaptivePortal();
    }
    // Un tentativo ogni 30 secondi: con meno si interromperebbe il collegamento ai router lenti
    if (millis() - ultimoCheckWiFiMs > 30000UL) {
      ultimoCheckWiFiMs = millis();
      lampeggiaLED(false, false, true, 1, 100);
      WiFi.disconnect();
      WiFi.reconnect();
    }
    return;
  }
  offlineDalMs = 0;

  // Wi-Fi collegato ma nessuna risposta dal server: dopo 30 minuti si rifa' il collegamento,
  // dopo 6 ore si riavvia la scheda (misure e pioggia sono salvate)
  if (millis() - ultimaRispostaMs > 21600000UL) riavvia();
  if (millis() - ultimaRispostaMs > 1800000UL && millis() - ultimoRipristinoMs > 1800000UL) {
    ultimoRipristinoMs = millis();
    DBG("Server muto da 30 minuti: rifaccio il collegamento Wi-Fi\n");
    String ssid, pass;
    leggiWiFiSalvato(ssid, pass);
    unsigned long ultima = ultimaRispostaMs;          // il conto delle 6 ore non deve ripartire
    connettiAlWiFiSalvato(ssid, pass);
    ultimaRispostaMs = ultima;
    setLED(false, false, false);
    return;
  }

  // 1. Registrazione: la prima volta o quando il server non riconosce la stazione.
  // Se fallisce l'attesa raddoppia ogni volta: 30 s, 1 min, 2 min... fino a 16 minuti.
  if ((idStazione == 0 || daRegistrare) &&
      (ultimoTentativoRegMs == 0 || millis() - ultimoTentativoRegMs >= attesaRegistrazioneMs)) {
    setLED(false, true, true);                                          // ciano: registrazione in corso
    if (registraStazione()) {
      attesaRegistrazioneMs = INTERVALLO_REGISTRAZIONE_MS;
      ultimoHeartbeatMs = millis() - stato.heartbeatMs;                 // heartbeat subito, per sapere se e' attiva
      lampeggiaLED(false, true, false, 4, 150);                         // 4 verdi: registrata
    } else {
      if (ultimoTentativoRegMs != 0 && attesaRegistrazioneMs < 960000UL) attesaRegistrazioneMs *= 2;
      lampeggiaLED(true, false, false, 2, 300);                         // 2 rossi: non riuscita
    }
    ultimoTentativoRegMs = adessoMs();
    setLED(false, false, false);
  }
  if (idStazione == 0) return;

  // 2. Heartbeat, anche se il server non riconosceva la stazione: il problema poteva essere temporaneo
  if (millis() - ultimoHeartbeatMs >= stato.heartbeatMs) {
    ultimoHeartbeatMs = millis();
    eseguiHeartbeat();
  }

  // 3. Consegna delle misure, solo se l'ultimo contatto e' riuscito e la stazione non e' in pausa
  if (serverOk && stato.attivo && codaInAttesa > 0) consegnaMisura();

  // 4. Aggiornamento del firmware, se il server lo ha proposto
  aggiornaSeRichiesto();

#ifdef CALIBRAZIONE
  // 5. Calibrazione, per ultima: heartbeat e aggiornamento hanno la precedenza
  inviaCalibrazione();
#endif
}
