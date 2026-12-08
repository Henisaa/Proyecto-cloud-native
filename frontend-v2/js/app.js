/* RutaExpress Console v2: interfaz sin frameworks. Usa api.js (RX, RXAuth) y config.js. */
(function () {
  'use strict';

  var cfg = window.RUTAEXPRESS_CONFIG;
  var RX = window.RX;
  var RXAuth = window.RXAuth;

  /* ------------------------------------------------------------------ Utilidades */

  function $(sel) { return document.querySelector(sel); }
  function $$(sel) { return Array.prototype.slice.call(document.querySelectorAll(sel)); }

  var ESC = { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' };
  function esc(v) {
    return String(v === undefined || v === null ? '' : v).replace(/[&<>"']/g, function (c) { return ESC[c]; });
  }
  function num(v) { return Number(v || 0).toLocaleString('es-CL'); }
  function dec(v, d) {
    d = d === undefined ? 2 : d;
    return Number(v || 0).toLocaleString('es-CL', { minimumFractionDigits: d, maximumFractionDigits: d });
  }
  function dinero(v) { return v === null || v === undefined ? '—' : '$' + Math.round(Number(v)).toLocaleString('es-CL'); }
  function fecha(iso) {
    if (!iso) return '—';
    var d = new Date(String(iso).replace(/(\.\d{3})\d+/, '$1'));
    if (isNaN(d.getTime())) return String(iso);
    return d.toLocaleString('es-CL', { day: '2-digit', month: '2-digit', year: '2-digit', hour: '2-digit', minute: '2-digit' });
  }
  function tamano(bytes) {
    if (bytes === null || bytes === undefined) return '—';
    var unidades = ['B', 'KB', 'MB', 'GB', 'TB'];
    var n = Number(bytes);
    var i = 0;
    while (n >= 1024 && i < unidades.length - 1) { n /= 1024; i++; }
    return dec(n, i > 1 ? 1 : 0) + ' ' + unidades[i];
  }
  function duracion(ms) {
    if (ms === null || ms === undefined) return '—';
    var s = Math.floor(ms / 1000);
    var d = Math.floor(s / 86400);
    var h = Math.floor((s % 86400) / 3600);
    var m = Math.floor((s % 3600) / 60);
    return (d ? d + 'd ' : '') + (d || h ? h + 'h ' : '') + m + 'm';
  }
  function insignia(texto, clases) {
    return '<span class="text-[10px] font-mono uppercase px-2 py-0.5 rounded-xs border whitespace-nowrap ' + clases + '">' + esc(texto) + '</span>';
  }
  function boton(accion, datos, texto, clases) {
    var attrs = Object.keys(datos).map(function (k) { return ' data-' + k + '="' + esc(datos[k]) + '"'; }).join('');
    return '<button type="button" data-accion="' + accion + '"' + attrs + ' class="text-xs px-2.5 py-1 rounded-xs whitespace-nowrap transition-colors ' + clases + '">' + esc(texto) + '</button>';
  }
  function vacioFila(columnas, texto) {
    return '<tr><td colspan="' + columnas + '" class="px-4 py-6 text-center text-zinc-500">' + esc(texto || 'Sin elementos.') + '</td></tr>';
  }
  function uuid() {
    if (window.crypto && window.crypto.randomUUID) return window.crypto.randomUUID();
    return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, function (c) {
      var r = Math.random() * 16 | 0;
      return (c === 'x' ? r : (r & 0x3 | 0x8)).toString(16);
    });
  }
  function debounce(fn, ms) {
    var t = null;
    return function () {
      clearTimeout(t);
      t = setTimeout(fn, ms);
    };
  }

  /* ------------------------------------------------------------------ Textos y permisos */

  var ESTADO_TEXTO = { CREADO: 'Creado', ACEPTADO: 'Aceptado', EN_BODEGA: 'En bodega', EN_RUTA: 'En ruta', ENTREGADO: 'Entregado', CANCELADO: 'Cancelado' };
  var ACCION_TEXTO = { ACEPTADO: 'Aceptar', EN_BODEGA: 'Enviar a bodega', EN_RUTA: 'Despachar a ruta', ENTREGADO: 'Marcar entregado', CANCELADO: 'Cancelar envío' };
  var ZONAS = ['URBAN_CENTER', 'URBAN_PERIPHERY', 'RURAL', 'INTERURBAN'];
  var ROLES = ['ADMIN', 'DESPACHADOR', 'CLIENTE', 'AUDITOR'];
  var VISTAS = ['panel', 'envios', 'catalogo', 'reportes', 'auditoria', 'rabbitmq', 'kafka'];
  var RTABS = ['resumen', 'colas', 'exchanges', 'bindings', 'retencion', 'pruebas'];

  /* Misma matriz que el BFF (plan, §1.3). En modo sin seguridad solo decide lo que se muestra. */
  var PERMISOS = {
    panel: ['ADMIN', 'DESPACHADOR', 'AUDITOR'],
    envios: ['ADMIN', 'DESPACHADOR', 'CLIENTE'],
    crearEnvio: ['ADMIN', 'DESPACHADOR', 'CLIENTE'],
    cambiarEstado: ['ADMIN', 'DESPACHADOR'],
    timeline: ['ADMIN', 'AUDITOR'],
    catalogo: ['ADMIN', 'DESPACHADOR'],
    editarCapacidad: ['ADMIN'],
    reportes: ['ADMIN'],
    auditoria: ['ADMIN', 'AUDITOR'],
    rabbitmq: ['ADMIN'],
    kafka: ['ADMIN'],
    estadoServicios: ['ADMIN'],
  };

  function puede(permiso) {
    return (PERMISOS[permiso] || []).some(function (r) { return estado.roles.indexOf(r) !== -1; });
  }

  function estiloEstado(s) {
    if (s === 'ENTREGADO') return 'bg-white text-black border-white font-semibold';
    if (s === 'CANCELADO') return 'border-dashed border-zinc-700 text-zinc-500';
    return 'bg-white/[0.05] border-white/[0.1] text-zinc-300';
  }
  function estiloCapacidad(c) {
    if (c === 'RESERVADA' || c === 'LIBERADA') return 'border-white/[0.1] bg-white/[0.05] text-zinc-200';
    if (c === 'RECHAZADA') return 'border-rose-900 text-rose-300';
    return 'border-transparent text-zinc-500';
  }

  /* ------------------------------------------------------------------ Estado */

  var estado = {
    perfil: null,
    roles: [],
    vista: 'panel',
    timers: {},
    servicios: [],
    envios: { page: 0, size: 10, totalPages: 0, totalElements: 0, items: [], q: '', estado: '', capacidad: '' },
    detalle: null,
    capacidadEditandoId: null,
    auditoria: null,
    mq: { tab: 'resumen', exchanges: [], colas: [], bindings: [], politicas: [], muestras: [] },
    kafkaTopicoSeleccionado: null,
  };

  /* ------------------------------------------------------------------ Mensajes, modales y botones */

  var toastTimer = null;
  function toast(texto, error) {
    var el = $('#toast');
    $('#toast-texto').textContent = texto;
    $('#toast-icono').className = 'ti ' + (error ? 'ti-alert-circle' : 'ti-check');
    el.className = 'fixed bottom-5 right-5 z-50 bg-[#1A1A1A] border text-xs px-4 py-2.5 rounded-sm shadow-2xl flex items-center gap-2 max-w-md ' +
      (error ? 'border-rose-900 text-rose-200' : 'border-white/[0.1] text-white');
    clearTimeout(toastTimer);
    toastTimer = setTimeout(function () { el.classList.add('hidden'); }, error ? 6000 : 2500);
  }
  function abrirModal(id) { $('#' + id).classList.remove('hidden'); }
  function cerrarModal(id) { $('#' + id).classList.add('hidden'); }
  function mostrarAviso(sel, texto) { var el = $(sel); el.textContent = texto; el.classList.remove('hidden'); }
  function ocultarAviso(sel) { $(sel).classList.add('hidden'); }

  var accionConfirmada = null;
  function confirmar(texto, fn, etiqueta) {
    $('#confirmar-texto').textContent = texto;
    $('#confirmar-si').textContent = etiqueta || 'Sí';
    accionConfirmada = fn;
    abrirModal('modal-confirmar');
  }

  /* Ejecuta una acción con el botón deshabilitado. Nunca lanza: devuelve { ok, valor } o { ok: false, error }. */
  function ejecutar(boton, fn) {
    if (boton) boton.disabled = true;
    return Promise.resolve().then(fn).then(
      function (valor) { if (boton) boton.disabled = false; return { ok: true, valor: valor }; },
      function (error) { if (boton) boton.disabled = false; return { ok: false, error: error }; }
    );
  }

  function limpiarTimers() {
    Object.keys(estado.timers).forEach(function (k) { clearInterval(estado.timers[k]); delete estado.timers[k]; });
  }

  /* ------------------------------------------------------------------ Sesión y navegación */

  function devRol() {
    var guardado = null;
    try { guardado = sessionStorage.getItem('rx-dev-rol'); } catch (_) { guardado = null; }
    if (ROLES.indexOf(guardado) !== -1) return guardado;
    return ROLES.indexOf(cfg.devRole) !== -1 ? cfg.devRole : 'ADMIN';
  }

  function cargarPerfil() {
    return RX.get('/api/bff/auth/me').then(
      function (p) { estado.perfil = p; },
      function () { estado.perfil = null; }
    ).then(function () {
      if (cfg.authMode === 'msal') {
        estado.roles = ((estado.perfil && estado.perfil.roles) || []).map(RXRoles.normalizar).filter(Boolean);
      } else {
        estado.roles = [devRol()];
      }
    });
  }

  function nombreVisible() {
    if (cfg.authMode !== 'msal') return 'Desarrollo · ' + estado.roles.join(', ');
    var p = estado.perfil || {};
    return p.name || p.username || 'Sesión';
  }

  function aplicarPermisos() {
    $$('[data-perm]').forEach(function (el) {
      el.classList.toggle('hidden', !puede(el.getAttribute('data-perm')));
    });
    var herramientas = ['reportes', 'auditoria', 'rabbitmq', 'kafka'].some(puede);
    $('#grupo-herramientas').classList.toggle('hidden', !herramientas);
    $('#sesion-resumen').textContent = nombreVisible();
  }

  function saludo() {
    var ahora = new Date();
    var h = ahora.getHours() + ahora.getMinutes() / 60;
    var texto = 'Buenas noches';
    if (h >= 5 && h <= 7) texto = 'Buen día, madrugador';
    else if (h > 7 && h <= 12) texto = 'Buen día';
    else if (h > 12 && h <= 19.5) texto = 'Buenas tardes';
    var p = estado.perfil || {};
    var nombre = (p.name || p.username || '').split(' ')[0];
    if (!nombre || p.userId === 'anonimo' || p.username === 'usuario-invitado') nombre = 'equipo';
    $('#dynamic-greeting').textContent = texto + ', ' + nombre + '!';
  }

  function vistaDesdeHash() {
    var h = String(location.hash || '').replace(/^#\/?/, '').split('/')[0];
    return VISTAS.indexOf(h) !== -1 ? h : 'panel';
  }

  function moverIndicador() {
    var ind = $('#nav-indicator');
    var activo = document.querySelector('[data-nav].text-white');
    if (!ind || !activo || activo.classList.contains('hidden')) {
      if (ind) ind.style.opacity = '0';
      return;
    }
    ind.style.opacity = '1';
    ind.style.top = activo.offsetTop + 'px';
    ind.style.height = activo.offsetHeight + 'px';
  }

  function mostrarVista(vista) {
    if (!puede(vista)) {
      // Sin hash (primera carga) se abre la primera sección permitida sin avisar; con hash prohibido, sí avisa.
      var pedidaPorHash = !!location.hash;
      var permitida = VISTAS.filter(function (v) { return puede(v); })[0];
      if (pedidaPorHash) toast('Tu rol no tiene acceso a esta sección.', true);
      if (!permitida) return;
      vista = permitida;
    }
    limpiarTimers();
    estado.vista = vista;
    VISTAS.forEach(function (v) {
      var sec = document.getElementById('view-' + v);
      if (sec) sec.classList.toggle('hidden', v !== vista);
    });
    $$('[data-nav]').forEach(function (a) {
      var activo = a.getAttribute('data-nav') === vista;
      a.classList.toggle('text-white', activo);
      a.classList.toggle('bg-white/[0.07]', activo);
      a.classList.toggle('text-zinc-400', !activo);
    });
    moverIndicador();
    cargarVista(vista);
  }

  function cargarVista(vista) {
    if (vista === 'panel') {
      cargarPanel();
      estado.timers.panel = setInterval(cargarPanel, 30000);
    } else if (vista === 'envios') {
      cargarEnvios();
      actualizarBadge();
    } else if (vista === 'catalogo') {
      cargarCatalogo();
    } else if (vista === 'reportes') {
      cargarReportes();
    } else if (vista === 'rabbitmq') {
      cargarMq(estado.mq.tab);
    } else if (vista === 'kafka') {
      cargarKafka();
    }
  }

  /* ------------------------------------------------------------------ Panel */

  function cargarPanel() {
    var tareas = [];
    if (puede('envios')) tareas.push(RX.get('/api/bff/shipments/summary').then(pintarPanelEnvios, function (e) {
      $('#kpi-envios-sub').textContent = e.message;
    }));

    if (puede('reportes')) {
      tareas.push(RX.get('/api/bff/report/kpis', { range: 'last24h' }).then(pintarPanelIndicadores, function (e) {
        $('#panel-indicadores').innerHTML = '<p class="col-span-3 text-zinc-400">' + esc(e.message) + '</p>';
      }));
    }
    if (puede('rabbitmq')) {
      tareas.push(Promise.all([RX.get('/api/admin/mq/metrics'), RX.get('/api/admin/mq/cluster')]).then(
        function (r) { pintarPanelMq(r[0], r[1]); },
        function (e) { $('#kpi-mq-sub').textContent = e.message; }
      ));
    } else {
      $('#kpi-mq').textContent = '—';
      $('#kpi-mq-sub').textContent = 'Solo administradores';
    }
    if (puede('kafka')) {
      tareas.push(cargarLagPanel());
    } else {
      $('#kpi-lag').textContent = '—';
      $('#kpi-lag-sub').textContent = 'Solo administradores';
    }
    if (puede('estadoServicios')) {
      tareas.push(RX.get('/api/bff/status').then(pintarServicios, function (e) {
        $('#panel-servicios').innerHTML = '<li class="py-2 text-zinc-400">' + esc(e.message) + '</li>';
      }));
    }
    return Promise.all(tareas);
  }

  function pintarPanelEnvios(r) {
    var bs = r.byStatus || {};
    var entregados = bs.ENTREGADO || 0;
    var cancelados = bs.CANCELADO || 0;
    var enCurso = Math.max(0, (r.total || 0) - entregados - cancelados);
    $('#kpi-envios').textContent = num(enCurso);
    $('#kpi-envios-sub').textContent = num(bs.CREADO || 0) + ' creados · ' + num(bs.EN_RUTA || 0) + ' en ruta · ' + num(entregados) + ' entregados';
    $('#badge-envios-count').textContent = num(r.total);
  }

  function pintarPanelIndicadores(k) {
    $('#panel-indicadores').innerHTML =
      '<div><p class="text-[10px] uppercase tracking-wider text-zinc-500">Envíos</p><p class="font-mono text-xl font-bold text-white mt-1">' + num(k.totalShipments) + '</p></div>' +
      '<div><p class="text-[10px] uppercase tracking-wider text-zinc-500">Por hora</p><p class="font-mono text-xl font-bold text-white mt-1">' + dec(k.shipmentsPerHour) + '</p></div>' +
      '<div><p class="text-[10px] uppercase tracking-wider text-zinc-500">Entrega promedio</p><p class="font-mono text-xl font-bold text-white mt-1">' + dec(k.avgLeadTimeMinutes, 1) + ' min</p></div>';
  }

  function pintarPanelMq(m, nodos) {
    var lista = nodos || [];
    var arriba = lista.filter(function (n) { return n.running; }).length;
    $('#kpi-mq').textContent = num(m.activeQueues) + ' colas';
    $('#kpi-mq-sub').textContent = arriba + ' de ' + lista.length + ' nodos operando · ' + num(m.dlqMessages) + ' mensajes en DLQ';
  }

  function cargarLagPanel() {
    return Promise.allSettled(cfg.kafkaGroups.map(function (g) {
      return RX.get('/api/admin/kafka/groups/' + encodeURIComponent(g) + '/lag');
    })).then(function (resultados) {
      var total = 0;
      var conRetraso = 0;
      var ok = 0;
      resultados.forEach(function (r) {
        if (r.status !== 'fulfilled') return;
        ok++;
        (r.value || []).forEach(function (p) {
          total += Number(p.lag || 0);
          if (p.lag > 0) conRetraso++;
        });
      });
      if (!ok) {
        $('#kpi-lag').textContent = '—';
        $('#kpi-lag-sub').textContent = 'Sin datos de los grupos configurados';
        return;
      }
      $('#kpi-lag').innerHTML = num(total) + ' <span class="text-sm font-normal text-zinc-500">mensajes</span>';
      $('#kpi-lag-sub').textContent = conRetraso ? conRetraso + ' particiones con retraso' : 'Sincronización al día en todas las particiones';
    });
  }

  function pintarServicios(s) {
    var servicios = s.services || {};
    $('#panel-servicios').innerHTML = Object.keys(servicios).map(function (k) {
      var up = servicios[k] === 'UP';
      return '<li class="py-2 flex items-center justify-between">' +
        '<span class="font-mono text-zinc-300">' + esc(k) + '</span>' +
        '<span class="flex items-center gap-2 ' + (up ? 'text-zinc-300' : 'text-rose-300') + '">' +
        '<span class="w-1.5 h-1.5 rounded-full ' + (up ? 'bg-white' : 'bg-rose-400') + '"></span>' + esc(servicios[k]) + '</span></li>';
    }).join('') || '<li class="py-2 text-zinc-500">Sin datos</li>';
  }

  /* ------------------------------------------------------------------ Envíos */

  function cargarEnvios() {
    var e = estado.envios;
    return RX.get('/api/bff/shipments', { page: e.page, size: e.size, q: e.q, status: e.estado, capacity: e.capacidad })
      .then(function (pag) {
        e.items = pag.content || [];
        e.totalPages = pag.totalPages || 0;
        e.totalElements = pag.totalElements || 0;
        pintarEnvios();
        $('#envios-total-label').textContent = num(e.totalElements);
      })
      .catch(function (err) { toast(err.message, true); });
  }

  function actualizarBadge() {
    return RX.get('/api/bff/shipments/summary').then(function (r) {
      $('#badge-envios-count').textContent = num(r.total);
    }, function () { /* el contador es informativo: si falla, no se muestra error */ });
  }

  function refrescarEnvios() {
    return Promise.all([cargarEnvios(), actualizarBadge()]);
  }

  function pintarEnvios() {
    var e = estado.envios;
    $('#envios-tbody').innerHTML = e.items.map(filaEnvio).join('');
    $('#envios-vacio').classList.toggle('hidden', e.items.length > 0);
    $('#envios-pagina-info').textContent = 'Página ' + (e.page + 1) + ' de ' + Math.max(1, e.totalPages) + ' · ' + num(e.totalElements) + ' envíos';
    $('#btn-envios-ant').disabled = e.page <= 0;
    $('#btn-envios-sig').disabled = e.page >= e.totalPages - 1;
  }

  function filaEnvio(x) {
    var acciones = [];
    if (puede('cambiarEstado')) {
      (x.allowedTransitions || []).forEach(function (t) {
        if (t === 'CANCELADO') {
          acciones.push(boton('cancelar', { id: x.id, codigo: x.trackingCode }, ACCION_TEXTO[t], 'border border-white/[0.08] text-zinc-400 hover:text-white'));
        } else {
          acciones.push(boton('estado', { id: x.id, codigo: x.trackingCode, estado: t }, ACCION_TEXTO[t] || t, 'bg-white text-black font-semibold hover:bg-zinc-200'));
        }
      });
      if (x.canRetryCapacity) {
        acciones.push(boton('reintentarCupo', { id: x.id }, 'Reintentar cupo', 'border border-white/[0.08] text-zinc-300 hover:text-white'));
      }
    }
    if (puede('timeline')) {
      acciones.push(boton('timeline', { id: x.id, codigo: x.trackingCode }, 'Línea de tiempo', 'border border-white/[0.08] text-zinc-400 hover:text-white'));
    }
    return '<tr class="hover:bg-white/[0.01] transition-colors">' +
      '<td class="px-4 py-3 font-mono font-semibold text-white whitespace-nowrap">' + esc(x.trackingCode) + '</td>' +
      '<td class="px-4 py-3 font-mono text-zinc-400">' + esc(x.serviceCode || x.serviceType || x.serviceId) + '</td>' +
      '<td class="px-4 py-3 text-zinc-400">' + esc(x.zone || '—') + '</td>' +
      '<td class="px-4 py-3">' + insignia(ESTADO_TEXTO[x.status] || x.status, estiloEstado(x.status)) + '</td>' +
      '<td class="px-4 py-3">' + insignia(x.capacityStatus, estiloCapacidad(x.capacityStatus)) + '</td>' +
      '<td class="px-4 py-3 text-zinc-300">' + esc(x.recipientName) + '</td>' +
      '<td class="px-4 py-3 text-zinc-400">' + esc(x.destinationAddress) + '</td>' +
      '<td class="px-4 py-3 text-zinc-400 whitespace-nowrap">' + num(x.packagesCount) + ' pq · ' + dec(x.weightKg, 1) + ' kg</td>' +
      '<td class="px-4 py-3 text-zinc-500 font-mono text-[11px] whitespace-nowrap">' + fecha(x.updatedAt) + '</td>' +
      '<td class="px-4 py-3"><div class="flex items-center justify-end gap-1.5 flex-wrap">' + acciones.join('') + '</div></td>' +
      '</tr>';
  }

  function cambiarEstado(id, destino, boton, codigo) {
    return ejecutar(boton, function () {
      return RX.put('/api/bff/shipments/' + encodeURIComponent(id) + '/status', { status: destino });
    }).then(function (r) {
      if (!r.ok) return toast(r.error.message, true);
      toast('Envío ' + (codigo || '') + ' · ' + (ESTADO_TEXTO[destino] || destino));
      return refrescarEnvios();
    });
  }

  function reintentarCupo(id, boton) {
    return ejecutar(boton, function () {
      return RX.post('/api/bff/shipments/' + encodeURIComponent(id) + '/capacity/retry', {});
    }).then(function (r) {
      if (!r.ok) return toast(r.error.message, true);
      toast('Cupo reenviado al catálogo');
      return refrescarEnvios();
    });
  }

  function filaEvento(ev) {
    var idJson = 'json-' + Math.random().toString(36).slice(2, 10);
    return '<tr class="align-top hover:bg-white/[0.01]">' +
      '<td class="px-3 py-2.5 font-mono text-zinc-400 whitespace-nowrap">' + fecha(ev.occurredAt) + '</td>' +
      '<td class="px-3 py-2.5">' + insignia(ev.source, 'border-white/[0.1] bg-white/[0.05] text-zinc-300') + '</td>' +
      '<td class="px-3 py-2.5 font-mono text-zinc-300">' + esc(ev.eventType || '—') + '</td>' +
      '<td class="px-3 py-2.5 font-mono text-zinc-400 text-[11px]">' + esc(ev.routingKey || '—') + '</td>' +
      '<td class="px-3 py-2.5 font-mono text-zinc-300">' + esc(ev.actor || '—') + '</td>' +
      '<td class="px-3 py-2.5 text-zinc-400"><div>' + esc(ev.detail || '—') + '</div>' +
      '<button type="button" data-accion="json" data-target="' + idJson + '" class="text-[11px] text-zinc-300 hover:text-white underline mt-1">Ver JSON</button>' +
      '<pre id="' + idJson + '" class="hidden mt-2 p-3 bg-[#151515] border border-white/[0.06] rounded-xs font-mono text-[11px] text-zinc-300 overflow-x-auto">' + esc(JSON.stringify(ev, null, 2)) + '</pre></td>' +
      '</tr>';
  }

  function abrirTimeline(id, codigo) {
    $('#timeline-titulo').textContent = 'Línea de tiempo · ' + codigo;
    ocultarAviso('#timeline-aviso');
    $('#timeline-tbody').innerHTML = vacioFila(6, 'Cargando…');
    abrirModal('modal-timeline');
    return RX.get('/api/bff/shipments/' + encodeURIComponent(id) + '/timeline').then(function (linea) {
      $('#timeline-tbody').innerHTML = (linea.events || []).map(filaEvento).join('') || vacioFila(6, 'Sin eventos para este envío.');
      if (!linea.kafkaAvailable) mostrarAviso('#timeline-aviso', 'Auditoría de Kafka no disponible: solo se muestran eventos de RabbitMQ.');
    }, function (e) {
      $('#timeline-tbody').innerHTML = '<tr><td colspan="6" class="px-3 py-6 text-center text-rose-300">' + esc(e.message) + '</td></tr>';
    });
  }

  function abrirNuevoEnvio() {
    ocultarAviso('#env-error');
    $('#form-envio').reset();
    $('#env-zona').innerHTML = ZONAS.map(function (z) { return '<option value="' + z + '">' + z + '</option>'; }).join('');
    var carga = estado.servicios.length ? Promise.resolve(estado.servicios) : RX.get('/api/bff/catalog/services');
    return carga.then(function (lista) {
      estado.servicios = lista || [];
      $('#env-servicio').innerHTML = estado.servicios.filter(function (s) { return s.active; }).map(function (s) {
        return '<option value="' + esc(s.id) + '">' + esc(s.code) + ' · ' + esc(s.name) + '</option>';
      }).join('');
      abrirModal('modal-envio');
    }).catch(function (e) { toast(e.message, true); });
  }

  function enviarNuevoEnvio(ev) {
    var precio = $('#env-precio').value;
    var cuerpo = {
      serviceId: Number($('#env-servicio').value),
      zone: $('#env-zona').value,
      packagesCount: Number($('#env-paquetes').value),
      weightKg: Number($('#env-peso').value),
      volumeM3: Number($('#env-volumen').value),
      recipientName: $('#env-destinatario').value.trim(),
      recipientEmail: $('#env-email').value.trim() || null,
      recipientPhone: $('#env-telefono').value.trim() || null,
      originAddress: $('#env-origen').value.trim(),
      destinationAddress: $('#env-destino').value.trim(),
      price: precio ? Number(precio) : null,
    };
    return ejecutar(ev.submitter, function () { return RX.post('/api/bff/shipments', cuerpo); }).then(function (r) {
      if (!r.ok) {
        $('#env-error').textContent = r.error.message;
        $('#env-error').classList.remove('hidden');
        return;
      }
      cerrarModal('modal-envio');
      toast('Envío creado: ' + (r.valor && r.valor.trackingCode ? r.valor.trackingCode : ''));
      return refrescarEnvios();
    });
  }

  function pedirCancelar(id, codigo) {
    confirmar('¿Cancelar el envío ' + codigo + '? Se libera el cupo reservado.', function () {
      return cambiarEstado(id, 'CANCELADO', null, codigo);
    }, 'Sí, cancelar');
  }

  /* ------------------------------------------------------------------ Catálogo */

  function cargarCatalogo() {
    return RX.get('/api/bff/catalog/services').then(function (lista) {
      estado.servicios = lista || [];
      $('#catalogo-tbody').innerHTML = estado.servicios.map(filaServicio).join('') || vacioFila(8, 'Sin servicios en el catálogo.');
      mostrarCatalogoLista();
    }).catch(function (e) { toast(e.message, true); });
  }

  function mostrarCatalogoLista() {
    $('#catalogo-lista').classList.remove('hidden');
    $('#catalogo-detalle').classList.add('hidden');
  }

  function filaServicio(s) {
    return '<tr class="hover:bg-white/[0.01] transition-colors">' +
      '<td class="px-4 py-3 font-mono font-semibold text-white">' + esc(s.code) + '</td>' +
      '<td class="px-4 py-3 text-zinc-200">' + esc(s.name) + '</td>' +
      '<td class="px-4 py-3 font-mono text-zinc-400">' + esc(s.category) + '</td>' +
      '<td class="px-4 py-3">' + insignia(s.active ? 'Activo' : 'Inactivo', s.active ? 'border-white/[0.1] bg-white/[0.05] text-zinc-300' : 'border-dashed border-zinc-700 text-zinc-500') + '</td>' +
      '<td class="px-4 py-3 font-mono text-white">' + dinero(s.basePrice) + '</td>' +
      '<td class="px-4 py-3 font-mono text-zinc-300">' + num(s.estimatedDeliveryHours) + ' h</td>' +
      '<td class="px-4 py-3 font-mono text-zinc-300">' + num(s.availableCapacitiesCount) + '</td>' +
      '<td class="px-4 py-3 text-right">' + boton('detalle', { id: s.id }, 'Ver detalle', 'border border-white/[0.08] hover:bg-white/[0.04] text-zinc-300') + '</td>' +
      '</tr>';
  }

  function abrirDetalle(id) {
    return RX.get('/api/bff/catalog/services/' + encodeURIComponent(id)).then(function (d) {
      estado.detalle = d;
      pintarDetalle();
      $('#catalogo-lista').classList.add('hidden');
      $('#catalogo-detalle').classList.remove('hidden');
    }).catch(function (e) { toast(e.message, true); });
  }

  function recargarDetalle() {
    if (!estado.detalle) return Promise.resolve();
    return abrirDetalle(estado.detalle.id);
  }

  function pintarDetalle() {
    var d = estado.detalle;
    if (!d) return;
    $('#detalle-titulo').textContent = d.code + ' · ' + d.name;
    $('#detalle-descripcion').textContent = d.description || '';
    $('#detalle-resumen').textContent = 'Capacidad total ' + num(d.totalDailyCapacity) + ' · reservados ' + num(d.totalBookedPackages) +
      ' · utilización ' + dec(d.overallUtilizationPercentage) + ' %';
    var caps = d.capacities;
    $('#detalle-capacidades-caja').classList.toggle('hidden', !caps);
    if (caps) {
      $('#detalle-capacidades').innerHTML = caps.map(filaCapacidad).join('') || vacioFila(9, 'Sin capacidades configuradas.');
    }
    $('#detalle-tarifas').innerHTML = (d.tariffs || []).map(filaTarifa).join('') || vacioFila(7, 'Sin tarifas configuradas.');
  }

  function filaCapacidad(c) {
    var editable = puede('editarCapacidad');
    return '<tr>' +
      '<td class="px-3 py-2.5 font-mono text-white">' + esc(c.zone) + '</td>' +
      '<td class="px-3 py-2.5 font-mono text-zinc-300">' + esc(c.vehicleType) + '</td>' +
      '<td class="px-3 py-2.5 font-mono">' + num(c.maxDailyPackages) + '</td>' +
      '<td class="px-3 py-2.5 font-mono text-zinc-400">' + num(c.currentBookedPackages) + '</td>' +
      '<td class="px-3 py-2.5 font-mono font-semibold text-white">' + num(c.availablePackages) + '</td>' +
      '<td class="px-3 py-2.5 text-zinc-400">' + dec(c.maxWeightKg, 1) + ' kg</td>' +
      '<td class="px-3 py-2.5 text-zinc-400">' + dec(c.maxVolumeM3, 2) + ' m³</td>' +
      '<td class="px-3 py-2.5"><input type="checkbox" data-accion="activar" data-cap="' + esc(c.id) + '"' +
        (c.active ? ' checked' : '') + (editable ? '' : ' disabled') + ' class="rounded-xs cursor-pointer disabled:cursor-not-allowed"></td>' +
      '<td class="px-3 py-2.5 text-right">' + (editable
        ? boton('editarCapacidad', { cap: c.id }, 'Editar máximo', 'border border-white/[0.08] hover:bg-white/[0.04] text-zinc-300')
        : '<span class="text-zinc-600">—</span>') + '</td>' +
      '</tr>';
  }

  function filaTarifa(t) {
    return '<tr>' +
      '<td class="px-3 py-2.5 font-mono">' + esc(t.originZone) + '</td>' +
      '<td class="px-3 py-2.5 font-mono">' + esc(t.destinationZone) + '</td>' +
      '<td class="px-3 py-2.5 font-mono">' + dinero(t.baseFare) + '</td>' +
      '<td class="px-3 py-2.5 font-mono">' + dinero(t.perKmRate) + '</td>' +
      '<td class="px-3 py-2.5 font-mono">' + dinero(t.perKgRate) + '</td>' +
      '<td class="px-3 py-2.5 font-mono">' + dinero(t.minFare) + '</td>' +
      '<td class="px-3 py-2.5">' + insignia(t.active ? 'Sí' : 'No', t.active ? 'border-white/[0.1] bg-white/[0.05] text-zinc-300' : 'border-dashed border-zinc-700 text-zinc-500') + '</td>' +
      '</tr>';
  }

  function abrirEditarCapacidad(capId) {
    var caps = (estado.detalle && estado.detalle.capacities) || [];
    var c = caps.filter(function (x) { return String(x.id) === String(capId); })[0];
    if (!c) return;
    estado.capacidadEditandoId = c.id;
    $('#cap-etiqueta').textContent = c.zone + ' · ' + c.vehicleType;
    $('#cap-valor').value = c.maxDailyPackages;
    abrirModal('modal-capacidad');
  }

  function guardarCapacidad(boton) {
    var valor = parseInt($('#cap-valor').value, 10);
    if (isNaN(valor) || valor < 0) return toast('Ingresa un número válido.', true);
    return ejecutar(boton, function () {
      return RX.put('/api/bff/catalog/manage/services/' + encodeURIComponent(estado.detalle.id) +
        '/capacities/' + encodeURIComponent(estado.capacidadEditandoId), { maxDailyPackages: valor });
    }).then(function (r) {
      if (!r.ok) return toast(r.error.message, true);
      cerrarModal('modal-capacidad');
      toast('Máximo diario guardado');
      return recargarDetalle();
    });
  }

  function cambiarActivaCapacidad(capId, activa) {
    return RX.put('/api/bff/catalog/manage/services/' + encodeURIComponent(estado.detalle.id) +
      '/capacities/' + encodeURIComponent(capId), { active: activa }).then(function () {
      toast('Capacidad ' + (activa ? 'activada' : 'desactivada'));
      return recargarDetalle();
    }, function (e) {
      toast(e.message, true);
      return recargarDetalle();
    });
  }

  /* ------------------------------------------------------------------ Reportes */

  function cargarReportes() {
    var rango = $('#reportes-rango').value;
    ocultarAviso('#reportes-aviso');
    return Promise.all([
      RX.get('/api/bff/report/kpis', { range: rango }),
      RX.get('/api/bff/report/top-services', { range: rango }),
    ]).then(function (r) {
      var k = r[0];
      var top = r[1] || [];
      $('#rep-total').textContent = num(k.totalShipments);
      $('#rep-hora').textContent = dec(k.shipmentsPerHour);
      $('#rep-promedio').innerHTML = dec(k.avgLeadTimeMinutes, 1) + ' <span class="text-sm font-normal text-zinc-400">min</span>';
      pintarEstadosReporte(k.activeShipmentsByStatus || {});
      $('#rep-top').innerHTML = top.map(function (t) {
        return '<tr><td class="px-3 py-2.5 font-mono font-semibold">' + esc(t.serviceType) + '</td>' +
          '<td class="px-3 py-2.5 font-mono">' + num(t.totalShipments) + '</td>' +
          '<td class="px-3 py-2.5 font-mono">' + dec(t.percentage) + ' %</td></tr>';
      }).join('') || vacioFila(3, 'Sin datos en el rango.');
    }).catch(function (e) {
      mostrarAviso('#reportes-aviso', e.message);
    });
  }

  function pintarEstadosReporte(porEstado) {
    var entradas = Object.keys(porEstado).map(function (k) { return [k, porEstado[k]]; });
    var total = entradas.reduce(function (a, p) { return a + Number(p[1] || 0); }, 0);
    $('#rep-estados').innerHTML = entradas.map(function (p) {
      var pct = total ? Math.round(Number(p[1]) * 100 / total) : 0;
      return '<div class="flex items-center gap-3 text-xs">' +
        '<span class="w-28 font-mono text-zinc-300">' + esc(ESTADO_TEXTO[p[0]] || p[0]) + '</span>' +
        '<div class="flex-1 bg-zinc-800 h-1.5 rounded-full overflow-hidden"><div class="bg-white h-full" style="width:' + pct + '%"></div></div>' +
        '<span class="w-20 text-right font-mono text-zinc-300">' + num(p[1]) + '</span></div>';
    }).join('') || '<p class="text-xs text-zinc-500">Sin envíos activos en el rango.</p>';
  }

  /* ------------------------------------------------------------------ Auditoría */

  function buscarAuditoria(ev) {
    var q = $('#auditoria-q').value.trim();
    if (!q) return toast('Escribe un código de seguimiento o un id de envío.', true);
    $('#auditoria-tbody').innerHTML = vacioFila(6, 'Buscando…');
    return RX.get('/api/bff/audit/resolve/' + encodeURIComponent(q)).then(function (coincidencia) {
      return RX.get('/api/bff/shipments/' + encodeURIComponent(coincidencia.id) + '/timeline').then(function (linea) {
        estado.auditoria = { envio: coincidencia, linea: linea };
        pintarAuditoria();
      });
    }).catch(function (e) {
      $('#auditoria-tbody').innerHTML = '';
      toast(e.message, true);
    });
  }

  function pintarAuditoria() {
    var a = estado.auditoria;
    if (!a) return;
    var e = a.envio;
    var resumen = $('#auditoria-resumen');
    resumen.classList.remove('hidden');
    resumen.innerHTML = '<span class="font-mono text-white font-semibold">' + esc(e.trackingCode) + '</span>';
    var fuente = $('#auditoria-fuente').value;
    var eventos = (a.linea.events || []).filter(function (ev) { return fuente === 'TODAS' || ev.source === fuente; });
    $('#auditoria-tbody').innerHTML = eventos.map(filaEvento).join('') || vacioFila(6, 'Sin eventos para este filtro.');
    if (!a.linea.kafkaAvailable) mostrarAviso('#auditoria-aviso', 'Auditoría de Kafka no disponible: se muestran solo eventos de RabbitMQ.');
    else ocultarAviso('#auditoria-aviso');
  }

  /* ------------------------------------------------------------------ RabbitMQ */

  var PLANTILLAS = {
    notificacion: {
      exchange: 'ex.rutaexpress.events',
      clave: 'notification.email.send',
      cuerpo: {
        type: 'notification.requested',
        eventId: 'REEMPLAZAR-UUID',
        timestamp: '2026-01-01T00:00:00Z',
        traceId: 'REEMPLAZAR-UUID',
        correlationId: 'REEMPLAZAR-UUID',
        payload: { shipmentId: 'RX-PRUEBA', recipientEmail: 'prueba@example.com', recipientName: 'Prueba', subject: 'Mensaje de prueba', message: 'Mensaje de prueba de la consola v2.' },
      },
    },
    'sin-event-id': {
      exchange: 'ex.rutaexpress.events',
      clave: 'notification.email.send',
      cuerpo: { type: 'notification.requested', payload: { recipientEmail: 'prueba@example.com' } },
    },
    invalido: {
      exchange: 'ex.rutaexpress.cmd',
      clave: 'capacity.reserve',
      cuerpo: '{no-es-json',
    },
  };

  function cargarMq(tab) {
    estado.mq.tab = tab;
    $$('[data-rtab]').forEach(function (b) {
      var on = b.getAttribute('data-rtab') === tab;
      b.classList.toggle('bg-white', on);
      b.classList.toggle('text-black', on);
      b.classList.toggle('text-zinc-400', !on);
      b.classList.toggle('hover:text-white', !on);
    });
    RTABS.forEach(function (t) { $('#rtab-' + t).classList.toggle('hidden', t !== tab); });
    if (tab === 'resumen') return cargarMqResumen();
    if (tab === 'colas') return cargarMqColas();
    if (tab === 'exchanges') return cargarMqExchanges();
    if (tab === 'bindings') return cargarMqBindings();
    if (tab === 'retencion') return cargarMqPoliticas();
    if (tab === 'pruebas') return cargarMqPruebas();
    return Promise.resolve();
  }

  function recargarMq() { return cargarMq(estado.mq.tab); }

  /* La API de gestión de RabbitMQ refresca sus contadores cada ~5 s: se vuelve a leer tras un breve retardo. */
  function refrescarMqTrasCambio() {
    recargarMq();
    setTimeout(recargarMq, 2000);
    setTimeout(recargarMq, 6000);
  }

  function cargarMqResumen() {
    return Promise.all([RX.get('/api/admin/mq/metrics'), RX.get('/api/admin/mq/cluster')]).then(function (r) {
      pintarNodos(r[1]);
      pintarMetricasMq(r[0]);
      registrarMuestra(r[0]);
      pintarGrafico();
    }).catch(function (e) {
      toast(e.message, true);
    }).then(function () {
      if (!estado.timers.mq) {
        estado.timers.mq = setInterval(function () {
          if (estado.vista === 'rabbitmq' && estado.mq.tab === 'resumen') cargarMqResumen();
        }, 15000);
      }
    });
  }

  function pintarNodos(nodos) {
    $('#mq-nodos').innerHTML = (nodos || []).map(function (n) {
      var pct = n.memLimit ? Math.min(100, Math.round(Number(n.memUsed) * 100 / Number(n.memLimit))) : 0;
      var alarma = [];
      if (n.memAlarm) alarma.push('memoria');
      if (n.diskFreeAlarm) alarma.push('disco');
      return '<div class="bg-[#1A1A1A] border border-white/[0.06] rounded-sm p-4">' +
        '<div class="flex items-center justify-between"><span class="text-sm font-bold font-mono text-white flex items-center gap-2"><i class="ti ti-cpu text-zinc-400"></i> ' + esc(n.name) + '</span>' +
        insignia(n.running ? 'En ejecución' : 'Detenido', n.running ? 'border-white/[0.1] bg-white/[0.05] text-zinc-300' : 'border-rose-900 text-rose-300') + '</div>' +
        '<div class="mt-4 flex items-baseline justify-between"><span class="text-xs text-zinc-400">Memoria</span><span class="text-xs font-mono font-semibold text-white">' + tamano(n.memUsed) + ' / ' + tamano(n.memLimit) + '</span></div>' +
        '<div class="w-full bg-zinc-800 h-1.5 rounded-full overflow-hidden mt-1.5"><div class="bg-white h-full" style="width:' + pct + '%"></div></div>' +
        '<div class="mt-3 flex items-center justify-between text-xs text-zinc-500 font-mono"><span>Disco libre</span><span>' + tamano(n.diskFree) + '</span></div>' +
        '<div class="mt-1 flex items-center justify-between text-xs text-zinc-500 font-mono"><span>Tiempo activo</span><span>' + duracion(n.uptimeMs) + '</span></div>' +
        (alarma.length ? '<p class="mt-2 text-[11px] text-rose-300">Alarma: ' + esc(alarma.join(', ')) + '</p>' : '') +
        '</div>';
    }).join('') || '<p class="text-xs text-zinc-500">Sin nodos.</p>';
  }

  function pintarMetricasMq(m) {
    var tarjetas = [
      ['Colas activas', m.activeQueues],
      ['Mensajes listos', m.messagesReady],
      ['Sin confirmar', m.messagesUnacknowledged],
      ['Consumidores', m.consumers],
      ['Colas DLQ', m.dlqQueues],
      ['En la DLQ ahora', m.dlqMessages],
      ['Llegados a DLQ', m.dlqArrivedTotal],
    ];
    $('#mq-metricas').innerHTML = tarjetas.map(function (t) {
      return '<div class="bg-[#1A1A1A] border border-white/[0.06] p-3 rounded-sm"><span class="text-[10px] uppercase tracking-wider text-zinc-400 block">' + esc(t[0]) +
        '</span><span class="text-xl font-bold font-mono text-white mt-1 block">' + num(t[1]) + '</span></div>';
    }).join('');
  }

  function registrarMuestra(m) {
    estado.mq.muestras.push(Number(m.messagesReady || 0) + Number(m.messagesUnacknowledged || 0));
    if (estado.mq.muestras.length > 40) estado.mq.muestras.shift();
  }

  function pintarGrafico() {
    var s = estado.mq.muestras;
    var max = Math.max(1, Math.max.apply(null, s));
    var puntos = s.map(function (v, i) {
      var x = s.length > 1 ? (i * 600 / (s.length - 1)) : 0;
      var y = 110 - (v / max) * 100;
      return x.toFixed(1) + ',' + y.toFixed(1);
    }).join(' ');
    $('#mq-linea').setAttribute('points', puntos);
    var ultimo = s.length ? s[s.length - 1] : 0;
    $('#mq-backlog-actual').textContent = 'Backlog actual: ' + num(ultimo);
  }

  function rellenarExchanges() {
    var opciones = estado.mq.exchanges.map(function (x) {
      return '<option value="' + esc(x.name) + '">' + esc(x.name) + ' (' + esc(x.type) + ')</option>';
    }).join('');
    $$('select[data-exchanges]').forEach(function (s) {
      var previo = s.value;
      s.innerHTML = (s.name === 'dlx' ? '<option value="">(ninguno)</option>' : '') + opciones;
      if (previo) s.value = previo;
    });
  }

  function rellenarDestinos() {
    var tipo = $('#form-binding select[name="tipoDestino"]').value;
    var nombres = tipo === 'queue'
      ? estado.mq.colas.map(function (q) { return q.name; })
      : estado.mq.exchanges.map(function (x) { return x.name; });
    $('#form-binding select[name="destino"]').innerHTML = nombres.map(function (n) {
      return '<option value="' + esc(n) + '">' + esc(n) + '</option>';
    }).join('');
  }

  function cargarMqColas() {
    return Promise.all([RX.get('/api/admin/mq/queues'), RX.get('/api/admin/mq/exchanges')]).then(function (r) {
      estado.mq.colas = r[0] || [];
      estado.mq.exchanges = r[1] || [];
      rellenarExchanges();
      $('#mq-colas-tbody').innerHTML = estado.mq.colas.map(filaCola).join('') || vacioFila(7, 'No hay colas declaradas.');
    }).catch(function (e) { toast(e.message, true); });
  }

  function filaCola(q) {
    return '<tr class="hover:bg-white/[0.01]">' +
      '<td class="px-3 py-2 font-mono font-semibold text-white">' + esc(q.name) + '</td>' +
      '<td class="px-3 py-2 font-mono">' + num(q.messagesReady) + '</td>' +
      '<td class="px-3 py-2 font-mono">' + num(q.unacknowledged) + '</td>' +
      '<td class="px-3 py-2 font-mono">' + num(q.consumers) + '</td>' +
      '<td class="px-3 py-2 font-mono">' + num(q.arrivedTotal) + '</td>' +
      '<td class="px-3 py-2">' + (q.alert ? insignia('Alerta', 'border-rose-900 text-rose-300') : insignia(q.declared ? 'OK' : 'No declarada', 'border-white/[0.1] text-zinc-300')) + '</td>' +
      '<td class="px-3 py-2 text-right">' + boton('borrarCola', { nombre: q.name }, 'Eliminar', 'border border-white/[0.08] text-zinc-400 hover:text-white') + '</td>' +
      '</tr>';
  }

  function cargarMqExchanges() {
    return RX.get('/api/admin/mq/exchanges').then(function (lista) {
      estado.mq.exchanges = lista || [];
      rellenarExchanges();
      $('#mq-exchanges-tbody').innerHTML = estado.mq.exchanges.map(function (x) {
        return '<tr class="hover:bg-white/[0.01]">' +
          '<td class="px-4 py-3 font-mono font-semibold text-white">' + esc(x.name) + '</td>' +
          '<td class="px-4 py-3 font-mono text-zinc-400">' + esc(x.type) + '</td>' +
          '<td class="px-4 py-3">' + (x.durable ? 'Sí' : 'No') + '</td>' +
          '<td class="px-4 py-3 text-right">' + boton('borrarExchange', { nombre: x.name }, 'Eliminar', 'border border-white/[0.08] text-zinc-400 hover:text-white') + '</td>' +
          '</tr>';
      }).join('') || vacioFila(4, 'No hay exchanges.');
    }).catch(function (e) { toast(e.message, true); });
  }

  function cargarMqBindings() {
    return Promise.all([RX.get('/api/admin/mq/bindings'), RX.get('/api/admin/mq/queues'), RX.get('/api/admin/mq/exchanges')]).then(function (r) {
      estado.mq.bindings = r[0] || [];
      estado.mq.colas = r[1] || [];
      estado.mq.exchanges = r[2] || [];
      rellenarExchanges();
      rellenarDestinos();
      $('#mq-bindings-tbody').innerHTML = estado.mq.bindings.map(function (b) {
        return '<tr class="hover:bg-white/[0.01]">' +
          '<td class="px-4 py-3 font-mono">' + esc(b.source) + '</td>' +
          '<td class="px-4 py-3 font-mono">' + esc(b.destination) + '</td>' +
          '<td class="px-4 py-3 text-zinc-400">' + esc(b.destinationType) + '</td>' +
          '<td class="px-4 py-3 font-mono text-zinc-300">' + esc(b.routingKey || '—') + '</td>' +
          '<td class="px-4 py-3 text-right">' + boton('borrarBinding', {
            origen: b.source, destino: b.destination, tipo: b.destinationType, clave: b.routingKey || '',
          }, 'Eliminar', 'border border-white/[0.08] text-zinc-400 hover:text-white') + '</td>' +
          '</tr>';
      }).join('') || vacioFila(5, 'No hay bindings.');
    }).catch(function (e) { toast(e.message, true); });
  }

  function etiquetaDefinicion(k) {
    var etiquetas = {
      'max-length': 'Máximo de mensajes',
      'message-ttl': 'Vencimiento (TTL)',
      overflow: 'Al llenarse',
      'dead-letter-exchange': 'Exchange DLX',
      'dead-letter-routing-key': 'Routing key DLX',
    };
    return etiquetas[k] || k;
  }

  function valorDefinicion(k, v) {
    if (typeof v === 'number') return k === 'message-ttl' ? num(v) + ' ms' : num(v);
    return String(v);
  }

  function cargarMqPoliticas() {
    return RX.get('/api/admin/mq/policies').then(function (lista) {
      estado.mq.politicas = lista || [];
      $('#mq-politicas').innerHTML = estado.mq.politicas.map(function (p) {
        var def = p.definition || {};
        var filas = Object.keys(def).map(function (k) {
          return '<div class="flex justify-between gap-3 border-b border-white/[0.04] py-1 text-xs">' +
            '<span class="text-zinc-400">' + esc(etiquetaDefinicion(k)) + '</span>' +
            '<span class="font-mono text-white text-right">' + esc(valorDefinicion(k, def[k])) + '</span></div>';
        }).join('');
        return '<div class="bg-[#1A1A1A] border border-white/[0.06] rounded-sm p-4 space-y-3">' +
          '<div class="flex items-center justify-between"><span class="text-sm font-bold font-mono text-white">' + esc(p.name) + '</span>' +
          insignia('Prioridad ' + p.priority, 'border-white/[0.1] bg-white/[0.05] text-zinc-300') + '</div>' +
          '<div class="text-xs text-zinc-400"><span class="text-zinc-500">Patrón:</span> <span class="font-mono break-all">' + esc(p.pattern) + '</span></div>' +
          '<div class="text-xs text-zinc-400"><span class="text-zinc-500">Aplica a:</span> ' + esc(p.applyTo) + '</div>' +
          '<div>' + filas + '</div></div>';
      }).join('') || '<p class="text-xs text-zinc-500">No hay políticas.</p>';
      $('#mq-politicas-json').textContent = JSON.stringify(estado.mq.politicas, null, 2);
    }).catch(function (e) { toast(e.message, true); });
  }

  function cargarMqPruebas() {
    return RX.get('/api/admin/mq/exchanges').then(function (lista) {
      estado.mq.exchanges = lista || [];
      rellenarExchanges();
    }).catch(function (e) { toast(e.message, true); });
  }

  function aplicarPlantilla() {
    var p = PLANTILLAS[$('#p-plantilla').value];
    if (!p) return;
    $('#p-exchange').value = p.exchange;
    $('#p-clave').value = p.clave;
    $('#p-cuerpo').value = typeof p.cuerpo === 'string' ? p.cuerpo : JSON.stringify(p.cuerpo, null, 2);
  }

  /* Los errores de borrado se resuelven igual: si el broker protege el recurso (409), se pide confirmación para forzar. */
  function borrarRecurso(ruta, nombre, tipo) {
    confirmar('¿Eliminar ' + tipo + ' «' + nombre + '»?', function () {
      return RX.del(ruta).then(function () {
        toast(tipo.charAt(0).toUpperCase() + tipo.slice(1) + ' eliminada');
        return refrescarMqTrasCambio();
      }, function (e) {
        if (e.status !== 409) return toast(e.message, true);
        confirmar(e.message + ' ¿Forzar la eliminación? Hazlo solo si sabes lo que haces.', function () {
          return RX.del(ruta, { force: true }).then(function () {
            toast('Eliminada (forzado)');
            return refrescarMqTrasCambio();
          }, function (e2) { toast(e2.message, true); });
        }, 'Forzar');
      });
    }, 'Sí, eliminar');
  }

  function borrarBinding(d) {
    var query = { source: d.origen, destination: d.destino, destinationType: d.tipo, routingKey: d.clave };
    confirmar('¿Eliminar el binding ' + d.origen + ' → ' + d.destino + (d.clave ? ' (' + d.clave + ')' : '') + '?', function () {
      return RX.del('/api/admin/mq/bindings', query).then(function () {
        toast('Binding eliminado');
        return refrescarMqTrasCambio();
      }, function (e) {
        if (e.status !== 409) return toast(e.message, true);
        confirmar(e.message + ' ¿Forzar la eliminación?', function () {
          return RX.del('/api/admin/mq/bindings', Object.assign({}, query, { force: true })).then(function () {
            toast('Binding eliminado (forzado)');
            return refrescarMqTrasCambio();
          }, function (e2) { toast(e2.message, true); });
        }, 'Forzar');
      });
    }, 'Sí, eliminar');
  }

  function crearCola(ev) {
    var f = ev.target;
    var cuerpo = { name: f.nombre.value.trim(), durable: f.durable.checked };
    if (f.ttl.value) cuerpo.ttlMs = Number(f.ttl.value);
    if (f.maxLength.value) cuerpo.maxLength = Number(f.maxLength.value);
    if (f.overflow.value) cuerpo.overflow = f.overflow.value;
    if (f.dlx.value) cuerpo.deadLetterExchange = f.dlx.value;
    if (f.dlrk.value.trim()) cuerpo.deadLetterRoutingKey = f.dlrk.value.trim();
    return ejecutar(ev.submitter, function () { return RX.post('/api/admin/mq/queues', cuerpo); }).then(function (r) {
      if (!r.ok) return toast(r.error.message, true);
      f.reset();
      f.classList.add('hidden');
      toast('Cola creada');
      return refrescarMqTrasCambio();
    });
  }

  function crearExchange(ev) {
    var f = ev.target;
    var cuerpo = { name: f.nombre.value.trim(), type: f.tipo.value, durable: f.durable.checked };
    return ejecutar(ev.submitter, function () { return RX.post('/api/admin/mq/exchanges', cuerpo); }).then(function (r) {
      if (!r.ok) return toast(r.error.message, true);
      f.reset();
      f.classList.add('hidden');
      toast('Exchange creado');
      return refrescarMqTrasCambio();
    });
  }

  function crearBinding(ev) {
    var f = ev.target;
    var cuerpo = {
      source: f.origen.value,
      destinationType: f.tipoDestino.value,
      destination: f.destino.value,
      routingKey: f.clave.value.trim(),
    };
    return ejecutar(ev.submitter, function () { return RX.post('/api/admin/mq/bindings', cuerpo); }).then(function (r) {
      if (!r.ok) return toast(r.error.message, true);
      f.reset();
      f.classList.add('hidden');
      toast('Binding creado');
      return refrescarMqTrasCambio();
    });
  }

  function guardarRetencion(ev) {
    var f = ev.target;
    var cuerpo = {
      commandTtlMs: Number(f.commandTtlMs.value),
      dlqTtlMs: Number(f.dlqTtlMs.value),
      maxLength: Number(f.maxLength.value),
    };
    return ejecutar(ev.submitter, function () { return RX.put('/api/admin/mq/retention', cuerpo); }).then(function (r) {
      if (!r.ok) return toast(r.error.message, true);
      toast('Retención guardada');
      return cargarMqPoliticas();
    });
  }

  function aplicarTopologia(boton) {
    return ejecutar(boton, function () { return RX.post('/api/admin/mq/topology', {}); }).then(function (r) {
      if (!r.ok) return toast(r.error.message, true);
      toast('Topología y retención aplicadas');
      return refrescarMqTrasCambio();
    });
  }

  function publicarPrueba(ev) {
    var exchange = $('#p-exchange').value;
    var clave = $('#p-clave').value.trim();
    var veces = Math.min(50, Math.max(1, parseInt($('#p-veces').value, 10) || 1));
    var plantilla = $('#p-cuerpo').value;
    if (!exchange || !clave) return toast('Elige un exchange y escribe la routing key.', true);
    /* La plantilla «Mensaje inválido» no es JSON a propósito: sirve para comprobar la DLQ. */
    var esInvalidoIntencional = plantilla.indexOf('{no-es-json') !== -1;
    if (!esInvalidoIntencional) {
      try {
        JSON.parse(plantilla.replace(/REEMPLAZAR-UUID/g, '00000000-0000-0000-0000-000000000000'));
      } catch (_) {
        return toast('El cuerpo debe ser JSON válido.', true);
      }
    }
    var resumen = { enviados: 0, confirmados: 0, ruteados: 0 };
    var secuencia = Promise.resolve();
    for (var i = 0; i < veces; i++) {
      secuencia = secuencia.then(function () {
        var cuerpo = plantilla.replace(/REEMPLAZAR-UUID/g, uuid());
        return RX.post('/api/admin/mq/exchanges/' + encodeURIComponent(exchange) + '/messages', { routingKey: clave, body: cuerpo })
          .then(function (res) {
            resumen.enviados++;
            if (res.confirmed) resumen.confirmados++;
            if (res.routed) resumen.ruteados++;
          });
      });
    }
    return ejecutar(ev.submitter, function () { return secuencia; }).then(function (r) {
      if (!r.ok) return toast(r.error.message, true);
      $('#p-resultado').textContent = 'Enviados ' + resumen.enviados + ' · confirmados ' + resumen.confirmados + ' · ruteados ' + resumen.ruteados;
    });
  }

  /* ------------------------------------------------------------------ Kafka */

  function cargarKafka() {
    kafkaTopicos();
    kafkaCluster();
    cargarKafkaGrupos();
    cargarKafkaMensajes();
    cargarKafkaStreamsState();
    cargarKafkaTuningStatus();
    cargarKafkaErrorState();
    return Promise.resolve();
  }

  function cargarKafkaTuningStatus() {
    return RX.get('/api/admin/kafka/tuning/status').then(function (st) {
      pintarKafkaTuningStatus(st);
    }).catch(function () {});
  }

  function pintarKafkaTuningStatus(st) {
    if (!st) return;
    var c = document.getElementById('kt-last-count');
    if (c) c.textContent = num(st.lastCount || 0);
    var d = document.getElementById('kt-last-duration');
    if (d) d.textContent = num(st.lastDurationMs || 0) + ' ms';
    var tp = document.getElementById('kt-last-throughput');
    if (tp) tp.textContent = dec(st.lastThroughputMsgSec || 0, 2) + ' msg/s';
    var sum = document.getElementById('kt-summary');
    if (sum && st.lastSummary) sum.textContent = st.lastSummary;

    var sc = st.slowConsumer || {};
    var sg = document.getElementById('kt-slow-group');
    if (sg && sc.groupId) sg.textContent = sc.groupId;
    var scCount = document.getElementById('kt-slow-count');
    if (scCount) scCount.textContent = num(sc.processedCount || 0);
    var scOff = document.getElementById('kt-slow-offset');
    if (scOff) scOff.textContent = sc.lastOffset !== null && sc.lastOffset !== undefined ? ('P' + sc.lastPartition + ' #' + sc.lastOffset) : '—';

    var sl = st.sustainedLoad || {};
    var slSum = document.getElementById('kt-sustained-summary');
    if (slSum && sl.summary) slSum.textContent = sl.summary;
  }

  function inicializarTopicosTuning() {
    return RX.post('/api/admin/kafka/tuning/init', {}).then(function () {
      toast('Tópicos sensor-topic, ordenes-creadas y ordenes-creadas.DLT inicializados');
      return kafkaTopicos();
    }).catch(function (e) { toast(e.message, true); });
  }

  function ejecutarCargaKafkaPorCantidad(count, btn) {
    return ejecutar(btn, function () {
      return RX.post('/api/admin/kafka/tuning/load-test', {}, { count: count }, { tiempoMs: 180000 });
    }).then(function (r) {
      if (!r.ok) return toast(r.error.message, true);
      if (r.valor) pintarKafkaTuningStatus(r.valor);
      toast('Prueba de carga completada (' + num(count) + ' mensajes a sensor-topic)');
      setTimeout(cargarKafkaTuningStatus, 1000);
    });
  }

  function lanzarPruebaCargaKafka(ev) {
    var countInput = document.getElementById('kt-count');
    var count = Math.max(1, parseInt(countInput ? countInput.value : '10000', 10) || 10000);
    return ejecutarCargaKafkaPorCantidad(count, ev.submitter);
  }

  function lanzarCargaSostenidaKafka(ev) {
    var rate = Math.max(1, parseInt((document.getElementById('kt-sustained-rate') || {}).value || '1000', 10) || 1000);
    var seconds = Math.max(1, parseInt((document.getElementById('kt-sustained-sec') || {}).value || '15', 10) || 15);
    return ejecutar(ev.submitter, function () {
      return RX.post('/api/admin/kafka/tuning/sustained', {}, { messagesPerSecond: rate, seconds: seconds });
    }).then(function (r) {
      if (!r.ok) return toast(r.error.message, true);
      if (r.valor) pintarKafkaTuningStatus(r.valor);
      toast('Carga sostenida iniciada (' + num(rate) + ' msg/s durante ' + seconds + ' s)');
      setTimeout(cargarKafkaTuningStatus, 1500);
    });
  }

  function cargarKafkaErrorState() {
    return RX.get('/api/admin/kafka/errors/state').then(function (st) {
      pintarKafkaErrorState(st);
    }).catch(function () {});
  }

  function pintarKafkaErrorState(st) {
    if (!st) return;
    var mapIds = {
      'ke-stat-received': st.totalReceived,
      'ke-stat-processed': st.totalProcessed,
      'ke-stat-dups': st.totalDuplicatesIgnored,
      'ke-stat-retries': st.totalRetries,
      'ke-stat-dlt': st.totalSentToDlt,
      'ke-stat-reprocessed': st.totalReprocessed,
    };
    Object.keys(mapIds).forEach(function (id) {
      var el = document.getElementById(id);
      if (el) el.textContent = num(mapIds[id] || 0);
    });

    var dltTbody = document.getElementById('ke-dlt-tbody');
    if (dltTbody) {
      var dlts = st.dltMessages || [];
      dltTbody.innerHTML = dlts.length ? dlts.map(function (m) {
        var estadoBadge = m.reprocessed
          ? insignia('Reprocesado', 'border-emerald-800 text-emerald-300 bg-emerald-950/30')
          : insignia('En DLT', 'border-rose-800 text-rose-300 bg-rose-950/30');
        var btn = m.reprocessed ? '<span class="text-zinc-500">—</span>' : boton('keReprocesarUno', { dltid: m.dltId }, 'Reprocesar', 'bg-white text-black font-semibold hover:bg-zinc-200');
        return '<tr class="hover:bg-white/[0.01]">' +
          '<td class="px-3 py-2 font-mono text-zinc-200">' + esc(m.correlationId) + '</td>' +
          '<td class="px-3 py-2 font-mono text-rose-300">' + esc(m.exceptionClass) + '<div class="text-[10px] text-zinc-500 truncate max-w-[200px]">' + esc(m.exceptionMessage) + '</div></td>' +
          '<td class="px-3 py-2">' + estadoBadge + '</td>' +
          '<td class="px-3 py-2 text-right">' + btn + '</td>' +
          '</tr>';
      }).join('') : '<tr><td colspan="4" class="px-3 py-4 text-center text-zinc-500">Sin mensajes en Dead Letter Topic.</td></tr>';
    }

    var procTbody = document.getElementById('ke-processed-tbody');
    if (procTbody) {
      var procs = st.processedMessages || [];
      procTbody.innerHTML = procs.length ? procs.map(function (p) {
        return '<tr class="hover:bg-white/[0.01]">' +
          '<td class="px-3 py-2 font-mono text-emerald-300">' + esc(p.messageId) + '</td>' +
          '<td class="px-3 py-2 font-mono text-zinc-200">' + esc(p.orderId) + '</td>' +
          '<td class="px-3 py-2 text-right font-mono text-zinc-500 text-[11px]">' + fecha(p.processedAt) + '</td>' +
          '</tr>';
      }).join('') : '<tr><td colspan="3" class="px-3 py-4 text-center text-zinc-500">Aún no hay mensajes confirmados.</td></tr>';
    }

    var logsList = document.getElementById('ke-logs-list');
    if (logsList) {
      var logs = st.contextualLogs || [];
      logsList.innerHTML = logs.length ? logs.map(function (l) {
        var lvlColor = l.level === 'ERROR' ? 'text-rose-400' : (l.level === 'WARN' ? 'text-amber-300' : 'text-emerald-300');
        return '<div class="border-b border-white/[0.03] pb-1">' +
          '<span class="' + lvlColor + ' font-bold">' + esc(l.level) + '</span> ' +
          '<span class="text-sky-300">[correlationId=' + esc(l.correlationId) + ']</span> ' +
          '<span class="text-zinc-300">' + esc(l.message) + '</span>' +
          '</div>';
      }).join('') : '<div class="text-zinc-500">Simula un escenario para observar la trazabilidad MDC (INFO / WARN reintento / ERROR DLT).</div>';
    }
  }

  function simularErrorKafka(scenario) {
    return RX.post('/api/admin/kafka/errors/simulate', {}, { scenario: scenario }).then(function (res) {
      if (res && res.state) pintarKafkaErrorState(res.state);
      toast('Escenario «' + scenario + '» ejecutado: ' + ((res && res.result && res.result.status) || 'OK'));
    }).catch(function (e) { toast(e.message, true); });
  }

  function reprocesarDltKafka(dltId) {
    var query = dltId ? { dltId: dltId } : {};
    return RX.post('/api/admin/kafka/dlt/reprocess', {}, query).then(function (res) {
      if (res && res.state) pintarKafkaErrorState(res.state);
      toast('DLT reprocesada (' + ((res && res.reprocessedCount) || 0) + ' mensajes re-inyectados)');
    }).catch(function (e) { toast(e.message, true); });
  }

  function cargarKafkaStreamsState() {
    return RX.get('/api/admin/kafka/streams/state').then(function (st) {
      pintarKafkaStreamsState(st);
    }).catch(function () {});
  }

  function pintarKafkaStreamsState(st) {
    if (!st) return;
    var appId = document.getElementById('ks-app-id');
    if (appId && st.applicationId) appId.textContent = st.applicationId;
    var badge = document.getElementById('ks-state-badge');
    if (badge && st.streamsState) badge.textContent = st.streamsState;
    var total = document.getElementById('ks-total-processed');
    if (total) total.textContent = num(st.totalProcessed || 0);
    var topo = document.getElementById('ks-topology-pre');
    if (topo && st.topologyDescription) topo.textContent = st.topologyDescription;

    var ramas = st.branchCounts || {};
    var bEst = document.getElementById('ks-branch-estandar');
    if (bEst) bEst.textContent = num(ramas['rama-estandar'] || 0);
    var bPrio = document.getElementById('ks-branch-prioritaria');
    if (bPrio) bPrio.textContent = num(ramas['rama-prioritaria'] || 0);

    var fList = document.getElementById('ks-filtered-list');
    if (fList) {
      var alertas = st.recentAlertsAndFiltered || [];
      fList.innerHTML = alertas.length ? alertas.slice(0, 8).map(function (ev) {
        return '<div class="flex items-center justify-between bg-[#1A1A1A] border border-white/[0.04] px-2 py-1 rounded-xs">' +
          '<span><strong class="text-amber-300">' + esc(ev.serviceType) + '</strong> · ' + esc(ev.zone) + ' · ' + esc(ev.trackingCode) + '</span>' +
          '<span class="text-zinc-400">' + dec(ev.weightKg, 1) + ' kg · ' + dinero(ev.price) + ' · ' + esc(ev.status) + '</span>' +
          '</div>';
      }).join('') : '<div class="text-zinc-500">Sin alertas filtradas aún.</div>';
    }

    var cServ = document.getElementById('ks-count-service');
    if (cServ) {
      var porServ = st.countsByService || {};
      var ks = Object.keys(porServ);
      cServ.innerHTML = ks.length ? ks.map(function (k) {
        return '<div class="flex items-center justify-between bg-[#1A1A1A] px-2.5 py-1 rounded-xs border border-white/[0.04]">' +
          '<span class="text-zinc-300">' + esc(k) + '</span>' +
          '<strong class="text-white">' + num(porServ[k]) + ' eventos</strong></div>';
      }).join('') : '<div class="text-zinc-500">Sin datos en el State Store.</div>';
    }

    var cStat = document.getElementById('ks-count-status');
    if (cStat) {
      var porEst = st.countsByStatus || {};
      var ke = Object.keys(porEst);
      cStat.innerHTML = ke.length ? ke.map(function (k) {
        return '<div class="flex items-center justify-between bg-[#1A1A1A] px-2.5 py-1 rounded-xs border border-white/[0.04]">' +
          '<span class="text-zinc-300">' + esc(k) + '</span>' +
          '<strong class="text-white">' + num(porEst[k]) + '</strong></div>';
      }).join('') : '<div class="text-zinc-500">Sin datos en el State Store.</div>';
    }

    var wList = document.getElementById('ks-windows-list');
    if (wList) {
      var wT = st.tumblingWindowsByZone || [];
      var wH = st.hoppingWindowsByService || [];
      var todas = wT.concat(wH);
      wList.innerHTML = todas.length ? todas.map(function (w) {
        var ini = (w.windowStart || '').slice(11, 19);
        var fin = (w.windowEnd || '').slice(11, 19);
        return '<div class="bg-[#1A1A1A] px-2 py-1 rounded-xs border border-white/[0.04] flex items-center justify-between">' +
          '<span><span class="text-sky-300">' + esc(w.windowType) + '</span> · <strong>' + esc(w.key) + '</strong></span>' +
          '<span class="text-zinc-400">[' + esc(ini) + '-' + esc(fin) + '] → <strong class="text-white">' + num(w.count) + '</strong></span>' +
          '</div>';
      }).join('') : '<div class="text-zinc-500">Sin ventanas activas aún.</div>';
    }

    var rTbody = document.getElementById('ks-reduce-zone-tbody');
    if (rTbody) {
      var zonas = st.reducedByZone || [];
      rTbody.innerHTML = zonas.length ? zonas.map(function (z) {
        return '<tr class="hover:bg-white/[0.01]">' +
          '<td class="px-3 py-2 font-mono font-semibold text-white">' + esc(z.zone) + '</td>' +
          '<td class="px-3 py-2 font-mono text-zinc-200">' + num(z.totalShipments) + '</td>' +
          '<td class="px-3 py-2 font-mono text-zinc-300">' + num(z.totalPackages) + '</td>' +
          '<td class="px-3 py-2 font-mono text-zinc-300">' + dec(z.totalWeightKg, 1) + ' kg</td>' +
          '<td class="px-3 py-2 font-mono text-emerald-300 font-semibold">' + dinero(z.totalRevenue) + '</td>' +
          '<td class="px-3 py-2 font-mono text-zinc-400">' + esc(z.lastStatus) + '</td>' +
          '</tr>';
      }).join('') : '<tr><td colspan="6" class="px-3 py-5 text-center text-zinc-500">Simula o crea un envío para observar cómo reduce() combina los eventos en el State Store local.</td></tr>';
    }
  }

  function simularEscenarioStreams(escenario) {
    return RX.post('/api/admin/kafka/streams/simulate', {}, { scenario: escenario }).then(function (res) {
      if (res && res.state) pintarKafkaStreamsState(res.state);
      toast('Kafka Streams procesó escenario «' + escenario + '» (' + (res.processedCount || 1) + ' eventos)');
      setTimeout(cargarKafkaStreamsState, 700);
    }).catch(function (e) { toast(e.message, true); });
  }

  function enviarSimulacionStreams(ev) {
    var cuerpo = {
      serviceType: (document.getElementById('ks-service') || {}).value || 'EXPRESS',
      zone: (document.getElementById('ks-zone') || {}).value || 'NORTE',
      status: (document.getElementById('ks-status') || {}).value || 'ACEPTADO',
      weightKg: parseFloat((document.getElementById('ks-weight') || {}).value) || 10.0,
      packagesCount: parseInt((document.getElementById('ks-packages') || {}).value, 10) || 1,
      price: parseFloat((document.getElementById('ks-price') || {}).value) || 15000.0,
    };
    return ejecutar(ev.submitter, function () {
      return RX.post('/api/admin/kafka/streams/simulate', cuerpo);
    }).then(function (r) {
      if (!r.ok) return toast(r.error.message, true);
      if (r.valor && r.valor.state) pintarKafkaStreamsState(r.valor.state);
      toast('Evento de envío emitido a shipments.events y procesado por Kafka Streams');
      setTimeout(cargarKafkaStreamsState, 700);
    });
  }

  function cargarKafkaMensajes() {
    return RX.get('/api/admin/kafka/messages').then(function (mensajes) {
      pintarKafkaMensajes(mensajes);
    }).catch(function () {});
  }

  function pintarKafkaMensajes(mensajes) {
    var tbody = document.getElementById('kafka-mensajes-tbody');
    if (!tbody) return;
    if (!mensajes || !mensajes.length) {
      tbody.innerHTML = '<tr><td colspan="5" class="px-3 py-6 text-center text-zinc-500">Sin mensajes consumidos aún. Envía uno arriba para observar la partición y el offset.</td></tr>';
      return;
    }
    tbody.innerHTML = mensajes.map(function (m) {
      var badgePart = '<span class="font-mono px-2 py-0.5 rounded-xs border ' +
        (m.partition === 0 ? 'border-sky-800 text-sky-300 bg-sky-950/30' :
         m.partition === 1 ? 'border-amber-800 text-amber-300 bg-amber-950/30' :
         'border-emerald-800 text-emerald-300 bg-emerald-950/30') + '">P' + m.partition + '</span>';
      return '<tr class="hover:bg-white/[0.01]">' +
        '<td class="px-3 py-2 font-mono">' + badgePart + '</td>' +
        '<td class="px-3 py-2 font-mono font-semibold text-white">' + esc(m.offset) + '</td>' +
        '<td class="px-3 py-2 font-mono text-zinc-300">' + esc(m.key || '(sin key)') + '</td>' +
        '<td class="px-3 py-2 font-mono text-zinc-200">' + esc(m.message) + '</td>' +
        '<td class="px-3 py-2 text-right font-mono text-zinc-500 text-[11px]">' + fecha(m.timestamp) + '</td>' +
        '</tr>';
    }).join('');
  }

  function enviarMensajeKafka(mensaje, key) {
    var query = { message: mensaje };
    if (key) query.key = key;
    return RX.get('/api/admin/kafka/send', query).then(function (res) {
      return res && res.message ? res.message : 'Mensaje enviado';
    });
  }

  function ejecutarPruebaSinKey() {
    var msgs = ['Mensaje1', 'Mensaje2', 'Mensaje3'];
    var sec = Promise.resolve();
    msgs.forEach(function (m) {
      sec = sec.then(function () { return enviarMensajeKafka(m, null); });
    });
    return sec.then(function () {
      toast('Prueba 1 enviada: Mensaje1, Mensaje2, Mensaje3 (distribución 0, 1, 2)');
      setTimeout(cargarKafkaMensajes, 800);
    }).catch(function (e) { toast(e.message, true); });
  }

  function ejecutarPruebaConKey() {
    var msgs = ['Paso1-Creada', 'Paso2-Pagada', 'Paso3-Enviada'];
    var sec = Promise.resolve();
    msgs.forEach(function (m) {
      sec = sec.then(function () { return enviarMensajeKafka(m, 'orden-555'); });
    });
    return sec.then(function () {
      toast('Prueba 2 enviada: orden-555 (orden garantizado en la misma partición)');
      setTimeout(cargarKafkaMensajes, 800);
    }).catch(function (e) { toast(e.message, true); });
  }

  function enviarFormularioKafka(ev) {
    var mensaje = (document.getElementById('k-mensaje') || {}).value;
    var key = (document.getElementById('k-key') || {}).value;
    mensaje = mensaje ? mensaje.trim() : '';
    key = key ? key.trim() : null;
    if (!mensaje) return toast('Escribe el mensaje a enviar.', true);
    return ejecutar(ev.submitter, function () {
      return enviarMensajeKafka(mensaje, key);
    }).then(function (r) {
      if (!r.ok) return toast(r.error.message, true);
      var span = document.getElementById('k-send-resultado');
      if (span) span.textContent = r.valor;
      toast('Mensaje enviado a Kafka');
      setTimeout(cargarKafkaMensajes, 600);
    });
  }

  function kafkaTopicos() {
    return RX.get('/api/admin/kafka/topics').then(function (lista) {
      var arr = Array.isArray(lista) ? lista : [];
      $('#kafka-topicos').innerHTML = arr.map(function (t) {
        return '<li class="px-2.5 py-1.5 bg-[#151515] border border-white/[0.04] rounded-xs flex items-center justify-between gap-2">' +
          '<span class="truncate">' + esc(t) + '</span>' +
          '<span class="flex items-center gap-1.5 shrink-0">' +
            boton('kafkaInspeccionarTopico', { topic: t }, 'Inspeccionar', 'border border-white/[0.08] text-zinc-300 hover:text-white') +
            boton('kafkaEliminarTopico', { topic: t }, 'Eliminar', 'border border-rose-900/60 text-rose-300 hover:bg-rose-950/40') +
          '</span>' +
        '</li>';
      }).join('') || '<li class="text-zinc-500">Sin tópicos.</li>';
    }, function (e) {
      $('#kafka-topicos').innerHTML = '<li class="text-rose-300">' + esc(e.message) + '</li>';
    });
  }

  function inspeccionarTopicoKafka(topic) {
    if (!topic) return Promise.resolve();
    return RX.get('/api/admin/kafka/topics/' + encodeURIComponent(topic)).then(function (det) {
      pintarDetalleTopicoKafka(det);
    }, function (e) {
      toast(e.message, true);
    });
  }

  function pintarDetalleTopicoKafka(det) {
    if (!det) return;
    estado.kafkaTopicoSeleccionado = det.name;
    var box = document.getElementById('kafka-topic-detalle');
    if (box) box.classList.remove('hidden');
    var title = document.getElementById('ktd-name');
    if (title) title.textContent = det.name;
    var badge = document.getElementById('ktd-badge');
    if (badge) badge.textContent = det.protected ? 'Tópico núcleo protegido' : 'Tópico administrable';

    var partEl = document.getElementById('ktd-partitions');
    if (partEl) {
      var parts = det.partitions || [];
      partEl.innerHTML = parts.map(function (p) {
        return '<div class="flex items-center justify-between bg-[#151515] border border-white/[0.04] px-2.5 py-1 rounded-xs">' +
          '<span>Partición <strong class="text-white">P' + num(p.partition) + '</strong> · Leader Broker ' + esc(p.leader) + '</span>' +
          '<span class="text-zinc-400">Replicas [' + esc((p.replicas || []).join(',')) + '] · ISR [' + esc((p.inSyncReplicas || []).join(',')) + ']</span>' +
        '</div>';
      }).join('') || '<div class="text-zinc-500">Sin particiones reportadas.</div>';
      var kpd = document.getElementById('kpd-partitions');
      if (kpd && parts.length) kpd.value = String(parts.length + 1);
    }

    var cfgEl = document.getElementById('ktd-configs');
    if (cfgEl) {
      var configs = det.configs || {};
      var keys = Object.keys(configs).sort();
      if (!keys.length) {
        if (det.retentionMs) configs['retention.ms'] = det.retentionMs;
        if (det.cleanupPolicy) configs['cleanup.policy'] = det.cleanupPolicy;
        keys = Object.keys(configs).sort();
      }
      cfgEl.innerHTML = keys.map(function (k) {
        return '<div class="flex items-center justify-between gap-2 bg-[#151515] border border-white/[0.04] px-2.5 py-1 rounded-xs">' +
          '<span><span class="text-zinc-400">' + esc(k) + ':</span> <strong class="text-white">' + esc(configs[k]) + '</strong></span>' +
          boton('kafkaResetConfig', { topic: det.name, key: k }, 'Restablecer', 'border border-white/[0.08] text-zinc-400 hover:text-white') +
        '</div>';
      }).join('') || '<div class="text-zinc-500">Sin configuraciones personalizadas.</div>';
    }
  }

  function crearTopicoKafka(ev) {
    var name = (document.getElementById('ktp-name') || {}).value || '';
    var partitions = parseInt((document.getElementById('ktp-partitions') || {}).value || '3', 10) || 3;
    var replicas = parseInt((document.getElementById('ktp-replicas') || {}).value || '3', 10) || 3;
    var cleanupPolicy = (document.getElementById('ktp-cleanup') || {}).value || 'delete';
    var retentionMs = parseInt((document.getElementById('ktp-retention-ms') || {}).value || '604800000', 10) || 604800000;
    var retentionBytesRaw = (document.getElementById('ktp-retention-bytes') || {}).value || '';
    var body = {
      name: name.trim(),
      partitions: partitions,
      replicas: replicas,
      retentionMs: retentionMs,
      cleanupPolicy: cleanupPolicy,
    };
    if (String(retentionBytesRaw).trim()) body.retentionBytes = Number(retentionBytesRaw);
    if (!body.name) return toast('Indica el nombre del tópico.', true);

    return ejecutar(ev.submitter, function () {
      return RX.post('/api/admin/kafka/topics', body);
    }).then(function (r) {
      if (!r.ok) return toast(r.error.message, true);
      if (ev.target && ev.target.reset) ev.target.reset();
      if (ev.target && ev.target.classList) ev.target.classList.add('hidden');
      toast('Tópico «' + body.name + '» creado');
      if (r.valor && r.valor.name) pintarDetalleTopicoKafka(r.valor);
      return kafkaTopicos();
    });
  }

  function eliminarTopicoKafka(topic) {
    if (!topic) return;
    var ruta = '/api/admin/kafka/topics/' + encodeURIComponent(topic);
    confirmar('¿Eliminar el tópico Kafka «' + topic + '»?', function () {
      return RX.del(ruta).then(function () {
        toast('Tópico «' + topic + '» eliminado');
        if (estado.kafkaTopicoSeleccionado === topic) {
          estado.kafkaTopicoSeleccionado = null;
          var box = document.getElementById('kafka-topic-detalle');
          if (box) box.classList.add('hidden');
        }
        return kafkaTopicos();
      }, function (e) {
        if (e.status !== 409) return toast(e.message, true);
        confirmar(e.message + ' ¿Forzar eliminación?', function () {
          return RX.del(ruta, { force: true }).then(function () {
            toast('Tópico eliminado (forzado)');
            if (estado.kafkaTopicoSeleccionado === topic) {
              estado.kafkaTopicoSeleccionado = null;
              var box = document.getElementById('kafka-topic-detalle');
              if (box) box.classList.add('hidden');
            }
            return kafkaTopicos();
          }, function (e2) { toast(e2.message, true); });
        }, 'Forzar');
      });
    }, 'Sí, eliminar');
  }

  function ampliarParticionesKafka(ev) {
    var topic = estado.kafkaTopicoSeleccionado;
    if (!topic) return toast('Selecciona un tópico primero.', true);
    var count = parseInt((document.getElementById('kpd-partitions') || {}).value || '0', 10);
    return ejecutar(ev.submitter, function () {
      return RX.put('/api/admin/kafka/topics/' + encodeURIComponent(topic) + '/partitions', { partitions: count });
    }).then(function (r) {
      if (!r.ok) return toast(r.error.message, true);
      toast('Particiones de «' + topic + '» actualizadas a ' + count);
      pintarDetalleTopicoKafka(r.valor);
    });
  }

  function actualizarConfigKafka(ev) {
    var topic = estado.kafkaTopicoSeleccionado;
    if (!topic) return toast('Selecciona un tópico primero.', true);
    var key = (document.getElementById('kcfg-key') || {}).value || '';
    var val = ((document.getElementById('kcfg-value') || {}).value || '').trim();
    if (!key || !val) return toast('Indica la clave y el valor de configuración.', true);
    var configs = {};
    configs[key] = val;
    return ejecutar(ev.submitter, function () {
      return RX.put('/api/admin/kafka/topics/' + encodeURIComponent(topic) + '/configs', { configs: configs });
    }).then(function (r) {
      if (!r.ok) return toast(r.error.message, true);
      toast('Configuración ' + key + '=' + val + ' aplicada');
      pintarDetalleTopicoKafka(r.valor);
    });
  }

  function restablecerConfigKafka(topic, key) {
    if (!topic || !key) return Promise.resolve();
    return RX.del('/api/admin/kafka/topics/' + encodeURIComponent(topic) + '/configs/' + encodeURIComponent(key)).then(function (det) {
      toast('Configuración «' + key + '» restablecida');
      pintarDetalleTopicoKafka(det);
    }, function (e) {
      toast(e.message, true);
    });
  }

  function cargarKafkaGrupos() {
    var box = document.getElementById('kafka-groups-list');
    if (!box) return Promise.resolve();
    return RX.get('/api/admin/kafka/groups').then(function (grupos) {
      var arr = Array.isArray(grupos) ? grupos : [];
      box.innerHTML = arr.map(function (g) {
        return '<button type="button" data-accion="kafkaInspeccionarGrupo" data-group="' + esc(g.groupId) + '" ' +
          'class="px-2.5 py-1 bg-[#151515] border border-white/[0.08] hover:border-white/[0.25] rounded-xs font-mono text-zinc-200 flex items-center gap-2">' +
          '<span>' + esc(g.groupId) + '</span>' +
          '<span class="text-[10px] text-emerald-300">' + esc(g.state || 'UNKNOWN') + '</span>' +
        '</button>';
      }).join('') || '<span class="text-zinc-500">Sin consumer groups activos en el clúster.</span>';
    }, function (e) {
      box.innerHTML = '<span class="text-rose-300">' + esc(e.message) + '</span>';
    });
  }

  function kafkaCluster() {
    return RX.get('/api/admin/kafka/cluster').then(function (c) {
      $('#kafka-cluster').innerHTML = '<div><span class="text-zinc-500">ID del clúster:</span> ' + esc(c.clusterId) + '</div>' +
        (c.nodes || []).map(function (n) {
          return '<div>Broker ' + esc(n.id) + ' · ' + esc(n.host) + ':' + esc(n.port) + '</div>';
        }).join('');
    }, function (e) {
      $('#kafka-cluster').innerHTML = '<span class="text-rose-300">' + esc(e.message) + '</span>';
    });
  }

  function pintarDetalleGrupoKafka(det) {
    var box = document.getElementById('kafka-group-detalle');
    if (!box || !det) return;
    box.classList.remove('hidden');
    var formReset = document.getElementById('form-kafka-reset-offsets');
    if (formReset) formReset.classList.remove('hidden');
    var topicInput = document.getElementById('kgo-topic');
    if (topicInput && !topicInput.value && det.partitions && det.partitions.length) {
      topicInput.value = det.partitions[0].topic || '';
    }
    var coord = det.coordinator && det.coordinator.host ? ('Broker ' + det.coordinator.id + ' (' + det.coordinator.host + ':' + det.coordinator.port + ')') : '—';
    var miembros = det.members || [];
    var btnEliminar = boton('kafkaEliminarGrupo', { group: det.groupId }, 'Eliminar grupo', 'border border-rose-900/60 text-rose-300 hover:bg-rose-950/40');
    box.innerHTML = '<div class="flex flex-wrap items-center justify-between gap-2">' +
      '<div class="font-mono"><strong class="text-white">' + esc(det.groupId) + '</strong> · Estado: <span class="text-emerald-300">' + esc(det.state) + '</span> · Assignor: <span class="text-sky-300">' + esc(det.partitionAssignor || '—') + '</span></div>' +
      '<div class="flex items-center gap-2 font-mono text-zinc-400"><span>Coordinador: ' + esc(coord) + ' · Lag total: <strong class="text-white">' + num(det.totalLag || 0) + '</strong></span>' + btnEliminar + '</div>' +
    '</div>' +
    '<div class="space-y-1">' +
      (miembros.length ? miembros.map(function (m) {
        return '<div class="bg-[#1A1A1A] border border-white/[0.04] px-2.5 py-1 rounded-xs font-mono text-[11px] flex flex-wrap justify-between gap-2">' +
          '<span class="text-zinc-200">' + esc(m.clientId || m.memberId) + ' <span class="text-zinc-500">(' + esc(m.host) + ')</span></span>' +
          '<span class="text-amber-300">' + esc((m.assignedPartitions || []).join(', ') || 'Sin particiones') + '</span>' +
        '</div>';
      }).join('') : '<div class="text-zinc-500 text-[11px]">Grupo sin consumidores conectados actualmente (EMPTY).</div>') +
    '</div>';
  }

  function resetearOffsetsGrupoKafka(ev) {
    var grupo = ($('#kafka-grupo').value || '').trim();
    var topic = ((document.getElementById('kgo-topic') || {}).value || '').trim();
    var strategy = ((document.getElementById('kgo-strategy') || {}).value || 'earliest').trim();
    if (!grupo || !topic) return toast('Indica el grupo y el tópico para reiniciar offsets.', true);
    return ejecutar(ev.submitter, function () {
      return RX.post('/api/admin/kafka/groups/' + encodeURIComponent(grupo) + '/reset-offsets', { topic: topic, strategy: strategy });
    }).then(function (r) {
      if (!r.ok) return toast(r.error.message, true);
      toast('Offsets de «' + grupo + '» en «' + topic + '» reiniciados a ' + strategy);
      return consultarLag();
    });
  }

  function eliminarGrupoKafka(group) {
    if (!group) return;
    var ruta = '/api/admin/kafka/groups/' + encodeURIComponent(group);
    confirmar('¿Eliminar el consumer group «' + group + '»?', function () {
      return RX.del(ruta).then(function () {
        toast('Consumer group «' + group + '» eliminado');
        var box = document.getElementById('kafka-group-detalle');
        if (box) box.classList.add('hidden');
        var formReset = document.getElementById('form-kafka-reset-offsets');
        if (formReset) formReset.classList.add('hidden');
        return cargarKafkaGrupos();
      }, function (e) {
        if (e.status !== 409) return toast(e.message, true);
        confirmar(e.message + ' ¿Forzar eliminación?', function () {
          return RX.del(ruta, { force: true }).then(function () {
            toast('Consumer group eliminado (forzado)');
            var box = document.getElementById('kafka-group-detalle');
            if (box) box.classList.add('hidden');
            return cargarKafkaGrupos();
          }, function (e2) { toast(e2.message, true); });
        }, 'Forzar');
      });
    }, 'Sí, eliminar');
  }

  function consultarLag() {
    var grupo = $('#kafka-grupo').value.trim();
    if (!grupo) return toast('Escribe el grupo de consumo.', true);
    ocultarAviso('#kafka-lag-aviso');
    return RX.get('/api/admin/kafka/groups/' + encodeURIComponent(grupo)).then(function (det) {
      pintarDetalleGrupoKafka(det);
      var filas = (det && det.partitions) || [];
      $('#kafka-lag-tbody').innerHTML = filas.map(function (p) {
        return '<tr>' +
          '<td class="px-3 py-2 font-mono">' + esc(p.topic) + '</td>' +
          '<td class="px-3 py-2 font-mono">' + num(p.partition) + '</td>' +
          '<td class="px-3 py-2 font-mono">' + num(p.committedOffset) + '</td>' +
          '<td class="px-3 py-2 font-mono">' + num(p.endOffset) + '</td>' +
          '<td class="px-3 py-2 font-mono font-semibold ' + (p.lag > 0 ? 'text-rose-300' : 'text-white') + '">' + num(p.lag) + '</td>' +
          '</tr>';
      }).join('') || vacioFila(5, 'El grupo no tiene offsets registrados aún.');
    }, function (e) {
      var box = document.getElementById('kafka-group-detalle');
      if (box) box.classList.add('hidden');
      $('#kafka-lag-tbody').innerHTML = '';
      mostrarAviso('#kafka-lag-aviso', e.message);
    });
  }

  /* ------------------------------------------------------------------ Sesión */

  function abrirSesion() {
    var p = estado.perfil || {};
    $('#sesion-nombre').textContent = p.name || p.username || 'Sin nombre';
    $('#sesion-id').textContent = p.userId || '—';
    $('#sesion-proveedor').textContent = cfg.authMode === 'msal' ? 'Microsoft (Entra ID)' : 'Desarrollo (sin seguridad)';
    $('#sesion-api').textContent = cfg.apiBaseUrl || window.location.origin;
    $('#sesion-roles').innerHTML = estado.roles.map(function (r) {
      return insignia(r, 'border-white/[0.1] bg-white/[0.05] text-zinc-200');
    }).join('') || '<span class="text-zinc-500">Sin roles asignados</span>';
    $('#sesion-vence').textContent = '—';
    $('#bloque-rol-dev').classList.toggle('hidden', cfg.authMode !== 'none');
    $('#dev-rol').value = estado.roles[0] || 'ADMIN';
    if (cfg.authMode === 'msal') {
      RXAuth.vencimientoToken().then(function (f) {
        $('#sesion-vence').textContent = f ? f.toLocaleString('es-CL') : '—';
      });
    }
    abrirModal('modal-sesion');
  }

  function cambiarRolDev(rol) {
    try { sessionStorage.setItem('rx-dev-rol', rol); } catch (_) { /* sin almacenamiento: solo dura esta carga */ }
    estado.roles = [rol];
    aplicarPermisos();
    mostrarVista(estado.vista);
    toast('Rol de prueba: ' + rol);
  }

  function salir() {
    if (cfg.authMode === 'msal') return RXAuth.cerrarSesion();
    toast('Modo desarrollo: no hay sesión que cerrar.');
  }

  /* ------------------------------------------------------------------ Eventos */

  function manejarClic(ev) {
    var t = ev.target;
    if (!t || !t.closest) return;

    var pestana = t.closest('[data-rtab]');
    if (pestana) return cargarMq(pestana.getAttribute('data-rtab'));

    var alternar = t.closest('[data-toggle]');
    if (alternar) {
      var formulario = document.getElementById(alternar.getAttribute('data-toggle'));
      if (formulario) formulario.classList.toggle('hidden');
      return;
    }

    var cerrar = t.closest('[data-cerrar]');
    if (cerrar) return cerrarModal(cerrar.getAttribute('data-cerrar'));

    var el = t.closest('[data-accion]');
    if (!el || el.tagName === 'INPUT') return;
    var d = el.dataset;
    var acciones = {
      nuevoEnvio: function () { return abrirNuevoEnvio(); },
      estado: function () { return cambiarEstado(d.id, d.estado, el, d.codigo); },
      cancelar: function () { return pedirCancelar(d.id, d.codigo); },
      reintentarCupo: function () { return reintentarCupo(d.id, el); },
      timeline: function () { return abrirTimeline(d.id, d.codigo); },
      detalle: function () { return abrirDetalle(d.id); },
      volverCatalogo: function () { return mostrarCatalogoLista(); },
      editarCapacidad: function () { return abrirEditarCapacidad(d.cap); },
      json: function () { var pre = document.getElementById(d.target); if (pre) pre.classList.toggle('hidden'); },
      mqJson: function () { $('#mq-politicas-json').classList.toggle('hidden'); },
      kafkaTopicos: function () { return kafkaTopicos(); },
      kafkaInspeccionarTopico: function () { return inspeccionarTopicoKafka(d.topic); },
      kafkaEliminarTopico: function () { return eliminarTopicoKafka(d.topic); },
      kafkaResetConfig: function () { return restablecerConfigKafka(d.topic, d.key); },
      kafkaCerrarDetalle: function () {
        estado.kafkaTopicoSeleccionado = null;
        var box = document.getElementById('kafka-topic-detalle');
        if (box) box.classList.add('hidden');
      },
      kafkaGrupos: function () { return cargarKafkaGrupos(); },
      kafkaInspeccionarGrupo: function () {
        var inp = document.getElementById('kafka-grupo');
        if (inp) inp.value = d.group || '';
        return consultarLag();
      },
      kafkaEliminarGrupo: function () { return eliminarGrupoKafka(d.group); },
      kafkaReconciliar: function () {
        return RX.post('/api/admin/kafka/topology', {}).then(function () {
          toast('Topología Kafka aplicada: tutorial-particiones (3 particiones)');
          return kafkaTopicos();
        }).catch(function (e) { toast(e.message, true); });
      },
      kafkaRefrescarMensajes: function () { return cargarKafkaMensajes(); },
      kafkaPruebaSinKey: function () { return ejecutarPruebaSinKey(); },
      kafkaPruebaConKey: function () { return ejecutarPruebaConKey(); },
      ksToggleTopology: function () {
        var pre = document.getElementById('ks-topology-pre');
        if (pre) pre.classList.toggle('hidden');
      },
      ksRefrescarEstado: function () { return cargarKafkaStreamsState(); },
      ksSimularRafaga: function () { return simularEscenarioStreams('rafaga'); },
      ksSimularPrioritario: function () { return simularEscenarioStreams('prioritario'); },
      ksSimularEstandar: function () { return simularEscenarioStreams('estandar'); },
      ktInit: function () { return inicializarTopicosTuning(); },
      ktRefrescar: function () { return cargarKafkaTuningStatus(); },
      ktPreset: function () {
        var cnt = Math.max(1, parseInt(d.count || '10000', 10) || 10000);
        var inp = document.getElementById('kt-count');
        if (inp) inp.value = String(cnt);
        return ejecutarCargaKafkaPorCantidad(cnt, el);
      },
      ktVerLagSlow: function () {
        var inp = document.getElementById('kafka-grupo');
        if (inp) inp.value = 'analytics-group';
        return consultarLag();
      },
      keRefrescar: function () { return cargarKafkaErrorState(); },
      keSimular: function () { return simularErrorKafka(d.scenario || 'valido'); },
      keReprocesarTodo: function () { return reprocesarDltKafka(null); },
      keReprocesarUno: function () { return reprocesarDltKafka(d.dltid); },
      topologia: function () { return aplicarTopologia(el); },
      borrarCola: function () { return borrarRecurso('/api/admin/mq/queues/' + encodeURIComponent(d.nombre), d.nombre, 'cola'); },
      borrarExchange: function () { return borrarRecurso('/api/admin/mq/exchanges/' + encodeURIComponent(d.nombre), d.nombre, 'exchange'); },
      borrarBinding: function () { return borrarBinding(d); },
    };
    if (acciones[d.accion]) {
      ev.preventDefault();
      acciones[d.accion]();
    }
  }

  function manejarCambio(ev) {
    var t = ev.target;
    if (t && t.matches && t.matches('input[data-accion="activar"]')) {
      cambiarActivaCapacidad(t.getAttribute('data-cap'), t.checked);
    }
  }

  function manejarEnvio(ev) {
    var manejadores = {
      'form-envio': enviarNuevoEnvio,
      'form-cola': crearCola,
      'form-exchange': crearExchange,
      'form-binding': crearBinding,
      'form-retencion': guardarRetencion,
      'form-prueba': publicarPrueba,
      'form-auditoria': buscarAuditoria,
      'form-lag': consultarLag,
      'form-kafka-topic': crearTopicoKafka,
      'form-kafka-partitions': ampliarParticionesKafka,
      'form-kafka-config': actualizarConfigKafka,
      'form-kafka-reset-offsets': resetearOffsetsGrupoKafka,
      'form-kafka-send': enviarFormularioKafka,
      'form-ks-simulate': enviarSimulacionStreams,
      'form-kt-load': lanzarPruebaCargaKafka,
      'form-kt-sustained': lanzarCargaSostenidaKafka,
    };
    var fn = manejadores[ev.target.id];
    if (fn) {
      ev.preventDefault();
      fn(ev);
    }
  }

  function registrarEventos() {
    window.addEventListener('hashchange', function () { mostrarVista(vistaDesdeHash()); });
    document.addEventListener('click', manejarClic);
    document.addEventListener('change', manejarCambio);
    document.addEventListener('submit', manejarEnvio);

    $('#btn-sesion').addEventListener('click', abrirSesion);
    $('#btn-salir').addEventListener('click', salir);
    $('#dev-rol').addEventListener('change', function (e) { cambiarRolDev(e.target.value); });
    $('#confirmar-si').addEventListener('click', function () {
      var fn = accionConfirmada;
      accionConfirmada = null;
      cerrarModal('modal-confirmar');
      if (fn) Promise.resolve().then(fn).catch(function (e) { toast(e.message || 'Error inesperado.', true); });
    });

    $('#envios-q').addEventListener('input', debounce(function () {
      estado.envios.q = $('#envios-q').value.trim();
      estado.envios.page = 0;
      cargarEnvios();
    }, 300));
    $('#envios-estado').addEventListener('change', function () {
      estado.envios.estado = $('#envios-estado').value;
      estado.envios.page = 0;
      cargarEnvios();
    });
    $('#envios-capacidad').addEventListener('change', function () {
      estado.envios.capacidad = $('#envios-capacidad').value;
      estado.envios.page = 0;
      cargarEnvios();
    });
    $('#btn-envios-limpiar').addEventListener('click', function () {
      $('#envios-q').value = '';
      $('#envios-estado').value = '';
      $('#envios-capacidad').value = '';
      estado.envios.q = '';
      estado.envios.estado = '';
      estado.envios.capacidad = '';
      estado.envios.page = 0;
      cargarEnvios();
    });
    $('#btn-envios-ant').addEventListener('click', function () {
      if (estado.envios.page > 0) { estado.envios.page--; cargarEnvios(); }
    });
    $('#btn-envios-sig').addEventListener('click', function () {
      if (estado.envios.page < estado.envios.totalPages - 1) { estado.envios.page++; cargarEnvios(); }
    });

    $('#btn-detalle-refrescar').addEventListener('click', recargarDetalle);
    $('#btn-cap-guardar').addEventListener('click', function () { guardarCapacidad(this); });

    $('#reportes-rango').addEventListener('change', cargarReportes);
    $('#auditoria-fuente').addEventListener('change', pintarAuditoria);
    $('#p-plantilla').addEventListener('change', aplicarPlantilla);
    $('#form-binding select[name="tipoDestino"]').addEventListener('change', rellenarDestinos);
  }

  /* ------------------------------------------------------------------ Arranque */

  function avisoGlobal(texto) {
    var el = $('#aviso-global');
    el.textContent = texto;
    el.classList.remove('hidden');
  }

  function arrancar() {
    registrarEventos();
    RXAuth.iniciarAutenticacion().then(function (auth) {
      if (auth.redirigiendo) return false;
      return cargarPerfil().then(function () { return true; });
    }).then(function (listo) {
      if (!listo) return;
      aplicarPermisos();
      if (!estado.roles.length) {
        avisoGlobal('Tu sesión no tiene un rol válido de RutaExpress. Solicita la asignación a un administrador.');
        return;
      }
      saludo();
      mostrarVista(vistaDesdeHash());
    }).catch(function (e) {
      avisoGlobal('No se pudo iniciar la sesión: ' + (e && e.message ? e.message : e));
    });
  }

  arrancar();
})();
