// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { api } from "../../api.js";
import { AvvisiProvider } from "../../avvisi.js";
import { impostaLingua } from "../../lingua.js";
import * as motore from "../../mls/motore.js";
import { AppProvider, type AppState } from "../../state.js";
import { ChiaviDaRimettere } from "./ChiaviDaRimettere.js";

const STATO = { token: "t", user: { id: "u", username: "anna" } } as unknown as AppState;
type Copia = NonNullable<Awaited<ReturnType<typeof api.getKeyBackup>>>;

const mostra = (onFatto = vi.fn()): ReturnType<typeof vi.fn> => {
  render(
    <MemoryRouter>
      <AppProvider value={STATO}>
        <AvvisiProvider>
          <ChiaviDaRimettere onFatto={onFatto} />
        </AvvisiProvider>
      </AppProvider>
    </MemoryRouter>,
  );
  return onFatto;
};

beforeEach(() => {
  impostaLingua("it");
  vi.stubGlobal("isSecureContext", true);
  vi.spyOn(api, "getMyDeviceKey").mockResolvedValue({ device: null });
  vi.spyOn(api, "dispositivi").mockResolvedValue({ dispositivi: [] });
  vi.spyOn(api, "getKeyBackup").mockResolvedValue({
    updatedAt: "2026-12-01T10:00:00.000Z",
  } as Copia);
  vi.spyOn(motore, "haIdentita").mockResolvedValue(false);
});

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
  impostaLingua(undefined);
});

describe("rimettere le chiavi da Dispositivi e chat (ADR 0057 §4)", () => {
  it("le rimette con la frase, senza crearne di nuove", async () => {
    const rimetti = vi.spyOn(motore, "ripristina").mockResolvedValue();
    const nuove = vi.spyOn(motore, "ricominciaDaCapo").mockResolvedValue();
    const onFatto = mostra();

    fireEvent.change(await screen.findByLabelText("Frase segreta"), {
      target: { value: "la mia frase" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Rimetti le chiavi" }));

    await waitFor(() => expect(onFatto).toHaveBeenCalledOnce());
    expect(rimetti).toHaveBeenCalledWith("t", "anna", "la mia frase");
    expect(nuove).not.toHaveBeenCalled();
  });

  it("dice perché la frase non va, e resta lì", async () => {
    vi.spyOn(motore, "ripristina").mockRejectedValue(new Error("Frase sbagliata"));
    const onFatto = mostra();

    fireEvent.change(await screen.findByLabelText("Frase segreta"), { target: { value: "no" } });
    fireEvent.click(screen.getByRole("button", { name: "Rimetti le chiavi" }));

    expect(await screen.findByText("Frase sbagliata")).toBeTruthy();
    expect(onFatto).not.toHaveBeenCalled();
  });

  it("senza la frase crea chiavi nuove solo quando lo si chiede", async () => {
    const nuove = vi.spyOn(motore, "ricominciaDaCapo").mockResolvedValue();
    const onFatto = mostra();
    const pulsante = await screen.findByRole("button", { name: "Crea chiavi nuove" });

    expect(nuove).not.toHaveBeenCalled();
    fireEvent.click(pulsante);
    await waitFor(() => expect(onFatto).toHaveBeenCalledOnce());
    expect(nuove).toHaveBeenCalledWith("t", "anna");
  });

  it.each([
    ["le chiavi ci sono", (): void => void vi.mocked(motore.haIdentita).mockResolvedValue(true)],
    [
      "non c'è una copia",
      (): void => void vi.mocked(api.getKeyBackup).mockResolvedValue(undefined),
    ],
    ["l'indirizzo non è protetto", (): void => void vi.stubGlobal("isSecureContext", false)],
  ])("non compare se %s", async (_, prepara) => {
    prepara();
    mostra();

    await waitFor(() => expect(api.dispositivi).toHaveBeenCalled());
    await new Promise((fatto) => setTimeout(fatto, 20));
    expect(screen.queryByLabelText("Frase segreta")).toBeNull();
  });
});
