import { describe, expect, it } from "vitest";

import {
  makeThumbnail,
  readDimensions,
  sniffFormat,
  stripMetadata,
  thumbnailSize,
} from "./image.js";
import { decodeWebp, type RgbaImage } from "./codecs.js";
import { resolveThumbnailEngine, type ThumbnailEngine } from "./motore.js";
import {
  encodeJpegForTests,
  encodePngForTests,
  encodeWebpForTests,
  samplePixels,
} from "./fixtures.js";

describe("reading the type from the content", () => {
  it("recognises what it accepts", async () => {
    expect(sniffFormat(await encodeJpegForTests(samplePixels(64, 48)))).toBe("jpeg");
    expect(sniffFormat(await encodePngForTests(samplePixels(64, 48)))).toBe("png");
    expect(sniffFormat(await encodeWebpForTests(samplePixels(64, 48)))).toBe("webp");
  });

  it("refuses a file that only claims to be an image", () => {
    // The name and the declared type say JPEG; the bytes say otherwise, and the
    // bytes are what counts (ADR 0011, punto 1).
    expect(sniffFormat(Buffer.from("GIF89a and then whatever", "utf8"))).toBeUndefined();
    expect(sniffFormat(Buffer.from("<?php echo 'ciao'; ?>", "utf8"))).toBeUndefined();
    expect(sniffFormat(new Uint8Array(0))).toBeUndefined();
  });
});

describe("reading the size before decoding", () => {
  it("agrees with the encoders, on every accepted format", async () => {
    const pixels = samplePixels(321, 123);

    for (const [format, bytes] of [
      ["jpeg", await encodeJpegForTests(pixels)],
      ["png", await encodePngForTests(pixels)],
      ["webp", await encodeWebpForTests(pixels)],
    ] as const) {
      expect({ format, ...readDimensions(bytes, format) }).toEqual({
        format,
        height: 123,
        width: 321,
      });
    }
  });

  it("gives up on a truncated header instead of guessing", async () => {
    const jpeg = await encodeJpegForTests(samplePixels(64, 48));

    expect(readDimensions(jpeg.subarray(0, 10), "jpeg")).toBeUndefined();
    expect(readDimensions(new Uint8Array([0x89, 0x50, 0x4e, 0x47]), "png")).toBeUndefined();
  });

  /**
   * The reason the size is read from the header at all: this file is a few
   * hundred bytes and claims a picture of about a hundred million pixels, which
   * would be some four hundred megabytes of memory if anything decoded it.
   */
  it("sees a decompression bomb without decoding it", async () => {
    const bomb = await encodePngForTests(samplePixels(8, 8));
    const header = new DataView(bomb.buffer, bomb.byteOffset, bomb.byteLength);

    header.setUint32(16, 10_000);
    header.setUint32(20, 10_000);

    const claimed = readDimensions(bomb, "png")!;

    expect(claimed.width * claimed.height).toBe(100_000_000);
    expect(bomb.byteLength).toBeLessThan(1000);
  });
});

describe("stripping what is not needed to draw the image", () => {
  /** An Exif block with a recognisable payload, in the segment a phone uses for GPS. */
  function withExif(jpeg: Uint8Array, payload: string): Uint8Array {
    const body = Buffer.from(`Exif\0\0${payload}`, "utf8");
    const segment = Buffer.alloc(4 + body.byteLength);

    segment[0] = 0xff;
    segment[1] = 0xe1;
    segment.writeUInt16BE(body.byteLength + 2, 2);
    body.copy(segment, 4);

    return Buffer.concat([jpeg.subarray(0, 2), segment, jpeg.subarray(2)]);
  }

  it("removes Exif from a JPEG and leaves an image that still decodes", async () => {
    const original = await encodeJpegForTests(samplePixels(120, 90));
    const tagged = withExif(original, "GPS 45.4642 N, 9.1900 E");

    expect(Buffer.from(tagged).includes("45.4642")).toBe(true);

    const stripped = stripMetadata(tagged, "jpeg");

    expect(Buffer.from(stripped).includes("45.4642")).toBe(false);
    expect(Buffer.from(stripped).includes("Exif")).toBe(false);
    // The pixels are untouched: it is the container that was rewritten.
    expect(readDimensions(stripped, "jpeg")).toEqual({ height: 90, width: 120 });
    expect((await makeThumbnail(stripped, "jpeg", 64)).width).toBe(64);
  });

  it("removes a PNG text chunk and keeps the image readable", async () => {
    const original = await encodePngForTests(samplePixels(100, 100));
    const chunk = Buffer.alloc(12 + 20);

    chunk.writeUInt32BE(20, 0);
    chunk.write("tEXt", 4, "latin1");
    chunk.write("Comment\0scattata a casa", 8, "latin1");

    // Right after the signature and IHDR, where a writer would put it.
    const tagged = Buffer.concat([original.subarray(0, 33), chunk, original.subarray(33)]);
    const stripped = stripMetadata(tagged, "png");

    expect(Buffer.from(tagged).includes("scattata a casa")).toBe(true);
    expect(Buffer.from(stripped).includes("scattata a casa")).toBe(false);
    expect(readDimensions(stripped, "png")).toEqual({ height: 100, width: 100 });
    expect((await makeThumbnail(stripped, "png", 50)).width).toBe(50);
  });

  it("leaves a WebP it did not change intact", async () => {
    const original = await encodeWebpForTests(samplePixels(80, 60));
    const stripped = stripMetadata(original, "webp");

    expect(readDimensions(stripped, "webp")).toEqual({ height: 60, width: 80 });
    expect((await makeThumbnail(stripped, "webp", 40)).height).toBe(30);
  });

  it("hands back untouched bytes rather than mangling something it cannot parse", () => {
    const nonsense = Buffer.from([0xff, 0xd8, 0xff, 0x01, 0x02, 0x03]);

    expect(stripMetadata(nonsense, "jpeg")).toEqual(nonsense);
  });
});

const WASM = resolveThumbnailEngine("wasm");
const AUTO = resolveThumbnailEngine("auto");
/**
 * Where the Rust module is built, every thumbnail test runs on both engines.
 * CI builds it and sets ESTIA_FOTO_RICHIESTO, so there a missing module is a
 * failure, not a silent skip (ADR 0057).
 */
const RUST = AUTO.kind === "rust" ? AUTO : undefined;
const ENGINES: ThumbnailEngine[] = RUST === undefined ? [WASM] : [WASM, RUST];

describe("the Rust module is there when it must be", () => {
  it.runIf(process.env.ESTIA_FOTO_RICHIESTO === "1")("loads", () => {
    expect(AUTO).toMatchObject({ kind: "rust" });
  });
});

describe("thumbnails", () => {
  it("fits the long side and keeps the proportions", () => {
    expect(thumbnailSize({ height: 1200, width: 1600 }, 640)).toEqual({ height: 480, width: 640 });
    expect(thumbnailSize({ height: 1600, width: 1200 }, 640)).toEqual({ height: 640, width: 480 });
  });

  it("never enlarges a small image", () => {
    expect(thumbnailSize({ height: 100, width: 120 }, 640)).toEqual({ height: 100, width: 120 });
  });

  it.each(ENGINES)("is a WebP whatever went in ($kind)", async (engine) => {
    for (const [format, bytes] of [
      ["jpeg", await encodeJpegForTests(samplePixels(800, 600))],
      ["png", await encodePngForTests(samplePixels(800, 600))],
      ["webp", await encodeWebpForTests(samplePixels(800, 600))],
    ] as const) {
      const thumbnail = await makeThumbnail(bytes, format, 320, { engine });

      expect({ format, sniffed: sniffFormat(thumbnail.bytes) }).toEqual({
        format,
        sniffed: "webp",
      });
      expect(thumbnail).toMatchObject({ height: 240, width: 320 });
      // Half the size of the same thumbnail in JPEG, which is why it is WebP.
      expect(thumbnail.bytes.byteLength).toBeLessThan(bytes.byteLength);
    }
  });

  it.each(ENGINES)(
    "refuses bytes that pass the signature but do not decode ($kind)",
    async (engine) => {
      const broken = Buffer.concat([
        Buffer.from([0xff, 0xd8, 0xff, 0xe0]),
        Buffer.alloc(200, 0x41),
      ]);

      await expect(makeThumbnail(broken, "jpeg", 320, { engine })).rejects.toThrow();
    },
  );

  /**
   * The decoder reads `ff 00` as padding and keeps scanning, so a frame hidden
   * inside what looks like a segment's payload is the one it decodes. The
   * header walk must refuse the file rather than trust the fake 1×1 frame that
   * follows (revisione interna, 2026-11-27).
   */
  it("refuses a JPEG that hides its real frame behind an unknown marker", async () => {
    const real = await encodeJpegForTests(samplePixels(64, 48));
    const rest = real.subarray(2);
    const length = rest.byteLength + 2;
    const fakeSof = [0xff, 0xc0, 0x00, 0x0b, 0x08, 0x00, 0x01, 0x00, 0x01, 0x01, 0x01, 0x11, 0x00];
    const bomb = new Uint8Array([
      0xff,
      0xd8,
      0xff,
      0x00,
      length >> 8,
      length & 0xff,
      ...rest,
      ...fakeSof,
    ]);

    expect(sniffFormat(bomb)).toBe("jpeg");
    expect(readDimensions(bomb, "jpeg")).toBeUndefined();
  });
});

/** A sample with real transparency, so that premultiplying has something to do. */
function translucentPixels(width: number, height: number): RgbaImage {
  const image = samplePixels(width, height);

  for (let index = 3; index < image.data.length; index += 4) {
    image.data[index] = (index >> 4) & 0xff;
  }

  return image;
}

/** Mean absolute difference per channel, over two images of the same size. */
function meanDifference(a: RgbaImage, b: RgbaImage): number {
  let total = 0;

  for (let index = 0; index < a.data.length; index++) {
    total += Math.abs((a.data[index] ?? 0) - (b.data[index] ?? 0));
  }

  return total / a.data.length;
}

function toBuffer(bytes: Uint8Array): ArrayBuffer {
  return bytes.slice().buffer;
}

describe.runIf(RUST !== undefined)(
  "the Rust module against the WebAssembly codecs (ADR 0057)",
  () => {
    const rust = RUST as ThumbnailEngine;

    /**
     * Not byte for byte: two WebP encoders never give the same bytes. What must
     * hold is the same size and an image a person cannot tell apart.
     */
    it("makes the same thumbnail, within what a person could see", async () => {
      for (const [format, bytes] of [
        ["jpeg", await encodeJpegForTests(samplePixels(1600, 1200))],
        ["png", await encodePngForTests(translucentPixels(900, 700))],
        ["webp", await encodeWebpForTests(samplePixels(1000, 1000))],
      ] as const) {
        const fromWasm = await makeThumbnail(bytes, format, 640, { engine: WASM });
        const fromRust = await makeThumbnail(bytes, format, 640, { engine: rust });

        expect({ format, height: fromRust.height, width: fromRust.width }).toEqual({
          format,
          height: fromWasm.height,
          width: fromWasm.width,
        });

        const difference = meanDifference(
          await decodeWebp(toBuffer(fromWasm.bytes)),
          await decodeWebp(toBuffer(fromRust.bytes)),
        );

        expect({ format, close: difference < 4 }).toEqual({ format, close: true });
        // Within a third of each other: the same quality, not a bigger file.
        expect(fromRust.bytes.byteLength).toBeLessThan(fromWasm.bytes.byteLength * 1.34);
      }
    });

    it("never enlarges a small image", async () => {
      const small = await encodeJpegForTests(samplePixels(120, 100));

      expect(await makeThumbnail(small, "jpeg", 640, { engine: rust })).toMatchObject({
        height: 100,
        width: 120,
      });
    });

    /**
     * The pixel limit is checked in TypeScript on the declared dimensions first;
     * the module checks it again on the ones the decoder finds, before it
     * allocates, so a bomb that slipped past the header walk still stops.
     */
    it("refuses an image over the pixel limit on its real dimensions", async () => {
      for (const [format, bytes] of [
        ["jpeg", await encodeJpegForTests(samplePixels(200, 100))],
        ["png", await encodePngForTests(samplePixels(200, 100))],
        ["webp", await encodeWebpForTests(samplePixels(200, 100))],
      ] as const) {
        await expect(
          makeThumbnail(bytes, format, 640, { engine: rust, maxPixels: 19_999 }),
        ).rejects.toThrow(/troppo-grande/);
        await expect(
          makeThumbnail(bytes, format, 640, { engine: rust, maxPixels: 20_000 }),
        ).resolves.toMatchObject({ height: 100, width: 200 });
      }
    });

    it("does not stop the instance while it works", async () => {
      const photo = await encodeJpegForTests(samplePixels(1600, 1200));
      let ticks = 0;
      const timer = setInterval(() => (ticks += 1), 1);

      await Promise.all(
        Array.from({ length: 4 }, () => makeThumbnail(photo, "jpeg", 640, { engine: rust })),
      );
      clearInterval(timer);

      // With WebAssembly on the main thread this is zero: no timer can fire.
      expect(ticks).toBeGreaterThan(0);
    });
  },
);
