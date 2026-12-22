/**
 * Un numero stabile da una scritta (FNV-1a), per scegliere sempre lo stesso
 * disegno per la stessa persona o la stessa Casa. Non è crittografia, e dal
 * disegno non si deve dedurre niente di chi è disegnato.
 */
export function impronta(testo: string): number {
  let h = 0x811c9dc5;

  for (let i = 0; i < testo.length; i += 1) {
    h ^= testo.charCodeAt(i);
    h = Math.imul(h, 0x01000193);
  }

  return h >>> 0;
}

/** Una voce di un elenco, scelta dall'impronta. `giro` separa scelte diverse. */
export function scegli<T>(elenco: readonly [T, ...T[]], seme: number, giro: number): T {
  const mescolato = Math.imul(seme ^ (giro * 0x9e3779b1), 0x85ebca6b) >>> 0;

  return elenco[(mescolato >>> 8) % elenco.length] ?? elenco[0];
}
