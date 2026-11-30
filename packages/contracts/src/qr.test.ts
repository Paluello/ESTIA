import { describe, expect, it } from "vitest";

import { createQrMatrix } from "./qr.js";

/**
 * La matrice di «hello», decodificata con ZXing e OpenCV il 2026-11-30. Il
 * codificatore di prima produceva un 21×21 con i riquadri giusti e il resto
 * illeggibile: un controllo sulla sola forma non l'avrebbe preso.
 */
const HELLO = [
  "#######.......#######",
  "#.....#..#.##.#.....#",
  "#.###.#.#.###.#.###.#",
  "#.###.#.#.#.#.#.###.#",
  "#.###.#.#.#.#.#.###.#",
  "#.....#.#..#..#.....#",
  "#######.#.#.#.#######",
  "........#.#..........",
  "#.#####...##..#####..",
  "###.#..#..#####..##.#",
  ".##.#.#.....#.##.###.",
  "....##.#...####..##..",
  ".#.#..####..#..#....#",
  "........###.#..#.#..#",
  "#######..#.#.#..#.##.",
  "#.....#.#.#....#####.",
  "#.###.#.##.#.#..#..#.",
  "#.###.#.##.#####.#...",
  "#.###.#.#...#.##..#..",
  "#.....#..#.####.###..",
  "#######.#...#...#..#.",
];

describe("createQrMatrix", () => {
  it("dà la matrice che un lettore vero decodifica", () => {
    expect(
      createQrMatrix("hello").map((riga) => riga.map((c) => (c ? "#" : ".")).join("")),
    ).toEqual(HELLO);
  });

  it("sceglie una versione che contiene un invito intero", () => {
    const invito = `estia://invito?casa=${"a".repeat(64)}&codice=ABCD-EFGH-IJKL&ticket=${"b".repeat(200)}`;
    const matrice = createQrMatrix(invito);

    expect(matrice.length).toBeGreaterThan(21);
    expect(matrice.every((riga) => riga.length === matrice.length)).toBe(true);
  });
});
