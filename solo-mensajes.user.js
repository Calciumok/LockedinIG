// ==UserScript==
// @name         LockedinIG
// @description  Instagram sin feed, Explorar ni Reels
// @match        https://www.instagram.com/*
// @run-at       document-start
// @grant        none
// ==/UserScript==

// Cada sección se bloquea o no desde el candado. Con `reels` bloqueado, un reel solo abre si
// viene de un mensaje (o es el mismo que ya estaba abierto), así no se desliza. /p/ es libre.
const idReel = (ruta) => ruta.match(/^\/(?:[^\/]+\/)?(?:reel|reels|tv)\/([^\/]+)/i)?.[1];
const permitida = (ruta, anterior, bloqueos = {}) => {
  const { inicio = true, explorar = true, buscar = true, reels = true } = bloqueos;
  if (ruta === '/') return !inicio;
  if (/^\/explore\/search(?:\/|$)/i.test(ruta)) return !buscar;
  if (/^\/explore(?:\/|$)/i.test(ruta)) return !explorar;
  if (!reels) return true;
  if (/^\/(?:reels\/?$|reels\/audio(?:\/|$))/i.test(ruta)) return false;
  const id = idReel(ruta);
  // Las solicitudes de mensaje vienen de desconocidos, no cuentan.
  const deChat = anterior.startsWith('/direct/') && !anterior.startsWith('/direct/requests');
  return !id || deChat || idReel(anterior) === id;
};

// Sigue el idioma del teléfono; si no es ninguno de estos, inglés.
const TEXTOS = {
  es: { mensajes: 'Mensajes', avisos: 'Notificaciones', perfil: 'Perfil', candado: 'Candado',
    bloquear: 'Bloquear', inicio: 'Pantalla principal', explorar: 'Explorar', buscar: 'Buscar',
    reels: 'Reels que no te mandaron', abrir: 'Abrir', cambiar: 'Cambiar usuario',
    pedir: 'Tu usuario de Instagram (sin @)', invalido: 'Usuario no válido' },
  en: { mensajes: 'Messages', avisos: 'Notifications', perfil: 'Profile', candado: 'Lock',
    bloquear: 'Block', inicio: 'Home feed', explorar: 'Explore', buscar: 'Search',
    reels: 'Reels nobody sent you', abrir: 'Open', cambiar: 'Change username',
    pedir: 'Your Instagram username (without @)', invalido: 'Invalid username' },
  pt: { mensajes: 'Mensagens', avisos: 'Notificações', perfil: 'Perfil', candado: 'Cadeado',
    bloquear: 'Bloquear', inicio: 'Página inicial', explorar: 'Explorar', buscar: 'Pesquisar',
    reels: 'Reels que não te enviaram', abrir: 'Abrir', cambiar: 'Mudar usuário',
    pedir: 'Seu nome de usuário do Instagram (sem @)', invalido: 'Usuário inválido' },
  de: { mensajes: 'Nachrichten', avisos: 'Mitteilungen', perfil: 'Profil', candado: 'Schloss',
    bloquear: 'Blockieren', inicio: 'Startseite', explorar: 'Entdecken', buscar: 'Suchen',
    reels: 'Reels, die dir niemand geschickt hat', abrir: 'Öffnen', cambiar: 'Benutzername ändern',
    pedir: 'Dein Instagram-Benutzername (ohne @)', invalido: 'Ungültiger Benutzername' },
};
const textos = (idioma) => TEXTOS[String(idioma).slice(0, 2).toLowerCase()] || TEXTOS.en;
const t = textos(globalThis.navigator?.language);

// clave, texto, ruta que abre y enlaces de Instagram que se ocultan
const SECCIONES = [
  ['inicio', t.inicio, '/', 'a[href="/"]'],
  ['explorar', t.explorar, '/explore/', 'a[href^="/explore"]:not([href^="/explore/search"])'],
  ['buscar', t.buscar, '/explore/search/', 'a[href^="/explore/search"]'],
  ['reels', t.reels, '/reels/', 'a[href^="/reels"]'],
];

function leerBloqueos() {
  let guardado;
  try {
    guardado = JSON.parse(localStorage.getItem('solo-bloqueos'));
  } catch {
    // dato roto: se queda todo bloqueado
  }
  return { inicio: true, explorar: true, buscar: true, reels: true, ...guardado };
}

const estilo = document.createElement('style');
function pintarEstilo() {
  const bloqueos = leerBloqueos();
  const ocultos = SECCIONES.filter(([clave]) => bloqueos[clave]).map((seccion) => seccion[3]);
  estilo.textContent = ocultos.length ? `${ocultos.join(', ')} { display: none !important; }` : '';
}
pintarEstilo();
document.documentElement.append(estilo);

const usuarioValido = (usuario) => /^[A-Za-z0-9._]{1,30}$/.test(usuario || '') &&
  !/^(explore|reels?|direct|accounts|notifications|p|tv)$/i.test(usuario);

function abrirPerfil(usuario) {
  localStorage.setItem('solo-usuario', usuario);
  location.assign(`/${usuario}/`);
}

// Solo su texto propio, sin el de los hijos.
const textoPropio = (elemento) => [...elemento.childNodes].filter((n) => n.nodeType === 3)
  .map((n) => n.textContent).join('').trim();

// La web móvil pone su propia barra inferior y la franja "Use the app": se ocultan.
function ocultarBarraWeb() {
  const abajo = (caja) => caja.height > 0 && caja.top >= innerHeight - 200;
  const pistas = [
    // Estrecho como un icono: una fila entera que enlace a la bandeja es contenido.
    ...[...document.querySelectorAll('a[href^="/direct/inbox"]')]
      .filter((a) => a.getBoundingClientRect().width < innerWidth / 2),
    ...[...document.querySelectorAll('span, div, button, a')]
      .filter((e) => /^(use the app|usar la app|usar o app|app verwenden)$/i.test(textoPropio(e))),
  ];
  for (const pista of pistas) {
    if (barra?.contains(pista) || panel.contains(pista) || !abajo(pista.getBoundingClientRect())) continue;
    let franja;
    for (let e = pista; e && e !== document.body; e = e.parentElement) {
      const caja = e.getBoundingClientRect();
      if (!abajo(caja) || caja.height > 120) break;
      if (caja.width >= innerWidth * 0.9) franja = e;
    }
    franja?.style.setProperty('display', 'none', 'important');
  }
}

// El título centrado de la bandeja es tu usuario (siempre en minúsculas, así no se
// confunde con un rótulo como "Messages"). Se guarda cada vez que se ve.
function usuarioDeLaBandeja() {
  for (const elemento of document.querySelectorAll('h1, h2, span, div, button, a')) {
    // Solo su texto propio: la flecha de al lado puede estar dentro del mismo elemento.
    const texto = textoPropio(elemento);
    if (!/^[a-z0-9._]+$/.test(texto) || !usuarioValido(texto)) continue;
    const caja = elemento.getBoundingClientRect();
    const centro = (caja.left + caja.right) / 2;
    if (caja.height && caja.top >= 0 && caja.top < 80 &&
      centro > innerWidth * 0.25 && centro < innerWidth * 0.75) return texto;
  }
}

function irAlPerfil() {
  const usuario = localStorage.getItem('solo-usuario');
  if (usuarioValido(usuario)) abrirPerfil(usuario);
  else pedirUsuario();
}

function pedirUsuario() {
  const usuario = prompt(t.pedir)?.trim();
  if (usuario === undefined) return;
  if (!usuarioValido(usuario)) {
    alert(t.invalido);
    return;
  }
  abrirPerfil(usuario);
}

function crearBoton(texto, alPulsar) {
  const boton = document.createElement('button');
  boton.type = 'button';
  boton.textContent = texto;
  boton.style.cssText =
    'padding: 8px 14px; border: 1px solid #888; border-radius: 8px; background: #000;' +
    'color: #fff; font: 14px sans-serif;';
  boton.onclick = alPulsar;
  return boton;
}

// Iconos propios con createElementNS: Instagram usa Trusted Types y no deja usar innerHTML.
function crearIcono(etiqueta, trazo, alPulsar) {
  const boton = crearBoton('', alPulsar);
  boton.setAttribute('aria-label', etiqueta);
  boton.style.cssText =
    'flex: 1; height: 100%; border: 0; background: none; padding: 0; color: #888;';
  const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
  const atributos = {
    viewBox: '0 0 24 24', width: '26', height: '26', fill: 'none', stroke: 'currentColor',
    'stroke-width': '2', 'stroke-linecap': 'round', 'stroke-linejoin': 'round', 'aria-hidden': 'true',
  };
  for (const [nombre, valor] of Object.entries(atributos)) svg.setAttribute(nombre, valor);
  const path = document.createElementNS('http://www.w3.org/2000/svg', 'path');
  path.setAttribute('d', trazo);
  svg.append(path);
  boton.append(svg);
  return boton;
}

let barra, panel, iconos;
let panelAbierto = false;

const acciones = {
  mensajes: () => location.assign('/direct/inbox/'),
  notificaciones: () => location.assign('/notifications/'),
  perfil: irAlPerfil,
  candado: () => {
    panelAbierto = !panelAbierto;
    pintarBarra();
    return panelAbierto;
  },
};
// En la app Android la barra es nativa (va debajo del WebView) y llama a estas acciones.
const barraNativa = !!globalThis.__barraNativa;
if (barraNativa) globalThis.__lockedin = acciones;

function crearNav() {
  barra = document.createElement('nav');
  barra.style.cssText =
    'position: fixed; left: 0; right: 0; bottom: 0; height: 56px; z-index: 2147483647;' +
    'background: #111; border-top: 1px solid #333;';
  iconos = [
    crearIcono(t.mensajes, 'M12 3a9 9 0 1 1-4.5 16.8L3 21l1.2-4.5A9 9 0 0 1 12 3z',
      acciones.mensajes),
    crearIcono(t.avisos, 'M12 21l-7.5-7.5a5 5 0 0 1 7.5-6.5 5 5 0 0 1 7.5 6.5z',
      acciones.notificaciones),
    crearIcono(t.perfil, 'M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM4 21c0-4 3.5-6 8-6s8 2 8 6',
      acciones.perfil),
    crearIcono(t.candado, 'M6 11h12v10H6zM8 11V7a4 4 0 0 1 8 0v4', acciones.candado),
  ];
  barra.append(...iconos);
}

function crearPanel() {
  panel = document.createElement('div');
  panel.style.cssText =
    'position: fixed; left: 0; right: 0; z-index: 2147483647; padding: 12px 16px;' +
    `bottom: ${barraNativa ? '0' : '57px'};` +
    'background: #111; border-top: 1px solid #333; color: #fff; font: 16px sans-serif;';
  const titulo = document.createElement('strong');
  titulo.textContent = t.bloquear;
  panel.append(titulo);
  const bloqueos = leerBloqueos();
  for (const [clave, texto, ruta] of SECCIONES) {
    const fila = document.createElement('div');
    fila.style.cssText = 'display: flex; align-items: center; gap: 12px; min-height: 44px;';
    const etiqueta = document.createElement('label');
    etiqueta.style.cssText = 'flex: 1; display: flex; align-items: center; gap: 10px;';
    const casilla = document.createElement('input');
    casilla.type = 'checkbox';
    casilla.checked = bloqueos[clave];
    const abrir = crearBoton(t.abrir, () => location.assign(ruta));
    abrir.setAttribute('aria-label', `${t.abrir}: ${texto}`);
    abrir.hidden = casilla.checked;
    casilla.onchange = () => {
      const nuevos = { ...leerBloqueos(), [clave]: casilla.checked };
      localStorage.setItem('solo-bloqueos', JSON.stringify(nuevos));
      abrir.hidden = casilla.checked;
      pintarEstilo();
    };
    etiqueta.append(casilla, texto);
    fila.append(etiqueta, abrir);
    panel.append(fila);
  }
  panel.append(crearBoton(t.cambiar, pedirUsuario));
}

// La barra no sale en un chat (taparía la caja de texto), en /accounts/ ni en un reel o post.
const rutaConBarra = (ruta) =>
  !/^\/(?:direct\/t|accounts|reels?|tv|p|[^\/]+\/(?:reel|tv|p))(?:\/|$)/.test(ruta.toLowerCase());

function pintarBarra() {
  if (!document.body) return;
  if (!panel) {
    if (!barraNativa) crearNav();
    crearPanel();
  }
  if (!(barra || panel).isConnected) document.body.append(...[panel, barra].filter(Boolean));
  const ruta = location.pathname.toLowerCase();
  const visible = rutaConBarra(ruta);
  if (!visible) panelAbierto = false;
  panel.style.display = panelAbierto ? 'block' : 'none';

  if (/^\/direct\/inbox\/?$/.test(ruta)) {
    const visto = usuarioDeLaBandeja();
    if (visto) localStorage.setItem('solo-usuario', visto);
  }
  if (visible) ocultarBarraWeb();
  if (barraNativa) return;
  barra.style.display = visible ? 'flex' : 'none';
  document.body.style.paddingBottom = visible ? '56px' : '';
  const usuario = localStorage.getItem('solo-usuario')?.toLowerCase();
  const activos = [
    ruta.startsWith('/direct/'),
    ruta.startsWith('/notifications'),
    !!usuario && `${ruta}/`.startsWith(`/${usuario}/`),
    panelAbierto,
  ];
  iconos.forEach((icono, i) => {
    // Con el panel abierto solo se marca el candado
    const activo = activos[i] && (!panelAbierto || i === 3);
    icono.style.color = activo ? '#fff' : '#888';
    if (i < 3) icono.setAttribute('aria-current', activo ? 'page' : 'false');
    else icono.setAttribute('aria-expanded', String(panelAbierto));
  });
}

// Instagram cambia de página sin recargar, por eso se revisa la ruta cada poco.
// La última ruta permitida va en sessionStorage para sobrevivir a cargas completas.
function vigilar() {
  const ruta = location.pathname;
  if (!permitida(ruta, sessionStorage.getItem('solo-anterior') || '', leerBloqueos())) {
    location.replace('/direct/inbox/');
    return;
  }
  sessionStorage.setItem('solo-anterior', ruta);
  pintarBarra();
}
// Oculta la barra de Instagram antes de que se pinte, sin esperar al intervalo.
let cuadro = 0;
new MutationObserver(() => {
  cuadro ||= requestAnimationFrame(() => {
    cuadro = 0;
    if (document.body && panel && rutaConBarra(location.pathname)) ocultarBarraWeb();
  });
}).observe(document.documentElement, { childList: true, subtree: true });

vigilar();
setInterval(vigilar, 300);
