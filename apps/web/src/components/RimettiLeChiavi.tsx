import { useState } from "react";

import { useT } from "../lingua.js";
import { Alert, Button, TextField } from "../ui/index.js";

/**
 * La frase segreta che riapre la copia delle chiavi, e la strada di chi non la
 * vuole usare adesso. Lo stesso modulo sta all'ingresso dell'app per computer e,
 * nel sito, in Dispositivi e chat (ADR 0057 §4).
 */
export function RimettiLeChiavi({
  autoFocus = false,
  onRimetti,
  onSalta,
  salta,
}: {
  autoFocus?: boolean;
  onRimetti: (frase: string) => Promise<void>;
  onSalta: () => void | Promise<void>;
  /** Che cosa succede senza la frase: entrare lo stesso, o farsi chiavi nuove. */
  salta: string;
}): React.ReactElement {
  const { t } = useT();
  const [frase, setFrase] = useState("");
  const [errore, setErrore] = useState<string | undefined>();
  const [occupato, setOccupato] = useState(false);

  const prova = async (gesto: () => void | Promise<void>): Promise<void> => {
    setOccupato(true);
    setErrore(undefined);

    try {
      await gesto();
    } catch (causa) {
      // Il motivo lo sa chi ha provato ad aprire la copia: frase sbagliata, o
      // una copia di prima del passaggio che qui non serve (euristica 9).
      setErrore(
        causa instanceof Error && causa.message.length > 0 ? causa.message : t("ripristino.errore"),
      );
    } finally {
      setOccupato(false);
    }
  };

  return (
    <>
      {errore !== undefined && <Alert tone="error">{errore}</Alert>}

      <form
        className="rimetti"
        onSubmit={(event) => {
          event.preventDefault();
          void prova(() => onRimetti(frase));
        }}
      >
        <TextField
          autoFocus={autoFocus}
          label={t("ripristino.frase")}
          onChange={(event) => setFrase(event.target.value)}
          required
          type="password"
          value={frase}
        />

        <Button block disabled={occupato || frase.length === 0} type="submit">
          {occupato ? t("comune.un_momento") : t("ripristino.rimetti")}
        </Button>
        <Button
          block
          disabled={occupato}
          onClick={() => void prova(onSalta)}
          type="button"
          variant="secondary"
        >
          {salta}
        </Button>
      </form>
    </>
  );
}
