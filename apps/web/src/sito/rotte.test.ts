import { describe, expect, it } from "vitest";

import { rottaDelSito } from "./rotte.js";

describe("gli indirizzi del sito della Casa", () => {
  it("chi non è entrato vede solo la soglia", () => {
    expect(rottaDelSito("/accedi", undefined)).toEqual({ vista: "soglia" });
    expect(rottaDelSito("/entra", undefined)).toEqual({ vista: "soglia" });
    expect(rottaDelSito("/", undefined)).toEqual({ vai: "/accedi" });
    expect(rottaDelSito("/casa/persone", undefined)).toEqual({ vai: "/accedi" });
  });

  it("ogni parte del palazzo ha la sua pagina, per chi amministra", () => {
    expect(rottaDelSito("/", "instance_admin")).toEqual({ vista: "fuori" });
    expect(rottaDelSito("/casa/persone", "instance_admin")).toEqual({ vista: "persone" });
    expect(rottaDelSito("/casa/rete/", "instance_admin")).toEqual({ vista: "case" });
    expect(rottaDelSito("/casa/copie", "instance_admin")).toEqual({ vista: "copie" });
    expect(rottaDelSito("/casa/manutenzione", "instance_admin")).toEqual({ vista: "cura" });
  });

  it("chi abita la Casa ha solo le proprie pagine", () => {
    expect(rottaDelSito("/impostazioni", "member")).toEqual({ vista: "tu" });
    expect(rottaDelSito("/impostazioni/dispositivi", "member")).toEqual({ vista: "tu" });
    for (const pagina of ["/casa/persone", "/casa/rete", "/casa/copie", "/casa/manutenzione"]) {
      expect(rottaDelSito(pagina, "member")).toEqual({ vai: "/" });
    }
    // Chi modera arriva alle segnalazioni, e a nient'altro.
    expect(rottaDelSito("/casa/rete", "instance_moderator")).toEqual({ vista: "case" });
    expect(rottaDelSito("/casa/copie", "instance_moderator")).toEqual({ vai: "/" });
  });

  it("i segnalibri di prima portano da qualche parte", () => {
    expect(rottaDelSito("/casa", "instance_admin")).toEqual({ vai: "/" });
    expect(rottaDelSito("/amministrazione", "instance_admin")).toEqual({ vai: "/" });
    expect(rottaDelSito("/impostazioni/amministrazione/backup", "instance_admin")).toEqual({
      vai: "/casa/copie",
    });
    expect(rottaDelSito("/@anna", "member")).toEqual({ vai: "/impostazioni/profilo" });
    for (const pagina of ["/messaggi", "/notifiche", "/p/123", "/accedi", "/niente"]) {
      expect(rottaDelSito(pagina, "member")).toEqual({ vai: "/" });
    }
  });
});
