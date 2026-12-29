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

it("blocks a customer from the admin page", async () => {
  sessionStorage.setItem("access", "sample");
  vi.stubGlobal("fetch", async () => Response.json({ role: "CUSTOMER" }));
  openPage("/admin");
  expect(await screen.findByText("Access restricted")).toBeTruthy();
});
it("opens the customer's address book and saves an address", async () => {
  sessionStorage.setItem("access", "sample");
  const fetcher = vi
    .fn()
    .mockResolvedValueOnce(Response.json({ role: "CUSTOMER" }))
    .mockResolvedValueOnce(Response.json([]))
    .mockResolvedValueOnce(
      Response.json({
        id: "1",
        label: "Home",
        street: "3 Park Road",
        city: "Delhi",
        postalCode: "110001",
      }),
    );
  vi.stubGlobal("fetch", fetcher);
  openPage("/profile");
  fireEvent.click(await screen.findByText(/Delivery addresses/));
  await screen.findByText("No saved addresses yet.");
  fireEvent.click(screen.getByText("Add address"));
  for (const [field, value] of Object.entries({
    Label: "Home",
    "Street address": "3 Park Road",
    City: "Delhi",
    "Postal code": "110001",
  }))
    fireEvent.change(screen.getByLabelText(field), { target: { value } });
  fireEvent.click(screen.getByText("Save address"));
  expect(await screen.findByText("Home")).toBeTruthy();
  expect(fetcher).toHaveBeenLastCalledWith(
    "/api/v1/users/me/addresses",
    expect.objectContaining({ method: "POST" }),
  );
});
