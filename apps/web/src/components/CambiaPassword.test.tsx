// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { api } from "../api.js";
import { AvvisiProvider } from "../avvisi.js";
import { impostaLingua } from "../lingua.js";
import { AppProvider, type AppState } from "../state.js";
import { CambiaPassword } from "./CambiaPassword.js";
import { PasswordProvvisoria } from "./PasswordProvvisoria.js";

const STATO = { token: "t", user: { id: "u", username: "anna" } } as unknown as AppState;
const NUOVA = "una-password-nuova";

const mostra = (cosa: React.ReactElement): void => {
  render(
    <MemoryRouter>
      <AppProvider value={STATO}>
        <AvvisiProvider>{cosa}</AvvisiProvider>
      </AppProvider>
    </MemoryRouter>,
  );
};

const scrivi = (campo: string, valore: string): void => {
  fireEvent.change(screen.getByLabelText(campo), { target: { value: valore } });
};

const pulsante = (): HTMLButtonElement =>
  screen.getByRole<HTMLButtonElement>("button", { name: "Cambia password" });

beforeEach(() => impostaLingua("it"));

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
  impostaLingua(undefined);
});

describe("cambiare la password (ADR 0058)", () => {
  it("chiede quella attuale, e non parte finché le due nuove non coincidono", async () => {
    vi.spyOn(api, "statoPassword").mockResolvedValue({ provvisoria: false, serveAttuale: true });
    const cambia = vi.spyOn(api, "cambiaPassword").mockResolvedValue({ sessioniChiuse: 0 });
    mostra(<CambiaPassword />);

    scrivi("Password attuale", "quella-di-prima");
    scrivi("Password nuova", NUOVA);
    scrivi("Ripeti la password nuova", "un-altra-password");
    expect(pulsante().disabled).toBe(true);
    expect(screen.getByText("Le due password non coincidono.")).toBeDefined();

    scrivi("Ripeti la password nuova", NUOVA);
    fireEvent.click(pulsante());
    await waitFor(() =>
      expect(cambia).toHaveBeenCalledWith("t", { attuale: "quella-di-prima", nuova: NUOVA }),
    );
  });

  it("da un dispositivo approvato non la chiede", async () => {
    vi.spyOn(api, "statoPassword").mockResolvedValue({ provvisoria: false, serveAttuale: false });
    const cambia = vi.spyOn(api, "cambiaPassword").mockResolvedValue({ sessioniChiuse: 0 });
    mostra(<CambiaPassword />);

    await waitFor(() => expect(screen.queryByLabelText("Password attuale")).toBeNull());
    scrivi("Password nuova", NUOVA);
    scrivi("Ripeti la password nuova", NUOVA);
    fireEvent.click(pulsante());
    await waitFor(() => expect(cambia).toHaveBeenCalledWith("t", { nuova: NUOVA }));
  });

  it("una password provvisoria si fa notare su ogni pagina", async () => {
    vi.spyOn(api, "statoPassword").mockResolvedValue({ provvisoria: true, serveAttuale: true });
    mostra(<PasswordProvvisoria />);
    expect(await screen.findByText("La tua password è provvisoria")).toBeDefined();
  });
});
