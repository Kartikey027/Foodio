// @vitest-environment jsdom
import { it, expect, vi, afterEach } from "vitest";
import { render, screen, cleanup, fireEvent } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import App from "./App";
afterEach(() => {
  cleanup();
  sessionStorage.clear();
  vi.unstubAllGlobals();
});
function openPage(path: string) {
  render(
    <MemoryRouter initialEntries={[path]}>
      <App />
    </MemoryRouter>,
  );
}
it("redirects anonymous profile visits", () => {
  openPage("/profile");
  expect(screen.getByText("Welcome back")).toBeTruthy();
});
it("restores a session from the API", async () => {
  sessionStorage.setItem("access", "sample");
  vi.stubGlobal("fetch", async () =>
    Response.json({ name: "Asha", role: "CUSTOMER" }),
  );
  openPage("/profile");
  expect(screen.getByRole("status")).toBeTruthy();
  expect(await screen.findByText("Asha")).toBeTruthy();
});
it("shows login errors", async () => {
  vi.stubGlobal("fetch", async () =>
    Response.json({ detail: "Incorrect email or password." }, { status: 401 }),
  );
  openPage("/login");
  fireEvent.change(screen.getByLabelText("Email"), {
    target: { value: "sam@example.com" },
  });
  fireEvent.change(screen.getByLabelText("Password"), {
    target: { value: "example123" },
  });
  fireEvent.click(screen.getByRole("button"));
  expect((await screen.findByRole("alert")).textContent).toContain("Incorrect");
});
