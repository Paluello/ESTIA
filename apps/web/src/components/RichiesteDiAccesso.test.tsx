// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { api } from "../api.js";
import { AvvisiProvider } from "../avvisi.js";
import { impostaLingua } from "../lingua.js";
import { AppProvider, type AppState } from "../state.js";
import { RichiesteDiAccesso } from "./RichiesteDiAccesso.js";
import { SbloccaLeChat } from "./SbloccaLeChat.js";

vi.mock("../mls/ovunque.js", () => ({ allineaOvunque: vi.fn(async () => 0) }));

const STATO = {
  instance: { lingua: "it", memberCount: 1, name: "Casa", publicKey: "k", state: "configured" },
  modo: "istanza",
  refreshInstance: async () => {},
  refreshUser: async () => {},
  setModo: () => {},
  signIn: () => {},
  signOut: () => {},
  token: "t",
  user: { id: "u", username: "anna" },
} as unknown as AppState;

const mostra = (cosa: React.ReactElement): void => {
  render(
    <MemoryRouter>
      <AppProvider value={STATO}>
        <AvvisiProvider>{cosa}</AvvisiProvider>
      </AppProvider>
    </MemoryRouter>,
  );
};

beforeEach(() => {
  impostaLingua("it");
  // jsdom non ha i dialoghi modali.
  HTMLDialogElement.prototype.showModal = function () {
    this.open = true;
  };
  HTMLDialogElement.prototype.close = function () {
    this.open = false;
  };
});

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
  impostaLingua(undefined);
});

describe("il numero da toccare (ADR 0054)", () => {
  it("un browser approvato vede i tre numeri e manda quello che si tocca", async () => {
    vi.spyOn(api, "accessiInAttesa").mockResolvedValue({
      accessi: [
        {
          creatoIl: new Date().toISOString(),
          etichetta: "iPhone nuovo",
          id: "a-1",
          scadeIl: new Date(Date.now() + 60_000).toISOString(),
          scelte: [12, 47, 88],
        },
      ],
    });
    const conferma = vi.spyOn(api, "confermaAccesso").mockResolvedValue({ ok: true });
    mostra(<RichiesteDiAccesso />);

    fireEvent.click(await screen.findByRole("button", { name: "47" }));
    await waitFor(() => expect(conferma).toHaveBeenCalledWith("t", "a-1", 47));
    await waitFor(() => expect(screen.queryByRole("button", { name: "47" })).toBeNull());
  });

  it("chi è a metà chiede il numero con un pulsante solo", async () => {
    vi.spyOn(api, "chiediIlSi").mockResolvedValue({
      dispositivi: ["iPhone di Anna"],
      numero: 47,
      recupero: false,
      scadeIl: new Date(Date.now() + 60_000).toISOString(),
    });
    mostra(<SbloccaLeChat ricontrolla={async () => {}} token="t" />);

    fireEvent.click(screen.getByRole("button", { name: "Sblocca le chat" }));
    expect(await screen.findByText("47")).toBeTruthy();
    expect(screen.getByText(/iPhone di Anna/)).toBeTruthy();
  });

  it("senza nessun dispositivo che confermi non mostra un numero inutile", async () => {
    vi.spyOn(api, "chiediIlSi").mockResolvedValue({
      dispositivi: [],
      numero: 47,
      recupero: true,
      scadeIl: new Date(Date.now() + 60_000).toISOString(),
    });
    mostra(<SbloccaLeChat ricontrolla={async () => {}} token="t" />);

    fireEvent.click(screen.getByRole("button", { name: "Sblocca le chat" }));
    expect(await screen.findByText(/Non hai nessun altro dispositivo/)).toBeTruthy();
    expect(screen.queryByText("47")).toBeNull();
    expect(screen.getByText(/riaprire il tuo account/)).toBeTruthy();
  });
});
