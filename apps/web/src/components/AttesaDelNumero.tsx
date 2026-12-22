import { useT } from "../lingua.js";

/**
 * Il numero da toccare su un dispositivo già approvato (ADR 0054), o la frase
 * che dice che non ce n'è nessuno.
 */
export function AttesaDelNumero({
  dispositivi,
  numero,
}: {
  dispositivi: readonly string[];
  numero: number;
}): React.ReactElement {
  const { t } = useT();

  if (dispositivi.length === 0) {
    return <p>{t("ingresso_app.conferma.nessun_dispositivo")}</p>;
  }

  return (
    <div className="stack" role="status">
      <p>{t("ingresso_app.conferma.testo", { dispositivi: dispositivi.join(", ") })}</p>
      <p aria-label={t("ingresso_app.conferma.numero", { numero })} className="numero-accesso">
        {numero}
      </p>
    </div>
  );
}
