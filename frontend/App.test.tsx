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
it("reviews server totals and sends a checkout key", async () => {
  sessionStorage.setItem("access", "sample");
  const quote = {
    city: "Delhi",
    items: [
      {
        id: "dish",
        name: "Pizza",
        restaurant_name: "Oven",
        qty: 1,
        price: 300,
        available: true,
      },
    ],
    subtotal: 300,
    fee: 35,
    total: 335,
    discount: 0,
  };
  const get = vi.fn(async (path: string, options: RequestInit) => {
    if (path.endsWith("/addresses"))
      return Response.json([
        { id: "home", label: "Home", city: "Delhi", street: "Park" },
      ]);
    if (path.endsWith("/me")) return Response.json({ role: "CUSTOMER" });
    if (path.endsWith("/orders")) return Response.json({ id: "order" });
    if (path.includes("/work")) return Response.json([]);
    return Response.json(quote);
  });
  vi.stubGlobal("fetch", get);
  openPage("/cart");
  await screen.findByText(/Home · Park/);
  fireEvent.change(screen.getByRole("combobox"), { target: { value: "home" } });
  fireEvent.click(screen.getByText("Review order"));
  fireEvent.click(await screen.findByText("Place order"));
  await screen.findByText("Order details");
  expect(get).toHaveBeenCalledWith(
    "/api/v1/orders",
    expect.objectContaining({
      headers: expect.objectContaining({
        "Idempotency-Key": expect.any(String),
      }),
      body: JSON.stringify({ address: "home", expected: 335 }),
    }),
  );
});

it("offers reviews only for delivered orders and displays the timeline", async () => {
  sessionStorage.setItem("access", "sample");
  const calls = vi.fn(async (path: string) => {
    if (path.endsWith("/me")) return Response.json({ role: "CUSTOMER" });
    if (path.endsWith("/reviews/abc"))
      return new Response(null, { status: 204 });
    return Response.json([
      {
        id: "abc",
        status: "DELIVERED",
        payment: "SUCCEEDED",
        restaurant_name: "Oven",
        total: 300,
        fee: 35,
        discount: 0,
        subtotal: 265,
        created: "2026-01-01",
        items: [],
        history: [{ state: "PICKED_UP", occurred: "2026-01-01" }],
      },
    ]);
  });
  vi.stubGlobal("fetch", calls);
  openPage("/orders/abc");
  await screen.findByText(/PICKED UP/);
  fireEvent.click(screen.getByText("Review this restaurant"));
  fireEvent.change(screen.getByLabelText("Your review"), {
    target: { value: "Superb" },
  });
  fireEvent.click(screen.getByText("Submit review"));
  expect(calls).toHaveBeenCalledWith(
    "/api/v1/reviews/abc",
    expect.objectContaining({
      method: "POST",
      body: JSON.stringify({ stars: 5, comment: "Superb" }),
    }),
  );
});
