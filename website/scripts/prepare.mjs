import { mkdir, readFile, writeFile, rm } from "node:fs/promises";
import { build, context } from "esbuild";
import sharp from "sharp";
import { compress } from "wawoff2";
import captures from "../screenshots.json" with { type: "json" };

const outdir = "public/landing";
const shots = "../docs/assets/screenshots/";
const fonts = "../app/composeApp/src/commonMain/composeResources/font/";
const watch = process.argv.includes("--watch");

// Everything here is generated. Retire hashed chunks from earlier production builds.
await rm(outdir, { recursive: true, force: true });
await mkdir(outdir, { recursive: true });

// A repeating, seeded ink texture costs one tiny decode. Avoid running SVG
// turbulence filters across a moving, full-window gradient on every device.
const grain = Buffer.alloc(96 * 96);
let seed = 2809;
for (let i = 0; i < grain.length; i++) {
  seed = (Math.imul(seed, 1664525) + 1013904223) >>> 0;
  grain[i] = 64 + (seed >>> 25);
}
await sharp(grain, { raw: { width: 96, height: 96, channels: 1 } })
  .webp({ quality: 48 }).toFile(outdir + "/paper.webp");

for (const face of ["bricolage_grotesque_700", "dm_sans_400", "dm_sans_600"]) {
  const data = await readFile(fonts + face + ".ttf");
  await writeFile(outdir + "/" + face + ".woff2", await compress(data));
}

// Encode each candidate from the original PNG. The guides keep the originals.
for (const [name, { width, height, variants }] of Object.entries(captures)) {
  const image = sharp(shots + name + ".png");
  const source = await image.metadata();
  if (source.width !== width || source.height !== height) {
    throw new Error(`Update screenshots.json for ${name} (${source.width}×${source.height})`);
  }
  const options = { quality: 87, effort: 5, smartSubsample: true };
  await image.clone().webp(options).toFile(`${outdir}/${name}.webp`);
  const quality = name === "chat-image-result" ? 78 : 84;
  for (const size of variants) {
    await image.clone().resize(size).sharpen({ sigma: 0.6, m1: 0.25, m2: 1.5 })
      .webp({ ...options, quality }).toFile(`${outdir}/${name}-${size}.webp`);
  }
}

// The slider changes only the artwork within the full app screen.
await sharp(shots + "chat-image-projection.png").extract({ left: 18, top: 206, width: 354, height: 354 })
  .webp({ quality: 80, effort: 5 }).toFile(outdir + "/chat-image-projection-square.webp");

const settings = {
  entryPoints: { home: "client/home.js", main: "styles/main.css" },
  outdir, bundle: true, splitting: true, format: "esm",
  minify: !watch, target: ["es2022", "safari16.4"],
  external: ["*.woff2", "*.webp"],
  legalComments: "inline",
};
if (watch) {
  const builder = await context(settings);
  await builder.rebuild();
  await builder.watch();
} else {
  await build(settings);
}
