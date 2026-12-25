// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, expect, it, vi } from "vitest";

import { api, ApiError } from "../api.js";
import { impostaLingua } from "../lingua.js";
import * as motore from "../mls/motore.js";
import { AppProvider, type AppState } from "../state.js";
import { AggiungiDispositivo } from "./AggiungiDispositivo.js";

const STATO = { token: "t", user: { id: "u", username: "anna" } } as unknown as AppState;

beforeEach(() => impostaLingua("it"));

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
  impostaLingua(undefined);
});

it.each([
  [false, /non ci sono le chiavi delle chat/],
  [true, /aspetta ancora il sì/],
])("a chi non può aggiungere dispositivi dice perché (chiavi qui: %s)", async (ci, detto) => {
  vi.spyOn(motore, "haIdentita").mockResolvedValue(ci);
  vi.spyOn(api, "emettiIngresso").mockRejectedValue(
    new ApiError("device_not_approved", "Questo dispositivo aspetta ancora il sì.", 403),
  );
  render(
    <MemoryRouter>
      <AppProvider value={STATO}>
        <AggiungiDispositivo />
      </AppProvider>
    </MemoryRouter>,
  );

  fireEvent.click(screen.getByRole("button"));
  expect(await screen.findByText(detto)).toBeTruthy();
});
