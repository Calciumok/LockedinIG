// Prueba de la función pura de rutas: node app/test-rutas.js
const assert = require('node:assert');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

// Carga el userscript con un navegador mínimo y saca `permitida`
const codigo = fs.readFileSync(path.join(__dirname, '..', 'solo-mensajes.user.js'), 'utf8');
const elemento = () => ({ style: {}, append() {} });
let alCambiar;
let cuadros = 0;
const permitida = vm.runInNewContext(`${codigo}\n;permitida`, {
  document: { createElement: elemento, documentElement: elemento(), body: null },
  location: { pathname: '/direct/inbox/', replace() {} },
  sessionStorage: { getItem: () => null, setItem() {} },
  localStorage: { getItem: () => null, setItem() {} },
  setInterval() {},
  MutationObserver: class { constructor(f) { alCambiar = f; } observe() {} },
  requestAnimationFrame: () => ++cuadros,
});
// Varios cambios seguidos piden un solo cuadro
alCambiar();
alCambiar();
assert.strictEqual(cuadros, 1);

const casos = [
  ['/', '/direct/inbox/', false],
  ['/explore/', '/direct/inbox/', false],
  ['/reels/', '/direct/inbox/', false],
  ['/reels/audio/1/', '/direct/inbox/', false],
  ['/reel/A/', '/direct/t/1/', true],
  ['/reel/B/', '/reel/A/', false],
  ['/reel/A/comments/', '/reel/A/', true],
  ['/reel/A/', '/usuario/', false],
  ['/usuario/reel/A/', '/usuario/', false],
  ['/p/x/', '/usuario/', true],
  ['/usuario/', '', true],
  ['/usuario/reels/', '/usuario/', true],
  ['/explore/search/', '', false],
  ['/notifications/', '', true],
  // Cada casilla desactivada abre solo lo suyo
  ['/', '', true, { inicio: false }],
  ['/explore/', '', false, { inicio: false }],
  ['/explore/', '', true, { explorar: false }],
  ['/', '', false, { explorar: false }],
  ['/explore/search/', '', false, { explorar: false }],
  ['/explore/search/keyword/', '', false, { explorar: false }],
  ['/explore/search/', '', true, { buscar: false }],
  ['/explore/', '', false, { buscar: false }],
  ['/reels/', '', true, { reels: false }],
  ['/reels/audio/1/', '', true, { reels: false }],
  ['/reel/B/', '/reel/A/', true, { reels: false }],
  ['/reel/A/', '/usuario/', true, { reels: false }],
  ['/', '', false, { reels: false }],
  ['/reels/', '', false, { inicio: false, explorar: false, buscar: false }],
];
for (const [ruta, anterior, esperado, bloqueos] of casos) {
  const caso = `${ruta} desde ${anterior} ${JSON.stringify(bloqueos)}`;
  assert.strictEqual(permitida(ruta, anterior, bloqueos), esperado, caso);
}
console.log(`OK: ${casos.length} casos`);
