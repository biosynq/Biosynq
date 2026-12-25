<?php
// Pagina di calibrazione della sonda del suolo. Un solo file, da caricare su Altervista nella cartella esp/.
//   POST                  la stazione manda una lettura (JSON)
//   GET ?da=<millisecondi> il browser chiede le letture piu' nuove di quell'istante
//   GET                   la pagina da guardare
// Le letture stanno in un file di testo accanto a questo: niente database.
$archivio = __DIR__ . '/calibrazione_dati.txt';
$campi = array('ok', 'umid', 'temp', 'ec', 'ph', 'n', 'p', 'k');
header('Cache-Control: no-store');

if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    header('Content-Type: text/plain');
    $dati = json_decode(file_get_contents('php://input', false, null, 0, 1000), true);
    $riga = array(sprintf('%.0f', microtime(true) * 1000));      // ora del server in millisecondi
    foreach ($campi as $c) {
        // Solo numeri: la pagina e' pubblica, quindi nel file non deve poter entrare altro
        if (!is_array($dati) || !isset($dati[$c]) || !is_numeric($dati[$c])) { http_response_code(400); exit('dati non validi'); }
        $riga[] = (float)$dati[$c];
    }
    $f = fopen($archivio, 'c+');
    if (!$f || !flock($f, LOCK_EX)) { http_response_code(500); exit('file non scrivibile'); }
    if (fstat($f)['size'] > 400000) {                             // circa 2-3 ore: si tengono le ultime 3000 letture
        $righe = array_slice(explode("\n", trim(stream_get_contents($f))), -3000);
        ftruncate($f, 0);
        rewind($f);
        fwrite($f, implode("\n", $righe) . "\n");
    }
    fseek($f, 0, SEEK_END);
    fwrite($f, implode(',', $riga) . "\n");
    fclose($f);                                                   // chiudendo si libera anche il blocco
    exit('ok');
}

if (isset($_GET['da'])) {
    header('Content-Type: application/json');
    $da = (float)$_GET['da'];
    $nuove = array();
    if (is_file($archivio) && ($f = fopen($archivio, 'r'))) {
        flock($f, LOCK_SH);
        while (($riga = fgets($f)) !== false) {
            $v = array_map('floatval', explode(',', trim($riga)));
            if (count($v) === 9 && $v[0] > $da) $nuove[] = $v;
        }
        fclose($f);
    }
    exit(json_encode(array('ora' => round(microtime(true) * 1000), 'righe' => array_slice($nuove, -3000))));
}
header('Content-Type: text/html; charset=utf-8');
?>
<!DOCTYPE html>
<html lang="it">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Calibrazione sonda</title>
<style>
  body { font-family: system-ui, sans-serif; margin: 0 auto; padding: 16px; max-width: 900px; color: #1d2b22; background: #f6f8f5; }
  h1 { font-size: 22px; margin: 0 0 4px; } h2 { font-size: 17px; margin: 28px 0 8px; }
  #stato { font-weight: 600; } .bene { color: #1b7a3d; } .male { color: #b3261e; }
  #valori { display: grid; grid-template-columns: repeat(auto-fit, minmax(150px, 1fr)); gap: 10px; margin-top: 14px; }
  .v { background: #fff; border: 1px solid #d5ddd6; border-radius: 8px; padding: 10px 12px; }
  .v b { display: block; font-size: 32px; font-variant-numeric: tabular-nums; } .v small { color: #55635a; display: block; }
  canvas { width: 100%; height: 200px; background: #fff; border: 1px solid #d5ddd6; border-radius: 8px; }
  select, input, button { font: inherit; padding: 8px; margin: 0 6px 6px 0; } input { width: 80px; }
  .tab { overflow-x: auto; } table { border-collapse: collapse; background: #fff; width: 100%; }
  td, th { border: 1px solid #d5ddd6; padding: 6px 8px; text-align: right; } td:first-child, th:first-child { text-align: left; }
</style>
</head>
<body>
<h1>Calibrazione sonda</h1>
<div id="stato">In attesa di dati...</div>
<div id="valori"></div>

<h2>Andamento degli ultimi 5 minuti
  <select id="grafico"><option value="4">pH</option><option value="3">EC</option><option value="1">Umidità</option><option value="2">Temperatura</option></select></h2>
<canvas id="tela"></canvas>

<h2>Salva un punto</h2>
<p>Quando i valori sono fermi scegli il liquido e salva: si registra la media degli ultimi 30 secondi.</p>
<select id="liquido"></select>
<label>pH vero <input id="phVero" inputmode="decimal"></label>
<label>EC vera <input id="ecVera" inputmode="decimal"></label>
<button id="salva">Salva punto</button>
<div class="tab"><table><thead><tr><th>Liquido</th><th>Ora</th><th>Temp</th><th>pH vero</th><th>pH letto</th><th>EC vera</th><th>EC letta</th><th>N / P / K</th><th></th></tr></thead><tbody id="punti"></tbody></table></div>
<p id="risultato"></p>
<button id="csvPunti">Scarica i punti (CSV)</button><button id="csvTutto">Scarica tutte le letture (CSV)</button>

<script>
const $ = id => document.getElementById(id)
const NOMI = ['', 'Umidità %', 'Temperatura °C', 'EC µS/cm', 'pH', 'N', 'P', 'K']   // stessa posizione dei valori in una riga, meno 1
const DECIMALI = [0, 1, 1, 0, 1, 0, 0, 0]
const LIQUIDI = [['Cremor tartaro', '3.56', ''], ['Acqua in bottiglia', '', ''], ['Bicarbonato', '8.3', ''], ['Acqua distillata', '', '0'],
  ['Sale: 0,2 ml', '', '210'], ['Sale: 1 ml', '', '1000'], ['Sale: 2 ml', '', '1950'], ['Sabbia + cremor tartaro', '3.56', ''], ['Sabbia + bicarbonato', '8.3', ''], ['Altro', '', '']]
let righe = []          // ogni riga: [ora, ok, umid, temp, ec, ph, n, p, k]
let scarto = 0          // differenza tra l'orologio del server e quello del browser
let punti = []
try { punti = JSON.parse(localStorage.getItem('punti')) || [] } catch (e) { punti = [] }

const media = a => a.reduce((s, x) => s + x, 0) / a.length
const ultime = ms => righe.filter(r => r[1] && r[0] > Date.now() + scarto - ms)
const numero = t => t.trim() === '' || isNaN(t.replace(',', '.')) ? null : Number(t.replace(',', '.'))
const scritto = (x, d) => x === null ? '' : x.toFixed(d).replace('.', ',')

function mostra() {
  const ultima = righe[righe.length - 1]
  if (!ultima) return
  const eta = Math.max(0, Math.round((Date.now() + scarto - ultima[0]) / 1000))
  $('stato').textContent = eta > 10 ? `Nessun dato da ${eta} secondi` : ultima[1] ? `In ricezione (ultimo dato ${eta} s fa)` : 'La stazione trasmette, ma la sonda non risponde'
  $('stato').className = eta > 10 || !ultima[1] ? 'male' : 'bene'
  const recenti = ultime(30000)
  $('valori').innerHTML = NOMI.map((nome, i) => {
    if (!i) return ''
    const a = recenti.map(r => r[i + 1]), d = DECIMALI[i]
    const sotto = a.length ? `media 30 s: ${scritto(media(a), d + 1)}</small><small>da ${scritto(Math.min(...a), d)} a ${scritto(Math.max(...a), d)}` : 'nessuna lettura recente'
    return `<div class="v">${nome}<b>${ultima[1] ? scritto(ultima[i + 1], d) : '–'}</b><small>${sotto}</small></div>`
  }).join('')
  disegna()
}

function disegna() {
  const c = $('tela'), k = window.devicePixelRatio || 1, w = c.clientWidth, h = c.clientHeight
  c.width = w * k; c.height = h * k
  const g = c.getContext('2d'); g.scale(k, k)
  const colonna = Number($('grafico').value) + 1, a = ultime(300000)
  if (a.length < 2) return
  const valori = a.map(r => r[colonna]), fine = Date.now() + scarto
  const margine = colonna === 5 ? 0.3 : Math.max(1, (Math.max(...valori) - Math.min(...valori)) * 0.1)
  const min = Math.min(...valori) - margine, max = Math.max(...valori) + margine
  g.fillStyle = '#55635a'; g.font = '12px system-ui'
  g.fillText(scritto(max, 1), 4, 14); g.fillText(scritto(min, 1), 4, h - 6)
  g.strokeStyle = '#1b7a3d'; g.lineWidth = 2; g.beginPath()
  a.forEach((r, i) => g[i ? 'lineTo' : 'moveTo'](50 + (w - 58) * (1 - (fine - r[0]) / 300000), 10 + (h - 20) * (max - r[colonna]) / (max - min)))
  g.stroke()
}

// Retta che passa meglio tra i punti: vero = a * letto + b
function retta(coppie) {
  const mx = media(coppie.map(c => c[0])), my = media(coppie.map(c => c[1]))
  const sxx = coppie.reduce((s, c) => s + (c[0] - mx) ** 2, 0)
  const a = coppie.reduce((s, c) => s + (c[0] - mx) * (c[1] - my), 0) / sxx
  return { a, b: my - a * mx, sxx, peggiore: Math.max(...coppie.map(c => Math.abs(c[1] - (a * c[0] + my - a * mx)))) }
}

function mostraPunti() {
  $('punti').replaceChildren(...punti.map((p, i) => {
    const tr = document.createElement('tr')
    for (const t of [p.nome, new Date(p.ora).toLocaleTimeString('it-IT'), scritto(p.temp, 1), scritto(p.phVero, 2), scritto(p.ph, 2), scritto(p.ecVera, 0), scritto(p.ec, 0), `${scritto(p.n, 0)} / ${scritto(p.p, 0)} / ${scritto(p.k, 0)}`]) tr.insertCell().textContent = t
    const x = document.createElement('button'); x.textContent = 'Togli'
    x.onclick = () => { punti.splice(i, 1); ricorda() }
    tr.insertCell().append(x)
    return tr
  }))
  const testi = []
  for (const [nome, letto, vero, d] of [['pH', 'ph', 'phVero', 2], ['EC', 'ec', 'ecVera', 0]]) {
    const coppie = punti.filter(p => p[vero] !== null).map(p => [p[letto], p[vero]])
    if (coppie.length < 2) continue
    const r = retta(coppie)
    testi.push(r.sxx < 0.01 ? `${nome}: la sonda legge sempre lo stesso valore, non si può correggere.`
      : `${nome} vero = ${scritto(r.a, 3)} × letto ${r.b < 0 ? '−' : '+'} ${scritto(Math.abs(r.b), 2)}` + (coppie.length > 2 ? ` (errore massimo sui punti: ${scritto(r.peggiore, d)})` : ' (con 2 punti non si può sapere se è affidabile)'))
  }
  $('risultato').innerText = testi.join('\n')
}
function ricorda() { localStorage.setItem('punti', JSON.stringify(punti)); mostraPunti() }

function scarica(nome, intestazione, dati) {
  const testo = '\uFEFF' + [intestazione, ...dati].map(r => r.map(x => typeof x === 'number' ? String(x).replace('.', ',') : x === null ? '' : x).join(';')).join('\r\n')
  const a = document.createElement('a')
  a.href = URL.createObjectURL(new Blob([testo], { type: 'text/csv' })); a.download = nome; a.click()
}

$('liquido').append(...LIQUIDI.map((l, i) => new Option(l[0], i)))
$('liquido').onchange = () => { const l = LIQUIDI[$('liquido').value]; $('phVero').value = l[1]; $('ecVera').value = l[2] }
$('liquido').onchange()
$('grafico').onchange = disegna
$('salva').onclick = () => {
  const a = ultime(30000)
  if (a.length < 5) return alert('Troppo poche letture negli ultimi 30 secondi: aspetta che la stazione trasmetta.')
  const m = i => media(a.map(r => r[i]))
  punti.push({ nome: LIQUIDI[$('liquido').value][0], ora: Date.now(), phVero: numero($('phVero').value), ecVera: numero($('ecVera').value), umid: m(2), temp: m(3), ec: m(4), ph: m(5), n: m(6), p: m(7), k: m(8) })
  ricorda()
}
const quando = ms => new Date(ms).toLocaleString('it-IT').replace(',', '')
$('csvPunti').onclick = () => scarica('punti-calibrazione.csv', ['Liquido', 'Ora', 'pH vero', 'pH letto', 'EC vera', 'EC letta', 'Temperatura', 'Umidità', 'N', 'P', 'K'],
  punti.map(p => [p.nome, quando(p.ora), p.phVero, p.ph, p.ecVera, p.ec, p.temp, p.umid, p.n, p.p, p.k]))
$('csvTutto').onclick = () => scarica('letture-calibrazione.csv', ['Ora', 'Sonda ok', 'Umidità', 'Temperatura', 'EC', 'pH', 'N', 'P', 'K'], righe.map(r => [quando(r[0]), ...r.slice(1)]))

async function aggiorna() {
  try {
    const r = await (await fetch('?da=' + (righe.length ? righe[righe.length - 1][0] : 0), { cache: 'no-store' })).json()
    scarto = r.ora - Date.now()
    righe = righe.concat(r.righe).slice(-10000)
    mostra()
  } catch (e) { $('stato').textContent = 'Il sito non risponde, riprovo...'; $('stato').className = 'male' }
  setTimeout(aggiorna, 1000)
}
mostraPunti()
aggiorna()
</script>
</body>
</html>
