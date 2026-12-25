// =====================================================================
// BIOSYNQ - Prepara un aggiornamento del firmware da distribuire a distanza
//
// Uso (dalla cartella del progetto):   node firmware/pubblica.mjs
//   con --calibrazione prepara la versione di prova che manda la sonda alla pagina web ogni secondo
// Prima: aumentare di 1 FW_BUILD in firmware/espfw/espfw.ino e provare la versione sulla scheda col cavo USB.
//
// Cosa fa: compila SENZA la password del portale, controlla, firma e scrive due file in
// backend/src/main/resources/firmware. Le stazioni li ricevono solo dopo commit, push e
// dopo aver impostato FIRMWARE_STAZIONI su Render.
//
// Impostazioni facoltative (variabili d'ambiente):
//   CHIAVE_FIRMWARE  percorso della chiave privata (predefinito: ../chiave-firmware/firma_privata.pem, FUORI dal progetto)
//   ARDUINO_CLI      percorso di arduino-cli (predefinito: quello dentro Arduino IDE)
// =====================================================================
import { execFileSync } from 'node:child_process'
import { createHash, createPrivateKey, createPublicKey, sign, verify } from 'node:crypto'
import { existsSync, mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'

const FIRMWARE = dirname(fileURLToPath(import.meta.url))      // la cartella di questo script
const PROGETTO = dirname(FIRMWARE)
const SKETCH   = join(FIRMWARE, 'espfw')
const CALIBRAZIONE = process.argv.includes('--calibrazione')   // true = versione di prova, NON per l'uso normale
const USCITA   = join(PROGETTO, 'backend', 'src', 'main', 'resources', 'firmware')

// Si ferma con un messaggio chiaro: finché tutto non è a posto non viene scritto nessun file.
function errore(testo) {
  console.error('\nERRORE: ' + testo)
  process.exit(1)
}

// --- 1. Numero di versione: deve essere più alto dell'ultimo pubblicato ---
const sorgente = readFileSync(join(SKETCH, 'espfw.ino'), 'utf8')
const build = Number(sorgente.match(/^#define FW_BUILD\s+(\d+)/m)?.[1])
if (!build) errore('FW_BUILD non trovato in espfw.ino')
const fileDescrizione = join(USCITA, 'stazione.properties')
if (existsSync(fileDescrizione)) {
  const pubblicato = Number(readFileSync(fileDescrizione, 'utf8').match(/^build=(\d+)/m)?.[1])
  if (build <= pubblicato) errore(`FW_BUILD è ${build}, ma la versione ${pubblicato} è già pubblicata: aumentalo di 1`)
}

// --- 2. Chiave privata: deve essere la compagna di quella pubblica scritta nel firmware ---
const fileChiave = process.env.CHIAVE_FIRMWARE ?? join(PROGETTO, '..', 'chiave-firmware', 'firma_privata.pem')
if (!existsSync(fileChiave)) errore('chiave privata non trovata: ' + fileChiave)
const privata = createPrivateKey(readFileSync(fileChiave))
const righe = sorgente.match(/CHIAVE_PUBBLICA_FIRMWARE\[\] =\s*((?:\s*"[^"]*")+)/)?.[1] ?? ''
const pubblica = createPublicKey([...righe.matchAll(/"([^"]*)"/g)].map(r => r[1].replace('\\n', '\n')).join(''))
const impostaDer = { type: 'spki', format: 'der' }
if (!createPublicKey(privata).export(impostaDer).equals(pubblica.export(impostaDer)))
  errore('la chiave privata non corrisponde a quella pubblica scritta in espfw.ino')

// --- 3. Compilazione in una cartella temporanea ---
const arduino = [
  process.env.ARDUINO_CLI,
  'A:/SVILUPPO/Arduino IDE/resources/app/lib/backend/resources/arduino-cli.exe',
  'C:/Program Files/Arduino IDE/resources/app/lib/backend/resources/arduino-cli.exe',
  join(process.env.LOCALAPPDATA ?? '', 'Programs/Arduino IDE/resources/app/lib/backend/resources/arduino-cli.exe'),
].find(p => p && existsSync(p))
if (!arduino) errore('arduino-cli non trovato: scrivi il suo percorso nella variabile ARDUINO_CLI')

console.log(`Compilo la versione ${build}${CALIBRAZIONE ? ' di CALIBRAZIONE' : ''} (la prima volta possono volerci diversi minuti)...`)
const cartella = mkdtempSync(join(tmpdir(), 'biosynq-fw-'))
let programma
try {
  execFileSync(arduino, ['compile', '--fqbn', 'esp32:esp32:esp32s3', '--build-path', cartella,
    // RILASCIO_OTA: il .ino non include segreti.h, quindi la password non può finire nel file
    '--build-property', 'compiler.cpp.extra_flags=-DRILASCIO_OTA' + (CALIBRAZIONE ? ' -DCALIBRAZIONE' : ''), SKETCH], { stdio: ['ignore', 'ignore', 'inherit'] })
  programma = readFileSync(join(cartella, 'espfw.ino.bin'))
} catch {
  errore('la compilazione non è riuscita (vedi i messaggi qui sopra)')
} finally {
  rmSync(cartella, { recursive: true, force: true })          // solo la cartella temporanea creata qui
}

// --- 4. Controlli sul file ---
// Ogni programma per ESP32 comincia col byte E9; il byte 12 dice per quale chip è (9 = ESP32-S3).
if (programma[0] !== 0xE9 || programma[12] !== 9) errore('il file compilato non è un programma per ESP32-S3')
const spazio = Number(readFileSync(join(SKETCH, 'partitions.csv'), 'utf8').match(/^app1,.*,\s*(0x[0-9A-Fa-f]+)\s*$/m)?.[1])
if (!(programma.length <= spazio)) errore(`il programma (${programma.length} byte) non sta nello spazio disponibile (${spazio})`)
const fileSegreti = join(SKETCH, 'segreti.h')
const password = existsSync(fileSegreti) && readFileSync(fileSegreti, 'utf8').match(/AP_PASS_DEFAULT\s+"([^"]+)"/)?.[1]
if (password && programma.includes(password)) errore('la password del portale è finita nel file: non lo pubblico')

// --- 5. Impronta e firma. Il testo firmato deve essere identico a quello di firmaValida() nel firmware ---
const sha256 = createHash('sha256').update(programma).digest('hex')
const testo = Buffer.from(`biosynq|${build}|${programma.length}|${sha256}`)
const firma = sign('sha256', testo, privata)
if (!verify('sha256', testo, pubblica, firma)) errore('la firma non risulta valida')

// --- 6. Scrittura dei due file ---
mkdirSync(USCITA, { recursive: true })
writeFileSync(join(USCITA, 'stazione.bin'), programma)
writeFileSync(fileDescrizione, `# Creato da firmware/pubblica.mjs: non modificare a mano\nbuild=${build}\nsha256=${sha256}\nfirma=${firma.toString('hex')}\n`)
console.log(`\nVersione ${build}${CALIBRAZIONE ? ' di CALIBRAZIONE' : ''} pronta: ${programma.length} byte (${Math.round(programma.length / spazio * 100)}% dello spazio).`)
console.log('Ora: commit e push della cartella backend/src/main/resources/firmware,')
console.log('poi su Render FIRMWARE_STAZIONI = id della stazione di prova; quando va bene, "tutte".')
