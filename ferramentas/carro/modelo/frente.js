// A frente do Civic de 2009 em diante, esculpida sobre a do modelo, que é a de antes. Medidas aproximadas, em metros.
import * as THREE from 'three';
import { emblema } from './roda.js?v=8';

const misto = (a, b, t) => a + (b - a) * t;
const suave = (a, b, v) => { const t = Math.min(1, Math.max(0, (v - a) / (b - a))); return t * t * (3 - 2 * t); };

/** Distância até a borda do polígono: negativa dentro. */
function distancia(poligono, x, y) {
  let perto = Infinity, dentro = false;
  for (let i = 0, j = poligono.length - 1; i < poligono.length; j = i++) {
    const [ax, ay] = poligono[i], [bx, by] = poligono[j];
    const ex = bx - ax, ey = by - ay, wx = x - ax, wy = y - ay;
    const t = Math.min(1, Math.max(0, (wx * ex + wy * ey) / (ex * ex + ey * ey)));
    perto = Math.min(perto, Math.hypot(wx - ex * t, wy - ey * t));
    if (ay > y !== by > y && x < (ex * (y - ay)) / ey + ax) dentro = !dentro;
  }
  return dentro ? -perto : perto;
}

// Só o lado de x positivo: o outro é espelho.
const ENTRADA = [[-0.4, 0.336], [0.352, 0.336], [0.322, 0.262], [-0.4, 0.262]];
const ALETA = [[0.372, 0.338], [0.492, 0.338], [0.498, 0.300], [0.415, 0.243], [0.335, 0.256]];
const CANTO = [[0.508, 0.340], [0.60, 0.352], [0.752, 0.398], [0.757, 0.352], [0.70, 0.302], [0.52, 0.296]];
const FAROL = { x: 0.622, y: 0.327, rx: 0.058, ry: 0.029 };
const CAIXA = { x: 0.785, baixo: 0.21, alto: 0.455 };

/** Grade de pontos sobre z(x, y), com a textura cobrindo tudo. */
function pele(nx, ny, x, y, z, material) {
  const g = new THREE.PlaneGeometry(1, 1, nx, ny), p = g.attributes.position, uv = g.attributes.uv;
  for (let i = 0; i < p.count; i++) {
    const px = x(uv.getX(i)), py = y(uv.getY(i), px);
    p.setXYZ(i, px, py, z(px, py, uv.getY(i)));
  }
  g.computeVertexNormals();
  return new THREE.Mesh(g, material);
}

function tela(l, a, pintar) {
  const c = Object.assign(document.createElement('canvas'), { width: l, height: a });
  pintar(c.getContext('2d'));
  const t = new THREE.CanvasTexture(c);
  t.colorSpace = THREE.SRGBColorSpace;
  t.anisotropy = 8;
  return t;
}

export function criarFrente(malhas, pintura, separar) {
  const novas = new THREE.Group();
  const porNome = (n) => malhas.find((m) => m.name === n);
  const paraChoque = porNome('Paint-material002');

  // A lataria de antes, medida acima e abaixo dos recortes: o meio é ligado de uma à outra.
  const raio = new THREE.Raycaster(), alturas = [0.212, 0.235, 0.415, 0.435, 0.46], colunas = 160;
  const medidas = Array.from({ length: colunas + 1 }, (_, i) => alturas.map((y) => {
    raio.set(new THREE.Vector3((i / colunas) * 0.8, y, 5), new THREE.Vector3(0, 0, -1));
    return raio.intersectObject(paraChoque, false)[0]?.point.z;
  }));
  const base = (x, y) => {
    const c = Math.min(colunas - 1e-6, (Math.abs(x) / 0.8) * colunas), i = Math.floor(c);
    const em = (k) => misto(medidas[i][k], medidas[i + 1][k], c - i);
    let k = 0;
    while (k < alturas.length - 2 && y > alturas[k + 1]) k++;
    const t = (y - alturas[k]) / (alturas[k + 1] - alturas[k]);
    const reto = misto(em(k), em(k + 1), t);
    return k === 1 ? reto + 0.012 * 4 * t * (1 - t) * 0.6 : reto;
  };

  const [, resto] = separar(paraChoque, (c) => Math.abs(c.x) < CAIXA.x - 0.012 && c.y > CAIXA.baixo + 0.01 && c.y < CAIXA.alto - 0.03 && c.z > 1.8);
  paraChoque.geometry = resto;
  for (const m of malhas) {
    if (['plastika-material003', 'plastika-material004'].includes(m.name) || /^fog/.test(m.name)) m.visible = false;
  }

  const L = 2048, A = Math.round((L * (CAIXA.alto - CAIXA.baixo)) / (2 * CAIXA.x));
  const mapa = tela(L, A, (t) => {
    t.fillStyle = '#fff'; t.fillRect(0, 0, L, A);
    const px = (x) => ((x + CAIXA.x) / (2 * CAIXA.x)) * L, py = (y) => ((CAIXA.alto - y) / (CAIXA.alto - CAIXA.baixo)) * A;
    for (const s of [1, -1]) for (const forma of [ENTRADA, CANTO]) {
      t.fillStyle = '#050505'; t.beginPath();
      forma.forEach(([x, y], i) => (i ? t.lineTo(px(s * Math.max(x, 0)), py(y)) : t.moveTo(px(s * Math.max(x, 0)), py(y))));
      t.closePath(); t.fill();
    }
    t.fillStyle = '#1d1d1f'; t.fillRect(px(-0.335), py(0.303), px(0.335) - px(-0.335), 5);
  });
  const lataria = pintura.clone();
  lataria.map = mapa;
  lataria.userData.pintura = true;
  novas.add(pele(700, 120, (u) => (u - 0.5) * 2 * CAIXA.x, (v) => misto(CAIXA.baixo, CAIXA.alto, v), (x, y) => {
    const a = Math.abs(x);
    let z = base(a, y) + 0.002;
    z -= 0.06 * suave(0.001, 0.012, -distancia(ENTRADA, a, y));
    z -= 0.045 * suave(0.001, 0.012, -distancia(CANTO, a, y));
    // A aleta afunda mais do lado de cima e volta à lataria embaixo.
    z -= 0.030 * suave(0, 0.016, -distancia(ALETA, a, y)) * suave(0.24, 0.34, y);
    return z;
  }, lataria));

  // Farol de neblina oval, com o aro preto.
  const vidro = new THREE.MeshPhysicalMaterial({ color: 0x7f827c, metalness: 0.5, roughness: 0.3, clearcoat: 1 });
  const aro = new THREE.MeshPhysicalMaterial({ color: 0x0d0d0e, roughness: 0.3, clearcoat: 0.6 });
  for (const s of [1, -1]) {
    const z = base(FAROL.x, FAROL.y);
    const inclina = Math.atan2(base(FAROL.x - 0.04, FAROL.y) - base(FAROL.x + 0.04, FAROL.y), 0.08);
    for (const [folga, fundo, material] of [[1.22, -0.030, aro], [1, -0.022, vidro]]) {
      const m = new THREE.Mesh(new THREE.SphereGeometry(1, 40, 20), material);
      m.scale.set(FAROL.rx * folga, FAROL.ry * folga, 0.012);
      m.position.set(s * FAROL.x, FAROL.y, z + fundo);
      m.rotation.y = s * inclina;
      novas.add(m);
    }
  }

  // A grade: peça preta lisa em cima, tela embaixo.
  const baixo = (x) => 0.517 + 0.55 * x * x, alto = (x) => 0.648 - 0.02 * x * x;
  const divisa = (x) => 0.40 + 0.10 * suave(0.08, 0.2, Math.abs(x)) + 0.16 * suave(0.25, 0.42, Math.abs(x));
  const LG = 2048, AG = 340;
  const desenho = tela(LG, AG, (t) => {
    t.fillStyle = '#020202'; t.fillRect(0, 0, LG, AG);
    t.strokeStyle = '#2b2c2f'; t.lineWidth = 3;
    for (let i = -20; i < 80; i++) for (const s of [1, -1]) { t.beginPath(); t.moveTo(i * 34, 0); t.lineTo(i * 34 + s * 480, AG); t.stroke(); }
    t.fillStyle = '#0c0c0d'; t.beginPath(); t.moveTo(0, 0); t.lineTo(LG, 0);
    for (let i = 128; i >= 0; i--) t.lineTo((i / 128) * LG, (1 - divisa((i / 128 - 0.5) * 0.86)) * AG);
    t.closePath(); t.fill();
  });
  const grade = new THREE.MeshPhysicalMaterial({ map: desenho, metalness: 0, roughness: 0.55, clearcoat: 0.12, clearcoatRoughness: 0.25, envMapIntensity: 0.25, specularIntensity: 0.3, side: THREE.DoubleSide });
  novas.add(pele(260, 60, (u) => (u - 0.5) * 0.9, (v, x) => misto(baixo(x) - 0.012, alto(x) + 0.008, v), (x, y, v) => {
    const fundo = misto(2.186 - 0.60 * x * x, 2.112 - 0.42 * x * x, v);
    const d = divisa(x);
    return fundo - 0.022 + 0.020 * suave(d - 0.05, d + 0.03, v) * (1 - 0.6 * suave(0.7, 1, v));
  }, grade));

  const marca = emblema(new THREE.MeshStandardMaterial({ color: 0x0b0b0c, roughness: 0.5 }));
  marca.scale.set(2.9, 2.9, 4);
  marca.position.set(0, 0.566, 2.166);
  marca.rotation.x = -0.42;
  novas.add(marca);

  // Suporte da placa, na cor do carro.
  const suporte = new THREE.Mesh(new THREE.BoxGeometry(0.44, 0.158, 0.02), pintura);
  suporte.position.set(0, 0.333, 2.245);
  novas.add(suporte);
  return novas;
}
