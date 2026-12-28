/**
 * Tablero de cortes de luz.
 * El teléfono manda su historial (doPost) y la página lo muestra con filtro de fechas (doGet).
 * Hay dos claves separadas: la del teléfono solo escribe, la de la vista solo lee.
 */
/** Título de la página. Cambialo por el nombre de tu lugar. */
const TITULO = 'Monitor de luz';
const HOJA_CORTES = 'Cortes';
const HOJA_ESTADO = 'Estado';
const HOJA_ENLACES = 'Enlaces';
const ENCABEZADO = ['ID', 'Se cortó', 'Volvió', 'Duración (min)', 'Tipo',
  'Batería al cortarse (%)', 'Batería al volver (%)', 'Actualizado'];
const MAX_EVENTOS = 101;

function onOpen() {
  SpreadsheetApp.getUi().createMenu('Monitor de luz')
    .addItem('1. Preparar planilla', 'preparar')
    .addItem('2. Ver enlaces', 'verEnlaces')
    .addToUi();
}

/** Crea las hojas y las claves. Se puede repetir: no borra datos ni cambia claves. */
function preparar() {
  const libro = SpreadsheetApp.getActive();
  libro.setSpreadsheetTimeZone('America/Argentina/Buenos_Aires');
  let cortes = libro.getSheetByName(HOJA_CORTES);
  if (!cortes) {
    cortes = libro.insertSheet(HOJA_CORTES);
    cortes.getRange('A:A').setNumberFormat('0');
    cortes.getRange('B:C').setNumberFormat('dd/mm/yyyy hh:mm');
    cortes.getRange('H:H').setNumberFormat('dd/mm/yyyy hh:mm');
  }
  encabezar_(cortes);
  if (!libro.getSheetByName(HOJA_ESTADO)) {
    libro.insertSheet(HOJA_ESTADO).getRange(1, 1, 3, 2)
      .setValues([['Estado', ''], ['Batería (%)', ''], ['Último dato del teléfono', '']]);
  }
  const props = PropertiesService.getScriptProperties();
  props.setProperty('LIBRO', libro.getId());
  ['CLAVE_TELEFONO', 'CLAVE_VISTA'].forEach(function (nombre) {
    if (!props.getProperty(nombre)) props.setProperty(nombre, Utilities.getUuid().replace(/-/g, ''));
  });
  libro.toast('Listo. Ahora implementá la aplicación web y después usá "Ver enlaces".', 'Monitor de luz');
}

/** Los cortes se leen desde la fila 2: sin encabezado, el primero quedaría afuera del tablero. */
function encabezar_(hoja) {
  if (hoja.getRange(1, 1).getValue() === ENCABEZADO[0]) return;
  if (hoja.getLastRow() > 0) hoja.insertRowBefore(1);
  hoja.getRange(1, 1, 1, ENCABEZADO.length).setValues([ENCABEZADO]).setFontWeight('bold');
  hoja.setFrozenRows(1);
}

/** Pide la URL que da Google al implementar y deja los dos enlaces en la hoja Enlaces. */
function verEnlaces() {
  const ui = SpreadsheetApp.getUi();
  const props = PropertiesService.getScriptProperties();
  if (!props.getProperty('CLAVE_VISTA')) preparar();
  const respuesta = ui.prompt('Enlaces del monitor',
    'Pegá la URL de la aplicación web, la que termina en /exec:', ui.ButtonSet.OK_CANCEL);
  if (respuesta.getSelectedButton() !== ui.Button.OK) return;
  const url = respuesta.getResponseText().trim();
  if (!/^https:\/\/script\.google\.com\/macros\/s\/[A-Za-z0-9_-]{20,200}\/exec$/.test(url)) {
    ui.alert('Esa dirección no sirve. Tiene que empezar con https://script.google.com/macros/s/ y terminar en /exec.');
    return;
  }
  const libro = SpreadsheetApp.getActive();
  const hoja = libro.getSheetByName(HOJA_ENLACES) || libro.insertSheet(HOJA_ENLACES);
  hoja.getRange(1, 1, 2, 2).setValues([
    ['Para cargar en el teléfono', url + '?k=' + props.getProperty('CLAVE_TELEFONO') + '&v=' + props.getProperty('CLAVE_VISTA')],
    ['Para ver el tablero', url.replace('/macros/', '/a/~/macros/') + '?v=' + props.getProperty('CLAVE_VISTA')]
  ]);
  libro.setActiveSheet(hoja);
}

/** Dentro de la aplicación web no hay planilla activa: se abre por su identificador. */
function libro_() {
  return SpreadsheetApp.openById(PropertiesService.getScriptProperties().getProperty('LIBRO'));
}

function doPost(e) {
  return ContentService.createTextOutput(recibir_(e && e.postData && e.postData.contents))
    .setMimeType(ContentService.MimeType.TEXT);
}

function recibir_(texto) {
  let datos;
  try { datos = JSON.parse(texto); } catch (error) { return 'datos inválidos'; }
  const clave = PropertiesService.getScriptProperties().getProperty('CLAVE_TELEFONO');
  if (!datos || !clave || datos.k !== clave) return 'clave incorrecta';
  if (!Array.isArray(datos.eventos) || datos.eventos.length > MAX_EVENTOS ||
      !datos.eventos.every(eventoValido_)) return 'datos inválidos';

  const candado = LockService.getScriptLock();
  if (!candado.tryLock(20000)) return 'ocupado';
  try {
    const libro = libro_();
    const hoja = libro.getSheetByName(HOJA_CORTES);
    encabezar_(hoja);
    const ultima = hoja.getLastRow();
    const filas = ultima > 1 ? hoja.getRange(2, 1, ultima - 1, ENCABEZADO.length).getValues() : [];
    const porId = {};
    filas.forEach(function (fila, i) { porId[String(fila[0])] = i; });
    const ahora = new Date();
    const nuevas = [];
    datos.eventos.slice().sort(function (a, b) { return a.corte - b.corte; }).forEach(function (evento) {
      const fila = aFila_(evento, ahora);
      const i = porId[String(evento.corte)];
      if (i === undefined) nuevas.push(fila);
      // Un corte ya cerrado no se reabre si llega tarde un envío viejo.
      else if (evento.vuelta !== null && !filas[i][2]) {
        hoja.getRange(i + 2, 1, 1, ENCABEZADO.length).setValues([fila]);
      }
    });
    if (nuevas.length) {
      hoja.getRange(hoja.getLastRow() + 1, 1, nuevas.length, ENCABEZADO.length).setValues(nuevas);
    }
    libro.getSheetByName(HOJA_ESTADO).getRange(1, 2, 3, 1).setValues([
      [String(datos.estado || '').slice(0, 30)],
      [porcentaje_(datos.bateria) ? datos.bateria : ''],
      [ahora]
    ]);
    SpreadsheetApp.flush();
    return 'OK';
  } finally {
    candado.releaseLock();
  }
}

function eventoValido_(ev) {
  const fecha = function (x) { return Number.isInteger(x) && x > 1.6e12 && x < 4.2e12; };
  return !!ev && fecha(ev.corte) && (ev.vuelta === null || (fecha(ev.vuelta) && ev.vuelta >= ev.corte)) &&
    typeof ev.micro === 'boolean';
}

function porcentaje_(x) { return Number.isInteger(x) && x >= 0 && x <= 100; }

function aFila_(ev, ahora) {
  return [
    ev.corte,
    new Date(ev.corte),
    ev.vuelta === null ? '' : new Date(ev.vuelta),
    ev.vuelta === null ? '' : Math.round((ev.vuelta - ev.corte) / 6000) / 10,
    ev.micro ? 'Microcorte' : 'Corte',
    porcentaje_(ev.bateriaInicio) ? ev.bateriaInicio : '',
    porcentaje_(ev.bateriaFin) ? ev.bateriaFin : '',
    ahora
  ];
}

function doGet(e) {
  const vista = e && e.parameter && e.parameter.v;
  if (!vistaValida_(vista)) return HtmlService.createHtmlOutput('Enlace no válido.');
  const plantilla = HtmlService.createTemplate(PAGINA);
  plantilla.clave = vista;
  plantilla.titulo = TITULO;
  return plantilla.evaluate()
    .setTitle(TITULO)
    .addMetaTag('viewport', 'width=device-width, initial-scale=1');
}

function vistaValida_(clave) {
  const esperada = PropertiesService.getScriptProperties().getProperty('CLAVE_VISTA');
  return !!esperada && clave === esperada;
}

/** La llama la página. Devuelve fechas en milisegundos para no depender de la zona del navegador. */
function obtenerDatos(clave) {
  if (!vistaValida_(clave)) throw new Error('Enlace no válido');
  const libro = libro_();
  const hoja = libro.getSheetByName(HOJA_CORTES);
  const ultima = hoja.getLastRow();
  const filas = ultima > 1 ? hoja.getRange(2, 1, ultima - 1, ENCABEZADO.length).getValues() : [];
  const estado = libro.getSheetByName(HOJA_ESTADO).getRange(1, 2, 3, 1).getValues();
  return {
    estado: String(estado[0][0]),
    bateria: estado[1][0] === '' ? null : Number(estado[1][0]),
    ultimo: estado[2][0] ? new Date(estado[2][0]).getTime() : null,
    cortes: filas.filter(function (f) { return f[0]; }).map(function (f) {
      return {
        corte: Number(f[0]),
        vuelta: f[2] ? new Date(f[2]).getTime() : null,
        micro: f[4] === 'Microcorte',
        bateriaInicio: f[5] === '' ? null : Number(f[5]),
        bateriaFin: f[6] === '' ? null : Number(f[6])
      };
    })
  };
}

/** Página del tablero. */
const PAGINA = `<!DOCTYPE html>
<html lang="es-AR">
<head>
<base target="_top">
<style>
  :root { --tinta:#1d2733; --suave:#5b6876; --linea:#d9dfe5; --fondo:#f4f6f8; --caja:#fff; --ok:#12724a; --mal:#b3261e; --acento:#1f5fa8; }
  @media (prefers-color-scheme: dark) { :root { --tinta:#e8edf2; --suave:#a3afbb; --linea:#36424e; --fondo:#141a20; --caja:#1d252d; --ok:#5fd0a0; --mal:#ff9a90; --acento:#8abcf5; color-scheme:dark; } }
  * { box-sizing:border-box; }
  body { margin:0; background:var(--fondo); color:var(--tinta); font:16px/1.45 system-ui,sans-serif; }
  main { max-width:920px; margin:0 auto; padding:20px 16px 48px; }
  h1 { font-size:1.3rem; margin:0; }
  #estado { font-size:1.7rem; font-weight:700; margin:12px 0 2px; }
  .ok { color:var(--ok); } .mal { color:var(--mal); }
  .suave { color:var(--suave); font-size:.9rem; margin:0; }
  h2 { font-size:1rem; margin:0; }
  .resumen { display:grid; grid-template-columns:1fr 1fr; gap:12px; margin:20px 0 28px; }
  .resumen div { padding:14px 16px; background:var(--caja); border:1px solid var(--linea); border-radius:10px; }
  .resumen h2 { color:var(--suave); font-size:.85rem; font-weight:600; }
  .grande { margin:4px 0 2px; font-size:1.35rem; font-weight:700; line-height:1.2; }
  form { display:flex; flex-wrap:wrap; gap:12px; align-items:end; margin:12px 0 16px; }
  label { display:grid; gap:4px; font-size:.9rem; color:var(--suave); }
  input[type=date], button { font:inherit; min-height:44px; padding:8px 12px; border:1px solid var(--linea); border-radius:8px; background:var(--caja); color:var(--tinta); }
  button { cursor:pointer; }
  button[aria-pressed=true] { border-color:var(--acento); color:var(--acento); font-weight:600; }
  :focus-visible { outline:3px solid var(--acento); outline-offset:2px; }
  .rapidos { display:flex; flex-wrap:wrap; gap:8px; }
  .casilla { display:flex; align-items:center; gap:8px; min-height:44px; }
  .casilla input { width:20px; height:20px; }
  dl { display:grid; grid-template-columns:repeat(auto-fit,minmax(150px,1fr)); gap:16px; margin:0 0 20px; padding:16px; background:var(--caja); border:1px solid var(--linea); border-radius:10px; }
  dt { color:var(--suave); font-size:.85rem; } dd { margin:0; font-size:1.35rem; font-weight:650; font-variant-numeric:tabular-nums; }
  table { width:100%; border-collapse:collapse; background:var(--caja); border:1px solid var(--linea); font-variant-numeric:tabular-nums; }
  th,td { text-align:left; padding:10px 12px; border-bottom:1px solid var(--linea); }
  th { color:var(--suave); font-size:.85rem; font-weight:600; }
  #vacio { padding:24px 0; }
  @media (max-width:640px) {
    thead { position:absolute; clip-path:inset(50%); width:1px; height:1px; overflow:hidden; }
    tr { display:block; padding:10px 12px; border-bottom:1px solid var(--linea); }
    td { display:flex; justify-content:space-between; gap:16px; border:0; padding:3px 0; }
    td::before { content:attr(data-t); color:var(--suave); }
  }
</style>
</head>
<body>
<main>
  <h1><?= titulo ?></h1>
  <p id="estado" role="status">Cargando…</p>
  <p id="ultimo" class="suave"></p>
  <section class="resumen" aria-label="Resumen">
    <div><h2>Últimas 24 horas</h2><p class="grande" id="r-1">–</p><p class="suave" id="n-1"></p></div>
    <div><h2>Últimos 7 días</h2><p class="grande" id="r-7">–</p><p class="suave" id="n-7"></p></div>
  </section>
  <h2>Todos los cortes</h2>
  <form id="filtro">
    <label>Desde <input type="date" id="desde"></label>
    <label>Hasta <input type="date" id="hasta"></label>
    <div class="rapidos" role="group" aria-label="Períodos rápidos">
      <button type="button" data-dias="7">7 días</button>
      <button type="button" data-dias="30">30 días</button>
      <button type="button" data-dias="365">12 meses</button>
      <button type="button" data-dias="0">Todo</button>
    </div>
    <label class="casilla"><input type="checkbox" id="micro" checked> Incluir microcortes (menos de 1 min)</label>
  </form>
  <dl>
    <div><dt>Cortes</dt><dd id="k-cortes">–</dd></div>
    <div><dt>Microcortes</dt><dd id="k-micro">–</dd></div>
    <div><dt>Tiempo total sin luz</dt><dd id="k-total">–</dd></div>
    <div><dt>Corte más largo</dt><dd id="k-largo">–</dd></div>
  </dl>
  <table id="tabla">
    <thead><tr><th>Se cortó</th><th>Volvió</th><th>Duración</th><th>Tipo</th><th>Batería del monitor</th></tr></thead>
    <tbody id="filas"></tbody>
  </table>
  <p id="vacio" class="suave" hidden></p>
</main>
<script>const CLAVE = <?!= JSON.stringify(clave) ?>;</script>
<script>
(function () {
  // Argentina no usa horario de verano: todas las fechas del tablero son UTC-3.
  const ZONA = 'America/Argentina/Buenos_Aires', DIA = 86400000;
  const $ = function (id) { return document.getElementById(id); };
  const fechaHora = new Intl.DateTimeFormat('es-AR', { timeZone: ZONA, day: '2-digit', month: '2-digit',
    year: 'numeric', hour: '2-digit', minute: '2-digit', hour12: false });
  const fechaIso = new Intl.DateTimeFormat('en-CA', { timeZone: ZONA });
  const inicioDia = function (iso) { return Date.parse(iso + 'T00:00:00-03:00'); };
  let datos = null;

  function duracion(ms) {
    const s = Math.round(ms / 1000);
    if (s < 60) return s + ' s';
    const m = Math.floor(s / 60), d = Math.floor(m / 1440), h = Math.floor(m % 1440 / 60);
    return [d ? d + ' d' : '', h ? h + ' h' : '', m % 60 ? m % 60 + ' min' : ''].filter(Boolean).join(' ');
  }

  function mostrarEstado() {
    const abierto = datos.cortes.some(function (c) { return c.vuelta === null; });
    const viejo = !datos.ultimo || Date.now() - datos.ultimo > 45 * 60000;
    const el = $('estado');
    el.className = abierto ? 'mal' : viejo ? '' : 'ok';
    el.textContent = !datos.ultimo ? 'Todavía no hay datos'
      : viejo ? 'Sin noticias del monitor'
      : abierto ? 'Está sin luz'
      : datos.estado === 'POWERED' ? 'Hay luz' : 'Verificando';
    $('ultimo').textContent = datos.ultimo ? 'Último dato: ' + fechaHora.format(datos.ultimo) +
      (datos.bateria === null ? '' : ' · batería del monitor ' + datos.bateria + '%') : '';
  }

  /** Resumen fijo, siempre contado hasta ahora: no depende del filtro. */
  function mostrarResumen() {
    const ahora = Date.now();
    [1, 7].forEach(function (dias) {
      const desde = ahora - dias * DIA;
      const lista = datos.cortes.filter(function (c) { return (c.vuelta === null ? ahora : c.vuelta) > desde; });
      const total = lista.reduce(function (t, c) {
        return t + (c.vuelta === null ? ahora : c.vuelta) - Math.max(c.corte, desde);
      }, 0);
      const micro = lista.filter(function (c) { return c.micro; }).length, cortes = lista.length - micro;
      $('r-' + dias).textContent = lista.length ? duracion(total) + ' sin luz' : 'Sin cortes';
      $('n-' + dias).textContent = [cortes ? cortes + (cortes === 1 ? ' corte' : ' cortes') : '',
        micro ? micro + (micro === 1 ? ' microcorte' : ' microcortes') : ''].filter(Boolean).join(' y ');
    });
  }

  function dibujar() {
    if (!datos) return;
    const desde = $('desde').value ? inicioDia($('desde').value) : -Infinity;
    const hasta = $('hasta').value ? inicioDia($('hasta').value) + DIA : Infinity;
    const ahora = Date.now(), cuerpo = $('filas');
    cuerpo.textContent = '';
    if (desde >= hasta) {
      ['k-cortes', 'k-micro', 'k-total', 'k-largo'].forEach(function (id) { $(id).textContent = '–'; });
      $('tabla').hidden = true; $('vacio').hidden = false;
      $('vacio').textContent = 'La fecha "Desde" es posterior a "Hasta".';
      return;
    }
    // Entra todo corte que haya tocado el período; los totales cuentan solo la parte de adentro.
    const lista = datos.cortes.filter(function (c) {
      return c.corte < hasta && (c.vuelta === null ? ahora : c.vuelta) >= desde && ($('micro').checked || !c.micro);
    }).sort(function (a, b) { return b.corte - a.corte; });
    const parte = function (c) {
      return Math.max(0, Math.min(c.vuelta === null ? ahora : c.vuelta, hasta) - Math.max(c.corte, desde));
    };
    const cortes = lista.filter(function (c) { return !c.micro; });
    $('k-cortes').textContent = cortes.length;
    $('k-micro').textContent = $('micro').checked ? lista.length - cortes.length : '–';
    $('k-total').textContent = duracion(lista.reduce(function (t, c) { return t + parte(c); }, 0));
    $('k-largo').textContent = cortes.length ? duracion(Math.max.apply(null, cortes.map(parte))) : '–';
    lista.forEach(function (c) {
      const fila = document.createElement('tr');
      const bateria = c.bateriaInicio === null ? '–'
        : c.bateriaInicio + '%' + (c.bateriaFin === null ? '' : ' a ' + c.bateriaFin + '%');
      [['Se cortó', fechaHora.format(c.corte)],
       ['Volvió', c.vuelta === null ? 'Sigue cortada' : fechaHora.format(c.vuelta)],
       ['Duración', duracion((c.vuelta === null ? ahora : c.vuelta) - c.corte)],
       ['Tipo', c.micro ? 'Microcorte' : 'Corte'],
       ['Batería del monitor', bateria]].forEach(function (celda) {
        const td = document.createElement('td');
        td.dataset.t = celda[0]; td.textContent = celda[1];
        if (celda[1] === 'Sigue cortada') td.className = 'mal';
        fila.appendChild(td);
      });
      cuerpo.appendChild(fila);
    });
    $('tabla').hidden = !lista.length; $('vacio').hidden = !!lista.length;
    $('vacio').textContent = 'No hubo cortes en este período.';
  }

  function periodo(dias, boton) {
    $('hasta').value = dias ? fechaIso.format(Date.now()) : '';
    $('desde').value = dias ? fechaIso.format(Date.now() - (dias - 1) * DIA) : '';
    marcar(boton); dibujar();
  }
  function marcar(boton) {
    document.querySelectorAll('[data-dias]').forEach(function (b) { b.setAttribute('aria-pressed', b === boton); });
  }
  document.querySelectorAll('[data-dias]').forEach(function (b) {
    b.addEventListener('click', function () { periodo(Number(b.dataset.dias), b); });
  });
  ['desde', 'hasta'].forEach(function (id) { $(id).addEventListener('change', function () { marcar(null); dibujar(); }); });
  $('micro').addEventListener('change', dibujar);
  $('filtro').addEventListener('submit', function (e) { e.preventDefault(); });

  function cargar() {
    google.script.run.withSuccessHandler(function (r) { datos = r; mostrarEstado(); mostrarResumen(); dibujar(); })
      .withFailureHandler(function () { if (!datos) $('estado').textContent = 'No pude cargar los datos. Recargá la página.'; })
      .obtenerDatos(CLAVE);
  }
  periodo(30, document.querySelector('[data-dias="30"]'));
  cargar();
  setInterval(cargar, 300000);
})();
</script>
</body>
</html>`;
