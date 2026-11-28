import { useEffect, useState } from "react";

import { api } from "../../api.js";

/**
 * Con chi di un'altra Casa ho la mano stretta ([ADR 0053]), come chiavi
 * `casa:nome`: le stesse di `chiaveDi` in `CercaPersone`.
 *
 * Serve a proporre, per una chat o un gruppo, solo chi ci può davvero
 * entrare. Chi abita la mia Casa non ha bisogno di esserci: ha la stretta di
 * base. Finché l'elenco non è arrivato vale `undefined`, e chi lo usa non
 * nasconde nessuno.
 *
 * [ADR 0053]: ../../../../../docs/adr/0053-la-stretta-di-mano.md
 */
export function useStrette(token: string): ReadonlySet<string> | undefined {
  const [strette, setStrette] = useState<ReadonlySet<string> | undefined>();

  useEffect(() => {
    let vivo = true;

    api
      .strette(token)
      .then((vista) => {
        if (vivo) {
          setStrette(
            new Set(
              vista.strette
                .filter((s) => s.instanceKey !== undefined)
                .map((s) => `${s.instanceKey ?? ""}:${s.username}`),
            ),
          );
        }
      })
      .catch(() => undefined);

    return () => {
      vivo = false;
    };
  }, [token]);

  return strette;
}

/** Se una persona di un'altra Casa si può proporre: solo con la mano stretta. */
export function proponibile(
  strette: ReadonlySet<string> | undefined,
  persona: { instanceKey?: string | undefined; username: string },
): boolean {
  return (
    persona.instanceKey === undefined ||
    strette === undefined ||
    strette.has(`${persona.instanceKey}:${persona.username}`)
  );
}
