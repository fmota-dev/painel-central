// O carro do painel, a partir do modelo "Honda Civic 2008", de geraballz (CC Attribution). A frente olha para +Z.
import * as THREE from 'three';
import { GLTFLoader } from 'three/addons/loaders/GLTFLoader.js';
import { criarRoda } from './roda.js?v=8';
import { criarFrente } from './frente.js?v=8';

const caixa = (o) => new THREE.Box3().setFromObject(o);

/** Separa os triângulos cujo centro, no mundo, passa em [quais]. */
function separar(malha, quais) {
  const g = malha.geometry.index ? malha.geometry.toNonIndexed() : malha.geometry;
  const p = g.attributes.position, dentro = [], fora = [], v = new THREE.Vector3(), c = new THREE.Vector3();
  for (let i = 0; i < p.count; i += 3) {
    c.set(0, 0, 0);
    for (let k = 0; k < 3; k++) c.add(v.fromBufferAttribute(p, i + k).applyMatrix4(malha.matrixWorld));
    (quais(c.multiplyScalar(1 / 3)) ? dentro : fora).push(i, i + 1, i + 2);
  }
  const parte = (indice) => { const n = g.clone(); n.setIndex(indice); return n; };
  return [parte(dentro), parte(fora)];
}

export async function criarCarro(endereco = './civic.glb') {
  const carro = (await new GLTFLoader().loadAsync(endereco)).scene;
  carro.updateMatrixWorld(true);
  const pintura = new THREE.MeshPhysicalMaterial({ color: 0x857e70, metalness: 0.62, roughness: 0.42, clearcoat: 1, clearcoatRoughness: 0.06 });
  const fume = new THREE.MeshPhysicalMaterial({ color: 0x6b5a50, metalness: 0.3, roughness: 0.12, clearcoat: 1 });
  const vermelho = new THREE.MeshPhysicalMaterial({ color: 0x7d0a0f, metalness: 0.1, roughness: 0.12, clearcoat: 1 });
  // A parte de baixo da lanterna de fora é fumê, com o refletor redondo no meio. Pintado por posição, o recorte sai liso.
  // Quem gira o carro, e não a câmera, põe aqui o giro ao contrário: senão o recorte ficaria parado no lugar.
  const desfazerGiro = new THREE.Matrix4();
  vermelho.onBeforeCompile = (sh) => {
    sh.uniforms.desfazerGiro = { value: desfazerGiro };
    sh.vertexShader = sh.vertexShader.replace('#include <common>', '#include <common>\nvarying vec3 vMundo;\nuniform mat4 desfazerGiro;').replace('#include <project_vertex>', '#include <project_vertex>\nvMundo = (desfazerGiro * modelMatrix * vec4(transformed, 1.0)).xyz;');
    sh.fragmentShader = sh.fragmentShader.replace('#include <common>', '#include <common>\nvarying vec3 vMundo;').replace('#include <color_fragment>', `#include <color_fragment>
      vec2 q = vec2(abs(vMundo.x) - 0.665, vMundo.y - 0.735);
      vec2 meio = vec2(0.082, 0.048);
      vec2 d = abs(q) - meio + 0.022;
      float borda = length(max(d, 0.0)) + min(max(d.x, d.y), 0.0) - 0.022;
      float dentro = 1.0 - smoothstep(-0.002, 0.002, borda);
      float circulo = length(q - vec2(-0.035, -0.002));
      vec3 fume = vec3(0.17, 0.10, 0.07);
      fume = mix(fume, vec3(0.30, 0.21, 0.16), 1.0 - smoothstep(0.030, 0.033, circulo));
      fume = mix(fume, vec3(0.08, 0.04, 0.03), smoothstep(0.029, 0.032, circulo) * (1.0 - smoothstep(0.035, 0.038, circulo)));
      diffuseColor.rgb = mix(diffuseColor.rgb, fume, dentro);`);
  };
  const trocas = { Paint_silver: pintura, tail_amber_lens: fume, tail_clear_lens: fume, tail_red_lens: vermelho, fd_signal_L: pintura, fd_signal_R: pintura };
  const rodas = {};
  const malhas = [];
  carro.traverse((o) => { if (o.isMesh) malhas.push(o); const r = /^wheel_(FL|FR|RL|RR)/.exec(o.name); if (r && !rodas[r[1]]) rodas[r[1]] = o; });
  for (const m of malhas) {
    m.material = trocas[m.material.name] ?? m.material;
    const n = m.material.name;
    if (m.name.startsWith('front_lip')) m.visible = false;
    if (n === 'headlight_amber') { m.material.color.set(0xd8dadc); m.material.opacity = 0.5; }
    if (n === 'mirror') m.material = new THREE.MeshStandardMaterial({ color: 0x59626a, metalness: 0.9, roughness: 0.15 });
    if (n === 'headlight_housing') { m.material.color.set(0x55595c); m.material.roughness = 0.35; }
    if (n === 'tail_reflector' || n === 'tail_pill_reflector') m.material.color.set(0x7a2a28);
    if (n === 'glass') m.material = pintura;
    if (n === 'headlight_chrome' || n === 'headlight_bulb') { m.material.color.set(0x8f9396); m.material.roughness = 0.2; }
    // Pouco reflexo: no giro, o vidro de lado ficava branco por um instante, como se piscasse.
    if (n === 'window_glass') m.material = new THREE.MeshPhysicalMaterial({ name: n, color: 0x0c1110, transparent: true, opacity: 0.8, roughness: 0.3, specularIntensity: 0.04, side: m.material.side });
  }
  // A grade cromada do modelo sai inteira: a dele é preta, refeita em frente.js.
  for (const m of malhas.filter((x) => x.material.name === 'chrome')) {
    const b = caixa(m);
    if (b.min.z > 1.5 && b.max.x - b.min.x > 0.5) m.visible = false;
  }
  for (const r of Object.values(rodas)) {
    const b = caixa(r), centro = b.getCenter(new THREE.Vector3()), raio = (b.max.y - b.min.y) / 2;
    const nova = criarRoda();
    const lado = Math.sign(centro.x);
    nova.scale.setScalar(RAIO / 0.316);
    nova.rotation.y = (lado * Math.PI) / 2;
    nova.position.set(lado * (Math.max(Math.abs(b.min.x), Math.abs(b.max.x)) - RECUO), b.min.y + RAIO, centro.z);
    // console.log('roda', raio.toFixed(3), centro.toArray().map((x) => x.toFixed(3)).join(' '), 'x', b.min.x.toFixed(3), b.max.x.toFixed(3));
    r.visible = false;
    carro.add(nova);
  }
  // A peça redonda que o modelo tem na lanterna some: a do carro dele é outra.
  for (const m of malhas.filter((x) => /^tail/.test(x.material.name) || x.material === vermelho || x.material === fume || x.material.name === 'chrome')) {
    const b = caixa(m);
    if (b.max.z > -1.7 || b.min.y < 0.6 || b.max.y > 0.95) continue;
    if (/pill/.test(m.name) || /pill/.test(m.parent.name)) { m.visible = false; continue; }
  }
  // O escapamento dele é fosco, e não cromado.
  const cano = new THREE.MeshStandardMaterial({ color: 0x4a403a, metalness: 0.6, roughness: 0.6 });
  carro.add(criarFrente(malhas, pintura, separar));
  // O modelo tem o volante à direita: espelha o que está dentro da cabine, sem mexer na lataria.
  for (const m of malhas) {
    const b = caixa(m);
    if (m.material.name === 'chrome' && b.max.y < 0.4 && b.min.z < -1.9) m.material = cano;
  }
  const dentro = new THREE.Group();
  for (const m of malhas) {
    const b = caixa(m);
    const n = m.material.name;
    if (!['trim_black', 'crv_offplastic', 'fd_gaugeshit', 'Light.010', 'Light010'].includes(n) || b.min.x < -0.76 || b.max.x > 0.76) continue;
    if (b.min.z < -0.4 || b.max.z > 1.25 || b.max.y > 1.12) continue;
    const c = m.clone(false);
    c.material = m.material.clone();
    c.material.side = THREE.DoubleSide;
    m.visible = false;
    m.matrixWorld.decompose(c.position, c.quaternion, c.scale);
    dentro.add(c);
  }
  dentro.scale.x = -1;
  carro.add(dentro);
  carro.add(placa(-1), placa(1), ...sensores(malhas), ...versao(malhas));
  carro.pintura = pintura;
  carro.lanterna = vermelho;
  carro.desfazerGiro = desfazerGiro;
  return carro;
}
const RAIO = 0.316, RECUO = 0.1;

/** Placa em branco, com a faixa azul do padrão brasileiro e nada escrito. [lado] -1 é a traseira. */
function placa(lado) {
  const l = 640, a = 208, tela = Object.assign(document.createElement('canvas'), { width: l, height: a }), t = tela.getContext('2d');
  t.fillStyle = '#23262a'; t.roundRect(0, 0, l, a, 18); t.fill();
  t.fillStyle = '#eceeec'; t.beginPath(); t.roundRect(8, 8, l - 16, a - 16, 12); t.fill();
  t.fillStyle = '#1f4fa8'; t.beginPath(); t.roundRect(8, 8, l - 16, 42, [12, 12, 0, 0]); t.fill();
  const mapa = new THREE.CanvasTexture(tela);
  mapa.colorSpace = THREE.SRGBColorSpace;
  mapa.anisotropy = 8;
  const liso = new THREE.MeshStandardMaterial({ map: mapa, roughness: 0.5 }), borda = new THREE.MeshStandardMaterial({ color: 0x23262a });
  const p = new THREE.Mesh(new THREE.BoxGeometry(0.4, 0.13, 0.008), [borda, borda, borda, borda, liso, borda]);
  p.name = 'placa';
  if (lado < 0) { p.position.set(0, 0.685, -2.115); p.rotation.set(0, Math.PI, 0); p.rotateX(-0.1); } else { p.position.set(0, 0.327, 2.26); }
  return p;
}

/** Os quatro sensores do para-choque de trás, encostados na lataria. */
function sensores(malhas) {
  const raios = new THREE.Raycaster();
  const alvo = malhas.filter((m) => m.visible && m.material.name === '');
  return [-0.74, -0.27, 0.27, 0.74].flatMap((x) => {
    raios.set(new THREE.Vector3(x, 0.5, -4), new THREE.Vector3(0, 0, 1));
    const toque = raios.intersectObjects(alvo, false)[0];
    if (!toque) return [];
    const s = new THREE.Mesh(new THREE.CylinderGeometry(0.0125, 0.0125, 0.004, 24), new THREE.MeshStandardMaterial({ color: 0x6d6558, metalness: 0.4, roughness: 0.5 }));
    s.quaternion.setFromUnitVectors(new THREE.Vector3(0, 1, 0), toque.face.normal.clone().transformDirection(toque.object.matrixWorld));
    s.position.copy(toque.point);
    return [s];
  });
}

/** "LXS" e "FLEX" à direita da tampa, em cima da lataria. */
function versao(malhas) {
  const tela = Object.assign(document.createElement('canvas'), { width: 256, height: 128 }), t = tela.getContext('2d');
  t.textAlign = 'center';
  t.font = 'italic 900 58px "Arial Black", Arial';
  t.fillStyle = '#e4e6e8'; t.strokeStyle = '#55585b'; t.lineWidth = 3;
  t.strokeText('LXS', 128, 52); t.fillText('LXS', 128, 52);
  t.fillStyle = '#1d6b57'; t.beginPath(); t.roundRect(34, 68, 188, 44, 8); t.fill();
  t.fillStyle = '#e4e6e8'; t.font = 'italic 900 36px "Arial Black", Arial'; t.fillText('FLEX', 128, 103);
  const mapa = new THREE.CanvasTexture(tela);
  mapa.colorSpace = THREE.SRGBColorSpace; mapa.anisotropy = 8;
  const raios = new THREE.Raycaster(new THREE.Vector3(-0.42, 0.66, -4), new THREE.Vector3(0, 0, 1));
  const toque = raios.intersectObjects(malhas.filter((m) => m.visible && m.material.name === ''), false)[0];
  if (!toque) return [];
  const p = new THREE.Mesh(new THREE.PlaneGeometry(0.13, 0.065), new THREE.MeshStandardMaterial({ map: mapa, transparent: true, roughness: 0.4, polygonOffset: true, polygonOffsetFactor: -4 }));
  p.position.copy(toque.point).add(new THREE.Vector3(0, 0, -0.006));
  p.rotation.y = Math.PI;
  return [p];
}
