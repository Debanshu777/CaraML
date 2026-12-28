import type { ComponentProps } from "react";
import captures from "../screenshots.json";

// The moving phone and the gallery share the same image at the handoff.
// Allow for the bezel around the smaller sticky phone on narrow screens.
const gallerySizes = "(max-width: 759px) min(46vw, 19svh, 11rem), (max-width: 1100px) clamp(14rem, 27.7vw, 18.5rem), clamp(14rem, 33.1svh, 18.5rem)";

type Props = Pick<ComponentProps<"img">, "className" | "decoding" | "fetchPriority" | "loading" | "sizes"> & {
  name: keyof typeof captures;
  alt: string;
};

export function Screenshot({ name, sizes = gallerySizes, ...props }: Props) {
  const { width, height, variants } = captures[name];
  const base = "landing/" + name;
  const sources = variants.map(w => `${base}-${w}.webp ${w}w`);
  sources.push(`${base}.webp ${width}w`);
  return <img {...props} width={width} height={height} sizes={sizes} srcSet={sources.join(", ")} src={base + ".webp"} />;
}
