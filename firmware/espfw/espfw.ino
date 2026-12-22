// =====================================================================================
// STAZIONE METEO / SUOLO IoT - ESP32-S3            Firmware 1.0.0
// Nessun indirizzo e nessuna chiave sono scritti nel codice: Wi-Fi, server e chiave
// si impostano dal portale di configurazione e restano nella memoria della scheda.
//
// TASTO BOOT:  3 secondi  = apre il portale di configurazione (le impostazioni restano)
//              10 secondi = ripristino di fabbrica (cancella tutto, anche ID e token)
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
#include <esp_task_wdt.h>   // watchdog: riavvia la scheda se il programma si blocca
#include <time.h>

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

// ==================== 1. PIN HARDWARE ====================
#define PIN_BOOT_RESET  0   // Tasto fisico BOOT sulla scheda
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

// Password della rete Wi-Fi di configurazione "Stazione_Meteo_XXXX" (minimo 8 caratteri).
// E' l'UNICO segreto del firmware: per non pubblicarla su GitHub sta nel file "segreti.h"
// (accanto a questo sketch, escluso da git). Lo schema senza valori e' in "segreti.h.example":
// copialo come "segreti.h" e scrivi la password prima di compilare.
// Si puo' poi cambiare dal portale; il ripristino di fabbrica (BOOT 10 s) torna a questa.
#include "segreti.h"   // definisce AP_PASS_DEFAULT

// DEBUG_SERIAL 1 = diagnostica sul Monitor Seriale (USB, 115200). Non stampa mai chiavi o token.
#define DEBUG_SERIAL 1
#define PH_DIVISORE  10.0
#define DBG(...) do { if (DEBUG_SERIAL && Serial) { Serial.printf(__VA_ARGS__); } } while (0)

const float         MM_PER_SCATTO_DEFAULT       = 0.2794;
const unsigned long INTERVALLO_REGISTRAZIONE_MS = 30000;
const unsigned long PORTALE_INATTIVITA_MS       = 600000;   // il portale si chiude dopo 10 minuti fermi
const int           RISPOSTA_MAX                = 4096;     // risposte del server piu' lunghe vengono ignorate
// Watchdog: se il programma non da' segni di vita per 3 minuti, la scheda si riavvia da sola.
// Perche' 3 minuti: l'operazione piu' lunga e' un invio https (5 s collegamento + fino a 120 s per
// l'accordo di cifratura + 8 s risposta = circa 133 s). Un limite piu' corto riavvierebbe una stazione sana ma lenta.
const uint32_t      WATCHDOG_MS                 = 240000;

// --- Configurazione salvata in memoria (si modifica solo dal portale) ---
String cfgUrl     = "";      // indirizzo del server (https://...)
String cfgApiKey  = "";      // chiave di registrazione: viaggia SOLO nel pacchetto di registrazione
String cfgCaExtra = "";      // certificato CA personalizzato (facoltativo)
String cfgApPass  = AP_PASS_DEFAULT;
float  cfgMmScatto = MM_PER_SCATTO_DEFAULT;
bool   cfgHttpOk   = false;  // consente http:// non cifrato (solo per prove)

// --- Stato di funzionamento ---
unsigned long intervalloSensoriMs    = 60000;
unsigned long intervalloHeartbeatMs  = 15000;
unsigned long ultimoHeartbeatMs      = 0;
unsigned long ultimoInvioSensoriMs   = 0;
unsigned long ultimoCheckWiFiMs      = 0;
unsigned long ultimoTentativoRegMs   = 0;
unsigned long offlineDalMs           = 0;
unsigned long ultimaAttivitaPortaleMs = 0;
bool sistemaAttivo         = true;
bool forzaLetturaImmediata = false;

// --- Identita' della stazione: il MAC e' fisso, ID e token li assegna il server ---
String   macStazione   = "";
uint32_t idStazione    = 0;    // 0 = non ancora registrata
String   tokenStazione = "";
String   csrfPortale   = "";

DHT dht(PIN_DHT, DHT_TYPE);
Preferences memoria;
WebServer serverAP(80);
DNSServer dnsServer;

// ==================== 2b. AUTORITA' DI CERTIFICAZIONE ACCETTATE (HTTPS) ====================
// Con https:// la stazione parla solo con un server il cui certificato e' firmato da una di queste
// autorita' (Let's Encrypt, Google, DigiCert, Sectigo, Amazon) oppure dalla CA inserita nel portale.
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
  if (ora - ultimoScattoMs <= 300) return;          // anti-rimbalzo del reed
  // Filtro anti-rumore (es. dita sul circuito): il contatto deve restare chiuso (LOW) per ~5 ms
  for (int i = 0; i < 10; i++) {
    esp_rom_delay_us(500);
    if (gpio_get_level((gpio_num_t)PIN_PLUVIOMETRO) != 0) return;
  }
  scattiPioggia++;
  ultimoScattoMs = ora;
  flagFlashPluvio = true;
}

// ==================== 4. GESTIONE LED RGB ====================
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

// ==================== 4b. WATCHDOG (riavvio automatico se il programma si blocca) ====================
// Il watchdog e' un timer hardware che fa il conto alla rovescia da WATCHDOG_MS. Il programma lo riporta
// all'inizio con feedLoopWDT() ("sono vivo"). Se il programma si blocca nessuno lo riporta piu' all'inizio:
// il timer arriva a zero e la scheda si riavvia, senza bisogno di staccare la corrente.
//
// Dove si da' il segnale:
//  - all'inizio di ogni giro di loop(): lo fa da solo il core Arduino, dopo enableLoopWDT()
//  - prima delle operazioni lunghe ma con una fine certa: invio al server, collegamento Wi-Fi, portale
// MAI dentro un ciclo che potrebbe non finire: il watchdog crederebbe che vada tutto bene.
void attivaWatchdog() {
  esp_task_wdt_config_t cfg = {};       // {} = tutti i campi a zero, poi si riempiono quelli che servono
  cfg.timeout_ms     = WATCHDOG_MS;     // tempo massimo senza segnale
  cfg.idle_core_mask = 1 << 0;          // continua a sorvegliare anche il core 0 (Wi-Fi), come gia' fa il core Arduino
  cfg.trigger_panic  = true;            // allo scadere riavvia (con false scriverebbe solo un avviso sulla seriale)

  // "reconfigure" e non "init": il core Arduino ha gia' acceso il watchdog all'avvio, con un limite di 5 secondi.
  // Se il cambio non riesce NON si attiva la sorveglianza: con 5 secondi la scheda si riavvierebbe di continuo.
  if (esp_task_wdt_reconfigure(&cfg) != ESP_OK) {
    DBG("Watchdog NON attivato: configurazione non riuscita\n");
    return;
  }
  enableLoopWDT();                      // da qui in poi viene sorvegliato anche il nostro programma (setup e loop)
}

// ==================== 5. MEMORIA: CONFIGURAZIONE, IDENTITA', TASTO BOOT ====================
String leggiMAC() {
  uint64_t m = ESP.getEfuseMac();
  char b[18];
  snprintf(b, sizeof(b), "%02X:%02X:%02X:%02X:%02X:%02X",
           (uint8_t)m, (uint8_t)(m >> 8), (uint8_t)(m >> 16),
           (uint8_t)(m >> 24), (uint8_t)(m >> 32), (uint8_t)(m >> 40));
  return String(b);
}

void cancellaSpazio(const char* nome) {
  memoria.begin(nome, false);
  memoria.clear();
  memoria.end();
}

void caricaConfig() {
  memoria.begin("meteo_cfg", false);
  cfgUrl      = memoria.getString("url", "");
  cfgApiKey   = memoria.getString("key", "");
  cfgCaExtra  = memoria.getString("ca", "");
  cfgApPass   = memoria.getString("ap_pass", AP_PASS_DEFAULT);
  cfgMmScatto = memoria.getFloat("mm", MM_PER_SCATTO_DEFAULT);
  cfgHttpOk   = memoria.getBool("http_ok", false);
  memoria.end();
  if (cfgApPass.length() < 8) cfgApPass = AP_PASS_DEFAULT;
  if (!(cfgMmScatto >= 0.01 && cfgMmScatto <= 5.0)) cfgMmScatto = MM_PER_SCATTO_DEFAULT;
}

void caricaIdentita() {
  memoria.begin("meteo_staz", false);
  idStazione    = memoria.getUInt("id", 0);
  tokenStazione = memoria.getString("token", "");
  memoria.end();
  if (tokenStazione.length() < 16) { idStazione = 0; tokenStazione = ""; }   // senza token non c'e' identita'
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

// Solo caratteri stampabili, senza spazi, virgolette o barre rovesciate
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

void controllaTastoBootReset() {
  if (digitalRead(PIN_BOOT_RESET) != LOW) return;
  unsigned long t0 = millis();
  unsigned long durata = 0;
  // Si decide al rilascio del tasto (riavviare col tasto premuto porterebbe la scheda in modalita' download)
  while (digitalRead(PIN_BOOT_RESET) == LOW) {
    durata = millis() - t0;
    if (durata >= 10000)     setLED(true, false, false);   // Rosso: rilascia = ripristino di fabbrica
    else if (durata >= 3000) setLED(true, false, true);    // Viola: rilascia = portale di configurazione
    delay(50);
  }
  setLED(false, false, false);
  if (durata >= 10000) {
    cancellaSpazio("meteo_wifi");
    cancellaSpazio("meteo_cfg");
    cancellaSpazio("meteo_staz");
    lampeggiaLED(true, false, false, 10, 100);
    ESP.restart();
  } else if (durata >= 3000) {
    memoria.begin("meteo_cfg", false);
    memoria.putBool("portale", true);
    memoria.end();
    lampeggiaLED(true, false, true, 6, 120);
    ESP.restart();
  }
}

// ==================== 6. PORTALE DI CONFIGURAZIONE (rete protetta da password) ====================
// Tutto cio' che arriva dall'esterno (nomi delle reti, valori salvati) passa da qui prima di finire nella pagina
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

void inviaPagina(int codice, const String& html) {
  serverAP.sendHeader("Cache-Control", "no-store");
  serverAP.sendHeader("X-Frame-Options", "DENY");
  serverAP.sendHeader("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; form-action 'self'");
  serverAP.send(codice, "text/html", html);
}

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

void gestisciPaginaCaptivePortal() {
  ultimaAttivitaPortaleMs = millis();
  int n = WiFi.scanNetworks();
  if (n > 20) n = 20;

  memoria.begin("meteo_wifi", false);
  String ssidAttuale = memoria.getString("ssid", "");
  memoria.end();

  String html = testaPagina();
  html += "<h2>Stazione Meteo IoT</h2>";
  html += "<p>Codice stazione (MAC): <b>" + macStazione + "</b><br>Firmware " FW_VERSION " &middot; ";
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

void gestisciSalvataggio() {
  ultimaAttivitaPortaleMs = millis();
  // Il modulo deve provenire dalla pagina servita in questa sessione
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
  if (pass.length() == 0 && ssid == ssidVecchio) pass = passVecchia;          // rete invariata: password invariata
  if (pass.length() > 0 && (pass.length() < 8 || pass.length() > 63)) errori += "<li>La password Wi-Fi deve avere da 8 a 63 caratteri.</li>";
  if (!urlValido(url, httpOk)) {
    errori += url.startsWith("http://") ? "<li>Indirizzo http:// non cifrato: usa https:// oppure spunta la casella per le prove.</li>"
                                        : "<li>Indirizzo del server non valido: deve iniziare con https://</li>";
  }
  if (key.length() == 0) key = cfgApiKey;                                       // vuota = non cambiare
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

  // Server diverso = database diverso: ID e token vecchi non valgono piu' e non vanno mandati al nuovo server
  if (serverCambiato) dimenticaIdentita();

  String ok = testaPagina() + "<h2 class='ok'>Configurazione salvata</h2><p>La stazione si riavvia e si collega alla rete <b>" +
              htmlEsc(ssid) + "</b>.<br>Lampeggio blu = collegamento in corso, 2 lampeggi verdi = collegata.</p></div></body></html>";
  inviaPagina(200, ok);
  delay(1500);
  ESP.restart();
}

void avviaCaptivePortal() {
  WiFi.disconnect(true);
  delay(200);
  WiFi.mode(WIFI_AP_STA);

  // Codice anti-falsificazione del modulo, diverso a ogni apertura del portale
  char b[17];
  snprintf(b, sizeof(b), "%08lx%08lx", (unsigned long)esp_random(), (unsigned long)esp_random());
  csrfPortale = String(b);

  memoria.begin("meteo_cfg", false);
  memoria.putBool("portale", false);
  memoria.end();

  IPAddress apIP(192, 168, 4, 1);
  WiFi.softAPConfig(apIP, apIP, IPAddress(255, 255, 255, 0));
  // Rete protetta WPA2, un solo dispositivo collegato alla volta
  String nomeAP = "Stazione_Meteo_" + macStazione.substring(12, 14) + macStazione.substring(15, 17);
  WiFi.softAP(nomeAP.c_str(), cfgApPass.c_str(), 1, 0, 1);
  delay(300);
  WiFi.setTxPower(WIFI_POWER_11dBm);

  dnsServer.setErrorReplyCode(DNSReplyCode::NoError);
  dnsServer.start(53, "*", apIP);

  setLED(false, true, true); // CIANO FISSO: portale aperto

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

  // Il portale si chiude da solo dopo 10 minuti senza attivita'
  ultimaAttivitaPortaleMs = millis();
  while (millis() - ultimaAttivitaPortaleMs < PORTALE_INATTIVITA_MS) {
    feedLoopWDT();   // il portale resta aperto 10 minuti (piu' del watchdog): il segnale va dato a ogni giro
    dnsServer.processNextRequest();
    serverAP.handleClient();
    controllaTastoBootReset();
    delay(5);
  }
  ESP.restart();
}

// ==================== 7. CONNESSIONE WI-FI ANTI-BLOCCO 5V ====================
bool connettiAlWiFiSalvato(const String& ssid, const String& pass) {
  feedLoopWDT();     // il tentativo dura al massimo 18 secondi: riparte con tutto il tempo a disposizione
  WiFi.disconnect(true);
  delay(200);
  WiFi.mode(WIFI_STA);
  WiFi.setSleep(false); // Disattiva il power-save radio che fa cadere la linea coi caricatori 5V
  
  // Forza protocollo 802.11b/g: riduce drasticamente il picco di corrente di spunto sull'alimentatore 5V!
  esp_wifi_set_protocol(WIFI_IF_STA, WIFI_PROTOCOL_11B | WIFI_PROTOCOL_11G);

  WiFi.begin(ssid.c_str(), pass.c_str());
  delay(100);
  WiFi.setTxPower(WIFI_POWER_11dBm);

  unsigned long t0 = millis();
  // Tenta la connessione per 18 secondi
  while (WiFi.status() != WL_CONNECTED && millis() - t0 < 18000) {
    controllaTastoBootReset();
    lampeggiaLED(false, false, true, 1, 150); // Lampeggio Blu Veloce (300ms a ciclo)
  }

  return (WiFi.status() == WL_CONNECTED);
}

// ==================== 8. LETTURA SENSORE 7-IN-1 (MODBUS RTU) ====================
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

uint32_t baudSensore = 4800;   // ricorda la velocita' che ha funzionato

bool interrogaModbus(uint32_t baud, int16_t *risultati) {
  Serial2.updateBaudRate(baud);
  delay(20);
  while (Serial2.available()) Serial2.read();

  uint8_t frame[8] = {0x01, 0x03, 0x00, 0x00, 0x00, 0x07, 0, 0};
  uint16_t crc = calcolaCRC16(frame, 6);
  frame[6] = crc & 0xFF;
  frame[7] = crc >> 8;

  digitalWrite(PIN_RS485_DERE, HIGH);
  delayMicroseconds(300);
  Serial2.write(frame, 8);
  Serial2.flush();
  delayMicroseconds(1000);
  digitalWrite(PIN_RS485_DERE, LOW);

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

  // Cerca l'intestazione 01 03 0E ovunque nel buffer (tollera byte spuri di rumore)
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

int16_t mediana3(int16_t a, int16_t b, int16_t c) {
  if ((a >= b && a <= c) || (a <= b && a >= c)) return a;
  if ((b >= a && b <= c) || (b <= a && b >= c)) return b;
  return c;
}

DatiSuolo leggiSensoreNPK() {
  DatiSuolo d = {0, 0, 0, 0, 0, 0, 0, false, false};
  int16_t camp[3][7];
  int ok = 0;

  for (int t = 0; t < 5 && ok < 3; t++) {
    int16_t r[7];
    bool good = interrogaModbus(baudSensore, r);
    if (!good) {
      uint32_t alt = (baudSensore == 4800) ? 9600 : 4800;
      if (interrogaModbus(alt, r)) { baudSensore = alt; good = true; }
    }
    if (good) { memcpy(camp[ok], r, sizeof(r)); ok++; }
    else if (ok == 0 && t >= 1) break;   // il sensore non risponde: non bloccare il loop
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

  // Controllo di plausibilita': valori fuori scala = lettura scartata
  if (m[0] < 0 || m[0] > 1000 || m[2] < 0 || m[2] > 20000) { DBG("NPK: valori fuori scala\n"); return d; }

  d.umidita       = m[0] / 10.0;
  d.temperatura   = m[1] / 10.0;
  d.conducibilita = m[2];
  d.ph            = m[3] / PH_DIVISORE;
  d.azoto         = m[4];
  d.fosforo       = m[5];
  d.potassio      = m[6];
  d.valido        = true;
  // Il pH e' attendibile solo con sonda in terreno umido (non in aria) e in un intervallo sensato
  d.phAffidabile  = (d.umidita >= 15.0 && d.ph >= 3.0 && d.ph <= 11.0);
  return d;
}



// ==================== 9. COMUNICAZIONE COL SERVER ====================
// Mini-parser JSON: tollera spazi dopo i due punti, quindi funziona con qualsiasi backend.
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

bool estraiBoolJSON(const String& json, const String& chiave) {
  int p = posValoreJSON(json, chiave);
  return p != -1 && json.startsWith("true", p);
}

unsigned long estraiNumeroJSON(const String& json, const String& chiave) {
  int p = posValoreJSON(json, chiave);
  if (p == -1) return 0;
  if (json[p] == '"') p++;            // accetta anche "12" tra virgolette
  long v = json.substring(p).toInt();
  return v > 0 ? (unsigned long)v : 0;
}

// Rende sicuro un testo (es. nome Wi-Fi) da inserire in una stringa JSON
String jsonEsc(const String& s) {
  String o;
  for (unsigned int i = 0; i < s.length(); i++) {
    char c = s[i];
    if (c == '"' || c == '\\') { o += '\\'; o += c; }
    else if ((unsigned char)c < 0x20) o += ' ';
    else o += c;
  }
  return o;
}

String campo(const char* nome, float v, int dec, bool ok) {
  return String("\"") + nome + "\":" + (ok ? String(v, dec) : String("null"));
}

// Parte comune a tutti i pacchetti (senza la graffa di chiusura).
// La chiave di registrazione viaggia solo nel pacchetto "registrazione"; gli altri usano ID + token.
String intestazioneJSON(const char* tipo, bool registrazione) {
  String s = String("{\"tipo\":\"") + tipo + "\"";
  s += ",\"mac\":\"" + macStazione + "\"";
  if (registrazione) {
    s += ",\"api_key\":\"" + jsonEsc(cfgApiKey) + "\"";
  } else {
    s += ",\"id_stazione\":" + String(idStazione);
    s += ",\"token\":\"" + jsonEsc(tokenStazione) + "\"";
  }
  s += ",\"fw\":\"" FW_VERSION "\"";
  s += ",\"uptime_s\":" + String(millis() / 1000UL);
  time_t adesso = time(nullptr);
  if (adesso > 1700000000) s += ",\"ts\":" + String((unsigned long)adesso);   // ora della misura (se l'orologio e' sincronizzato)
  s += ",\"rssi\":" + String(WiFi.RSSI());
  return s;
}

String campiRete() {
  return ",\"ip\":\"" + WiFi.localIP().toString() + "\",\"ssid\":\"" + jsonEsc(WiFi.SSID()) + "\"";
}

// Invio al server. Con https:// il certificato viene verificato: se non e' valido non parte nulla.
// Codici negativi = collegamento non riuscito (compreso certificato non riconosciuto).
int postJSON(const String& corpo, String& risposta, uint16_t timeoutMs) {
  feedLoopWDT();     // heartbeat e dati possono partire nello stesso giro di loop: ogni invio ha i suoi 3 minuti
  risposta = "";
  bool https = connessioneSicura();
  if (!https && !(cfgHttpOk && cfgUrl.startsWith("http://"))) return -100;   // mai in chiaro senza consenso esplicito

  WiFiClientSecure clienteTLS;
  WiFiClient       clienteChiaro;
  HTTPClient http;
  bool pronto;
  if (https) {
    clienteTLS.setCACert(cfgCaExtra.length() > 0 ? cfgCaExtra.c_str() : CA_RADICE);
    pronto = http.begin(clienteTLS, cfgUrl);
  } else {
    pronto = http.begin(clienteChiaro, cfgUrl);
  }
  if (!pronto) return -101;

  http.setTimeout(timeoutMs);
  http.addHeader("Content-Type", "application/json");
  int codice = http.POST(corpo);
  if (codice > 0 && http.getSize() <= RISPOSTA_MAX) {
    risposta = http.getString();
    if ((int)risposta.length() > RISPOSTA_MAX) risposta = "";
  }
  http.end();
  return codice;
}

// Primo pacchetto: la stazione si presenta col MAC e il server le assegna ID e token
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
  salvaIdentita((uint32_t)id, token);
  DBG("Stazione registrata con ID %lu\n", id);
  return true;
}

void elaboraOrdiniServer(const String& risposta) {
  // Il server non conosce (piu') questa stazione: si dimentica l'ID e ci si registra di nuovo
  if (estraiBoolJSON(risposta, "registrazione_richiesta")) {
    DBG("Il server chiede una nuova registrazione\n");
    dimenticaIdentita();
    ultimoTentativoRegMs = 0;
    return;
  }
  if (estraiBoolJSON(risposta, "forza_reboot")) {
    lampeggiaLED(true, false, true, 5, 100);
    ESP.restart();
  }
  // Si aggiorna solo se la chiave c'e' davvero (una risposta incompleta non mette in pausa la stazione)
  if (haChiaveJSON(risposta, "attivo")) {
    sistemaAttivo = estraiBoolJSON(risposta, "attivo");
  }
  unsigned long nuovoInt = estraiNumeroJSON(risposta, "intervallo_ms");
  if (nuovoInt >= 5000 && nuovoInt <= 86400000UL) intervalloSensoriMs = nuovoInt;
  unsigned long nuovoHb = estraiNumeroJSON(risposta, "heartbeat_ms");
  if (nuovoHb >= 5000 && nuovoHb <= 3600000UL) intervalloHeartbeatMs = nuovoHb;

  if (estraiBoolJSON(risposta, "forza_lettura")) {
    forzaLetturaImmediata = true;
  }
  if (estraiBoolJSON(risposta, "reset_pioggia")) {
    noInterrupts();
    scattiPioggia = 0;
    interrupts();
  }

  // Cambio Wi-Fi da remoto: accettato SOLO su collegamento https verificato
  // (in http chiunque sulla rete potrebbe dirottare la stazione su un'altra rete)
  String nSSID = estraiStringaJSON(risposta, "nuovo_ssid");
  String nPass = estraiStringaJSON(risposta, "nuova_pass");
  if (nSSID.length() > 0 && !connessioneSicura()) {
    DBG("Cambio Wi-Fi da remoto ignorato: il collegamento non e' https\n");
    return;
  }
  if (nSSID.length() > 0 && nSSID.length() <= 32 && (nPass.length() == 0 || (nPass.length() >= 8 && nPass.length() <= 63))) {
    memoria.begin("meteo_wifi", false);
    String oldS = memoria.getString("ssid", "");
    String oldP = memoria.getString("pass", "");
    memoria.end();

    if (connettiAlWiFiSalvato(nSSID, nPass)) {
      memoria.begin("meteo_wifi", false);
      memoria.putString("ssid", nSSID);
      memoria.putString("pass", nPass);
      memoria.end();
      lampeggiaLED(false, true, false, 4, 150);
    } else {
      lampeggiaLED(true, false, false, 5, 150);
      connettiAlWiFiSalvato(oldS, oldP);
    }
  }
}

// ==================== 10. SETUP INIZIALE ====================
void setup() {
  esp_err_t ret = nvs_flash_init();
  if (ret == ESP_ERR_NVS_NO_FREE_PAGES || ret == ESP_ERR_NVS_NEW_VERSION_FOUND) {
    nvs_flash_erase();
    nvs_flash_init();
  }

  if (DEBUG_SERIAL) Serial.begin(115200);
  attivaWatchdog();  // il prima possibile, cosi' e' sorvegliato anche il resto dell'avvio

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

  // Pluviometro attivo subito: gli scatti si accumulano anche se il Wi-Fi e' assente
  pinMode(PIN_PLUVIOMETRO, INPUT_PULLUP);
  delay(50);
  attachInterrupt(digitalPinToInterrupt(PIN_PLUVIOMETRO), isrPluviometro, FALLING);

  // 3 lampeggi blu iniziali
  for (int i = 0; i < 3; i++) {
    controllaTastoBootReset();
    setLED(false, false, true);
    delay(150);
    setLED(false, false, false);
    delay(150);
  }
  DBG("\nStazione %s  fw %s  ID %lu  server %s\n", macStazione.c_str(), FW_VERSION,
      (unsigned long)idStazione, connessioneSicura() ? "https" : "NON cifrato o non impostato");

  memoria.begin("meteo_wifi", false);
  String savedSSID = memoria.getString("ssid", "");
  String savedPass = memoria.getString("pass", "");
  memoria.end();
  memoria.begin("meteo_cfg", false);
  bool portaleRichiesto = memoria.getBool("portale", false);
  memoria.end();

  // Portale: richiesto col tasto BOOT, oppure configurazione mancante o non valida
  bool configCompleta = savedSSID.length() > 0 && urlValido(cfgUrl, cfgHttpOk) &&
                        (cfgApiKey.length() >= 16 || idStazione > 0);
  if (portaleRichiesto || !configCompleta) {
    avviaCaptivePortal();
  }

  // Con la configurazione presente non si apre il portale al primo fallimento:
  // il loop() riprova in background (il portale si apre solo dopo 15 minuti offline).
  if (!connettiAlWiFiSalvato(savedSSID, savedPass)) {
    delay(1000);
    connettiAlWiFiSalvato(savedSSID, savedPass);
  }
  if (WiFi.status() == WL_CONNECTED) {
    lampeggiaLED(false, true, false, 2, 150);
    // Orologio da Internet: serve per controllare la scadenza dei certificati e datare le misure
    configTime(0, 0, "pool.ntp.org", "time.google.com");
    unsigned long t0 = millis();
    while (time(nullptr) < 1700000000 && millis() - t0 < 8000) delay(200);
  }
  setLED(false, false, false);
}

// ==================== 11. LOOP OPERATIVO ====================
void loop() {
  controllaTastoBootReset();

  // Flash blu a ogni scatto del pluviometro
  if (flagFlashPluvio) {
    flagFlashPluvio = false;
    if (sistemaAttivo) {
      setLED(false, false, true);
      delay(50);
      setLED(false, false, false);
    }
  }

  // Tenuta Wi-Fi (non blocca mai; gli scatti di pioggia restano in memoria)
  if (WiFi.status() != WL_CONNECTED) {
    if (offlineDalMs == 0) offlineDalMs = millis();
    if (millis() - offlineDalMs > 900000UL) {   // 15 minuti offline: apre il portale (protetto da password)
      avviaCaptivePortal();
    }
    if (millis() - ultimoCheckWiFiMs > 12000) {
      ultimoCheckWiFiMs = millis();
      lampeggiaLED(false, false, true, 1, 100);
      WiFi.disconnect();
      WiFi.reconnect();
    }
    return;
  }
  offlineDalMs = 0;

  // 0. REGISTRAZIONE: finche' il server non assegna ID e token non si inviano dati
  if (idStazione == 0) {
    if (ultimoTentativoRegMs == 0 || millis() - ultimoTentativoRegMs >= INTERVALLO_REGISTRAZIONE_MS) {
      ultimoTentativoRegMs = millis();
      if (ultimoTentativoRegMs == 0) ultimoTentativoRegMs = 1;
      setLED(false, true, true);                                          // Ciano: registrazione in corso
      if (registraStazione()) lampeggiaLED(false, true, false, 4, 150);   // 4 verdi: ID ricevuto
      else                    lampeggiaLED(true, false, false, 2, 300);   // 2 rossi: riprova tra 30 s
      setLED(false, false, false);
    }
    return;
  }

  // 1. HEARTBEAT
  if (millis() - ultimoHeartbeatMs >= intervalloHeartbeatMs) {
    ultimoHeartbeatMs = millis();
    String hb = intestazioneJSON("heartbeat", false) + campiRete() + "}";
    String risposta;
    int codice = postJSON(hb, risposta, 6000);
    if (codice > 0) elaboraOrdiniServer(risposta);
    else DBG("Heartbeat non riuscito (%d)%s\n", codice, connessioneSicura() ? ": rete assente o certificato del server non valido" : "");
    if (idStazione == 0) return;
  }

  // 2. LETTURA E INVIO SENSORI
  if ((sistemaAttivo && (millis() - ultimoInvioSensoriMs >= intervalloSensoriMs)) || forzaLetturaImmediata) {
    ultimoInvioSensoriMs = millis();
    // Ci ricordiamo PRIMA di azzerarlo se questa lettura è stata chiesta dal server ("Misura ora"):
    // il valore finisce nel campo "forzata" del pacchetto dati (colonna misure.forzata nel DB).
    bool letturaForzata = forzaLetturaImmediata;
    forzaLetturaImmediata = false;

    setLED(true, true, false); // Giallo fisso: lettura sensori
    delay(250);

    // DHT11: fino a 3 tentativi; se fallisce si invia null, non 0
    float tempAria = NAN, umidAria = NAN;
    for (int i = 0; i < 3; i++) {
      tempAria = dht.readTemperature();
      umidAria = dht.readHumidity();
      if (!isnan(tempAria) && !isnan(umidAria)) break;
      delay(1100);
    }
    bool dhtOk = !isnan(tempAria) && !isnan(umidAria);
    DBG("DHT11: %s T=%.1f U=%.1f\n", dhtOk ? "ok" : "ERRORE", tempAria, umidAria);

    DatiSuolo suolo = leggiSensoreNPK();
    if (!suolo.valido) {
      lampeggiaLED(true, false, false, 3, 500); // Rosso lento: il sensore suolo non risponde
    }

    noInterrupts();
    unsigned long scattiDaInviare = scattiPioggia;
    interrupts();
    float mmPioggia = scattiDaInviare * cfgMmScatto;

    setLED(true, false, true); // Viola fisso: invio
    bool s = suolo.valido;
    String payload = intestazioneJSON("dati", false) + ",";
    payload += campo("temp_aria",  tempAria,            1, dhtOk) + ",";
    payload += campo("umid_aria",  umidAria,            1, dhtOk) + ",";
    payload += campo("temp_suolo", suolo.temperatura,   1, s) + ",";
    payload += campo("umid_suolo", suolo.umidita,       1, s) + ",";
    payload += campo("ec_suolo",   suolo.conducibilita, 0, s) + ",";
    payload += campo("ph_suolo",   suolo.ph,            2, s && suolo.phAffidabile) + ",";
    payload += campo("azoto",      suolo.azoto,         0, s) + ",";
    payload += campo("fosforo",    suolo.fosforo,       0, s) + ",";
    payload += campo("potassio",   suolo.potassio,      0, s) + ",";
    payload += "\"pioggia_mm\":" + String(mmPioggia, 4) + ",";
    payload += "\"scatti\":" + String(scattiDaInviare) + ",";
    payload += "\"dht_ok\":" + String(dhtOk ? "true" : "false") + ",";
    payload += "\"npk_ok\":" + String(s ? "true" : "false") + ",";
    payload += "\"forzata\":" + String(letturaForzata ? "true" : "false");   // true = lettura da "Misura ora"
    payload += "}";

    String risposta;
    int codice = postJSON(payload, risposta, 8000);
    DBG("Invio dati -> HTTP %d\n", codice);
    if (codice == 200) {
      noInterrupts();
      scattiPioggia -= scattiDaInviare;   // la pioggia si azzera solo se il server ha confermato
      interrupts();
      elaboraOrdiniServer(risposta);
      lampeggiaLED(false, true, false, 3, 200); // 3 verdi: salvato
    } else {
      if (codice > 0) elaboraOrdiniServer(risposta);
      lampeggiaLED(true, false, false, 8, 120); // Rosso veloce: invio non riuscito
    }
    setLED(false, false, false);
  }
}
