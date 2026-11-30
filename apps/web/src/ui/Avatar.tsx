import { useEffect, useState } from "react";

import { mediaObjectUrl } from "../media.js";
import { useTokenSeCe } from "../state.js";

/**
 * La faccia di una persona.
 *
 * Con una foto del profilo ([ADR 0055]) si mostra la sua miniatura, scesa con
 * la sessione come ogni immagine (ADR 0012); senza, o finché non è arrivata,
 * le iniziali su un fondo colorato. Le iniziali restano sotto, così una foto
 * che non arriva non lascia un buco.
 *
 * Il colore **è una classe**, non un attributo `style`, e la ragione è la
 * policy dell'istanza: `style-src 'self'` senza `unsafe-inline` fa scartare dal
 * browser qualunque colore scritto sull'elemento.
 */

const PALETTES = 6;

/** Deterministico e stabile: la stessa persona ha sempre lo stesso colore. */
function paletteOf(seed: string): number {
  let hash = 0;

  for (const character of seed) {
    hash = (hash * 31 + character.codePointAt(0)!) % 100_000;
  }

  return hash % PALETTES;
}

/** Una lettera, o due se il nome ne offre due distinte. */
function initialsOf(name: string, fallback: string): string {
  const words = name
    .trim()
    .split(/\s+/)
    .filter((word) => word !== "");

  if (words.length === 0) {
    return (fallback[0] ?? "?").toUpperCase();
  }

  const first = words[0]?.[0] ?? "";
  const second = words.length > 1 ? (words.at(-1)?.[0] ?? "") : "";

  return `${first}${second}`.toUpperCase();
}

export type AvatarSize = "sm" | "md" | "lg" | "xl";

export interface AvatarProps {
  /** Il nome visibile: è da qui che escono le iniziali. */
  displayName: string;
  /** Lo username: decide il colore, perché non cambia quando cambia il nome. */
  username: string;
  size?: AvatarSize;
  /** La foto del profilo, se la persona ne ha una. */
  avatarId?: string | undefined;
}

export function Avatar({
  avatarId,
  displayName,
  username,
  size = "md",
}: AvatarProps): React.ReactElement {
  const token = useTokenSeCe();
  const [foto, setFoto] = useState<{ id: string; url: string } | undefined>();

  useEffect(() => {
    if (avatarId === undefined || token === undefined) {
      return;
    }
    let vivo = true;
    mediaObjectUrl(token, avatarId, "thumbnail").then(
      (url) => {
        if (vivo) {
          setFoto({ id: avatarId, url });
        }
      },
      () => {
        // Restano le iniziali.
      },
    );
    return () => {
      vivo = false;
    };
  }, [avatarId, token]);

  const mostrata = foto !== undefined && foto.id === avatarId ? foto.url : undefined;

  return (
    <span
      aria-hidden="true"
      className={`avatar avatar--${size} avatar--c${String(paletteOf(username))}`}
    >
      {mostrata === undefined ? initialsOf(displayName, username) : <img alt="" src={mostrata} />}
    </span>
  );
}
