// A roda original de 16" do Civic G8, pintada de preto, com pneu 205/55. Medidas em metros; o eixo é o Z e a face de fora olha para +Z.
import * as THREE from 'three';

const PNEU = 0.316, ARO = 0.208, LARGURA = 0.205;

const torno = (pontos, material) => {
  const g = new THREE.LatheGeometry(pontos.map(([r, z]) => new THREE.Vector2(r, z)), 96);
  g.rotateX(Math.PI / 2); // o torno gira em Y
  return new THREE.Mesh(g, material);
};

const E = 0.00098; // o emblema foi desenhado em 40 x 33

/** Retângulo de cantos redondos, com a base mais estreita que o topo. */
function moldura(forma, f) {
  const t = 20 * E * f, b = 15.5 * E * f, a = 16.5 * E * f, c = 6 * E * f;
  forma.moveTo(-t + c, a);
  forma.lineTo(t - c, a);
  forma.quadraticCurveTo(t, a, t - 0.3 * c, a - c);
  forma.lineTo(b + 0.2 * c, -a + c);
  forma.quadraticCurveTo(b, -a, b - c, -a);
  forma.lineTo(-b + c, -a);
  forma.quadraticCurveTo(-b, -a, -b - 0.2 * c, -a + c);
  forma.lineTo(-t + 0.3 * c, a - c);
  forma.quadraticCurveTo(-t, a, -t + c, a);
  return forma;
}

function agaDaHonda() {
  const h = new THREE.Shape();
  const p = (x, y) => [x * E, y * E];
  h.moveTo(...p(-15.5, 14.8));
  h.lineTo(...p(-9.6, 14.8));
  h.quadraticCurveTo(...p(-8.6, 6), ...p(-7.2, 2.6));
  h.quadraticCurveTo(...p(0, 1.4), ...p(7.2, 2.6));
  h.quadraticCurveTo(...p(8.6, 6), ...p(9.6, 14.8));
  h.lineTo(...p(15.5, 14.8));
  h.quadraticCurveTo(...p(14, 0), ...p(11.6, -14.8));
  h.lineTo(...p(5.6, -14.8));
  h.quadraticCurveTo(...p(6.6, -8), ...p(6.4, -3.4));
  h.quadraticCurveTo(...p(0, -2.6), ...p(-6.4, -3.4));
  h.quadraticCurveTo(...p(-6.6, -8), ...p(-5.6, -14.8));
  h.lineTo(...p(-11.6, -14.8));
  h.quadraticCurveTo(...p(-14, 0), ...p(-15.5, 14.8));
  return h;
}

/** O emblema da Honda, em relevo e com 39 mm de largura: a moldura mais larga em cima e o "H" de pernas curvas, que encosta nela. */
export function emblema(fundo) {
  const cromo = new THREE.MeshStandardMaterial({ color: 0xe8eaec, metalness: 0.85, roughness: 0.22 });
  const grupo = new THREE.Group();
  const chapa = (forma, z, alto, material) => {
    const g = new THREE.ExtrudeGeometry(forma, { depth: alto, bevelEnabled: true, bevelThickness: 0.0006, bevelSize: 0.0004, bevelOffset: -0.0004, bevelSegments: 2, curveSegments: 12 });
    const peca = new THREE.Mesh(g, material);
    peca.position.z = z;
    grupo.add(peca);
  };
  chapa(moldura(new THREE.Shape(), 1), 0, 0.001, fundo);
  const anel = moldura(new THREE.Shape(), 1);
  anel.holes.push(moldura(new THREE.Path(), 0.88));
  chapa(anel, 0.001, 0.0016, cromo);
  chapa(agaDaHonda(), 0.001, 0.0016, cromo);
  return grupo;
}

export function criarRoda() {
  const preto = new THREE.MeshPhysicalMaterial({ color: 0x1b1c1e, metalness: 0.35, roughness: 0.42, clearcoat: 0.5, clearcoatRoughness: 0.3, side: THREE.DoubleSide });
  const fundo = new THREE.MeshStandardMaterial({ color: 0x08080a, metalness: 0.2, roughness: 0.85, side: THREE.DoubleSide });
  const borracha = new THREE.MeshStandardMaterial({ color: 0x151516, roughness: 0.92, side: THREE.DoubleSide });
  const prata = new THREE.MeshStandardMaterial({ color: 0xc4c7ca, metalness: 0.75, roughness: 0.35, side: THREE.DoubleSide });
  const disco = new THREE.MeshStandardMaterial({ color: 0x3a3c3f, metalness: 0.8, roughness: 0.5, side: THREE.DoubleSide });
  const roda = new THREE.Group();
  const m = LARGURA / 2;

  roda.add(torno([[ARO - 0.004, -m + 0.012], [0.235, -m + 0.002], [0.275, -m], [0.303, -m + 0.012], [0.312, -m + 0.026], [PNEU, -m + 0.05], [PNEU, m - 0.05],
    [0.312, m - 0.026], [0.303, m - 0.012], [0.275, m], [0.235, m - 0.002], [ARO - 0.004, m - 0.012]], borracha));
  for (const z of [-0.045, -0.015, 0.015, 0.045]) roda.add(torno([[PNEU + 0.0004, z - 0.004], [PNEU + 0.0004, z + 0.004]], fundo));

  // Beirada do aro e o tambor por dentro.
  roda.add(torno([[ARO + 0.003, m - 0.014], [ARO + 0.002, m - 0.006], [ARO - 0.004, m - 0.004], [ARO - 0.011, m - 0.010], [ARO - 0.015, m - 0.024]], preto));
  roda.add(torno([[ARO - 0.015, m - 0.024], [ARO - 0.024, m - 0.06], [ARO - 0.026, -m + 0.02]], fundo));
  roda.add(torno([[0.0, -0.03], [ARO - 0.026, -0.03]], fundo));
  roda.add(torno([[0.06, -0.012], [0.131, -0.012], [0.131, -0.03]], disco));

  // Cinco raios retos, que alargam para fora, com a borda chanfrada.
  const raio = new THREE.Shape();
  raio.moveTo(-0.021, 0.028);
  raio.lineTo(0.021, 0.028);
  raio.lineTo(0.0355, ARO - 0.014);
  raio.quadraticCurveTo(0, ARO - 0.008, -0.0355, ARO - 0.014);
  raio.closePath();
  const g = new THREE.ExtrudeGeometry(raio, { depth: 0.022, bevelEnabled: true, bevelThickness: 0.009, bevelSize: 0.006, bevelOffset: -0.003, bevelSegments: 2, steps: 1, curveSegments: 10 });
  const p = g.attributes.position;
  // O raio afunda um pouco até o cubo.
  for (let i = 0; i < p.count; i++) p.setZ(i, p.getZ(i) + 0.050 - 0.020 * (1 - Math.min(1, p.getY(i) / (ARO - 0.02))) ** 1.5);
  g.computeVertexNormals();
  for (let i = 0; i < 5; i++) {
    const r = new THREE.Mesh(g, preto);
    r.rotation.z = (i * 2 * Math.PI) / 5;
    roda.add(r);
  }

  // Cubo, parafusos entre os raios e a calota central com o emblema.
  roda.add(torno([[0, 0.052], [0.050, 0.052], [0.066, 0.046], [0.072, 0.034], [0.072, 0.0]], preto));
  for (let i = 0; i < 5; i++) {
    const a = ((i + 0.5) * 2 * Math.PI) / 5 + Math.PI / 2;
    const porca = new THREE.Mesh(new THREE.CylinderGeometry(0.0085, 0.0095, 0.012, 6), prata);
    porca.rotation.x = Math.PI / 2;
    porca.position.set(Math.cos(a) * 0.0572, Math.sin(a) * 0.0572, 0.055);
    roda.add(porca);
  }
  roda.add(torno([[0, 0.076], [0.026, 0.075], [0.0325, 0.071], [0.0345, 0.050]], prata));
  const marca = emblema(new THREE.MeshStandardMaterial({ color: 0x4a4d51, metalness: 0.5, roughness: 0.6 }));
  marca.position.z = 0.0745;
  roda.add(marca);
  return roda;
}
