import { Operations, Reviews } from "./Operations";
import { Cart, Add } from "./Cart";
import { useEffect, useState, type FormEvent, type ReactNode } from "react";
import { Link, useLocation } from "react-router-dom";
import { api, type Profile } from "./api";

export function useData<T>(url: string, interval = 0) {
  const [revision, reload] = useState(0);
  const [result, set] = useState<{ url: string; data?: T; error?: string }>();
  useEffect(() => {
    let live = true;
    let pending = false;
    async function load() {
      if (pending) return;
      pending = true;
      try {
        const data = await api<T>(url);
        if (live) set({ url, data });
      } catch (e) {
        if (live) set({ url, error: (e as Error).message });
      } finally {
        pending = false;
      }
    }
    if (url) load();
    const timer = interval && url ? setInterval(load, interval) : undefined;
    return () => {
      live = false;
      clearInterval(timer);
    };
  }, [url, revision, interval]);
  return {
    data: result?.url === url ? result?.data : undefined,
    error: result?.url === url ? result?.error : undefined,
    refresh: () => reload((x) => x + 1),
  };
}
export function Action({
  children,
  run,
  form = false,
}: {
  children: ReactNode;
  run: (values: Record<string, string>) => Promise<unknown>;
  form?: boolean;
}) {
  const [busy, setBusy] = useState(false),
    [error, setError] = useState("");
  async function send(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const f = e.currentTarget;
    setBusy(true);
    setError("");
    try {
      await run(Object.fromEntries(new FormData(f)) as Record<string, string>);
      f.reset();
    } catch (e) {
      setError((e as Error).message);
    } finally {
      setBusy(false);
    }
  }
  return (
    <form className={form ? "editor" : "inline-block"} onSubmit={send}>
      <fieldset disabled={busy}>
        {form ? children : <button>{children}</button>}
      </fieldset>
      {error && <p role="alert">{error}</p>}
    </form>
  );
}
type Restaurant = {
  id: string;
  name: string;
  cuisine: string;
  street: string;
  city: string;
  image: string;
  accepting: boolean;
  opens: string;
  closes: string;
  status: string;
  is_open: boolean;
  rating: number;
  reviews: number;
  cheapest: number;
  highest: number;
};
export type Dish = {
  id: string;
  name: string;
  section: string;
  category_id: string;
  description: string;
  image: string;
  price: number;
  veg: boolean;
  available: boolean;
};
type Menu = {
  restaurant: Restaurant;
  items: Dish[];
  categories: { id: string; name: string }[];
};
export const money = (v: number) =>
  new Intl.NumberFormat("en-IN", { style: "currency", currency: "INR" }).format(
    v,
  );
function Photo({ url }: { url: string }) {
  return url ? (
    <img loading="lazy" referrerPolicy="no-referrer" src={url} alt="" />
  ) : null;
}
function Pages({
  page,
  more,
  go,
}: {
  page: number;
  more: boolean;
  go: (n: number) => void;
}) {
  return (
    <div className="mt-5">
      {page > 0 && <button onClick={() => go(page - 1)}>Previous</button>}
      {more && <button onClick={() => go(page + 1)}>Next</button>}
    </div>
  );
}
function Explore() {
  const [query, change] = useState(""),
    [page, go] = useState(0);
  const { data, error } = useData<Restaurant[]>(
    "restaurants?page=" + page + "&" + query,
  );
  return (
    <>
      <h2>Find your next meal</h2>
      <form
        className="filters"
        onSubmit={(e) => {
          e.preventDefault();
          go(0);
          change(
            new URLSearchParams(
              new FormData(e.currentTarget) as never,
            ).toString(),
          );
        }}
      >
        <input
          name="q"
          aria-label="Search"
          placeholder="Restaurant, cuisine or dish"
        />
        <select name="sort" aria-label="Sort">
          <option value="rating">Top rated</option>
          <option value="price">Lowest price</option>
        </select>
        <input
          type="number"
          name="max"
          min="1"
          placeholder="Max ₹"
          aria-label="Maximum price"
        />
        <select name="rating" aria-label="Minimum rating">
          <option value="0">Any rating</option>
          <option value="3">3+ stars</option>
          <option value="4">4+ stars</option>
        </select>
        <label>
          <input type="checkbox" name="veg" value="true" /> Veg
        </label>
        <label>
          <input type="checkbox" name="open" value="true" /> Open now
        </label>
        <button>Search</button>
      </form>
      {error ||
        (!data
          ? "Loading…"
          : !data.length
            ? "No matching restaurants. Try another search."
            : null)}
      <div className="cards">
        {data?.map((r) => (
          <Link className="tile" key={r.id} to={"/restaurants/" + r.id}>
            <Photo
              url={
                r.image ||
                (r.cuisine.toLowerCase() === "italian" ? "/pizza.jpg" : "")
              }
            />
            <small>
              {r.is_open ? "Open" : "Closed"} ·{" "}
              {r.reviews ? r.rating + " ★ (" + r.reviews + ")" : "New"}
            </small>
            <h3>{r.name}</h3>
            {r.cuisine} · {r.city}
            <div>From {money(r.cheapest)}</div>
          </Link>
        ))}
      </div>
      <Pages page={page} go={go} more={data?.length === 12} />
    </>
  );
}
function MenuPage({ user }: { user: Profile | null }) {
  const [q, set] = useState(""),
    [page, go] = useState(0);
  const { data, error } = useData<Menu>(
    useLocation().pathname.slice(1) +
      "?page=" +
      page +
      "&q=" +
      encodeURIComponent(q),
  );
  const r = data?.restaurant;
  return (
    <>
      <Link to="/restaurants">← Restaurants</Link>
      <h2>{r?.name}</h2>
      {r && <Reviews id={r.id} />}
      {r && (
        <p>
          {r.street}, {r.city} · {r.cuisine} · {r.is_open ? "Open" : "Closed"} ·{" "}
          {r.opens.slice(0, 5)}–{r.closes.slice(0, 5)} IST
        </p>
      )}
      <input
        placeholder="Search the menu"
        aria-label="Search the menu"
        value={q}
        onChange={(e) => {
          set(e.target.value);
          go(0);
        }}
      />
      {error ||
        (!data ? "Loading…" : !data.items.length ? "No dishes found." : null)}
      {data?.items.map((d, i) => (
        <div key={d.id}>
          {data.items[i - 1]?.section !== d.section && <h3>{d.section}</h3>}
          <article className="tile">
            <Photo url={d.image} />
            <strong>
              {d.name} · {money(d.price)}
            </strong>
            <div>
              {d.veg ? "Vegetarian" : "Non-vegetarian"} · {d.description}
            </div>
            {user?.role === "CUSTOMER" && r?.is_open && <Add id={d.id} />}
            {!user && <Link to="/login">Sign in to order</Link>}
          </article>
        </div>
      ))}
      <Pages page={page} go={go} more={data?.items.length === 24} />
    </>
  );
}
function RestaurantForm({ r, done }: { r?: Restaurant; done: () => void }) {
  return (
    <details>
      <summary>{r ? "Edit restaurant & hours" : "Create restaurant"}</summary>
      <Action
        form
        run={async (v) => {
          await api(
            "owner/restaurants" + (r ? "/" + r.id : ""),
            { ...v, accepting: !!v.accepting },
            r ? "PUT" : "POST",
          );
          done();
        }}
      >
        {(
          [
            "name",
            "cuisine",
            "street",
            "city",
            "image",
            "opens",
            "closes",
          ] as const
        ).map((k) => (
          <label key={k}>
            {k === "image" ? "Image URL (HTTPS)" : k}
            <input
              required={k !== "image"}
              type={
                k === "opens" || k === "closes"
                  ? "time"
                  : k === "image"
                    ? "url"
                    : "text"
              }
              name={k}
              defaultValue={
                r?.[k] ??
                (k === "opens" ? "09:00" : k === "closes" ? "23:00" : "")
              }
            />
          </label>
        ))}
        <label>
          <input
            type="checkbox"
            name="accepting"
            defaultChecked={r?.accepting ?? true}
          />{" "}
          Accept orders during daily hours (IST)
        </label>
        <button>Save restaurant</button>
      </Action>
    </details>
  );
}
function Manage({ r }: { r: Restaurant }) {
  const url = "owner/restaurants/" + r.id;
  const [page, go] = useState(0);
  const { data, error, refresh } = useData<Menu>(url + "/menu?page=" + page);
  function editor(d?: Dish) {
    return (
      <details>
        <summary>{d ? "Edit dish" : "Add dish"}</summary>
        <Action
          form
          run={async (v) => {
            await api(
              url + "/dishes" + (d ? "/" + d.id : ""),
              { ...v, veg: !!v.veg, available: !!v.available },
              d ? "PUT" : "POST",
            );
            refresh();
          }}
        >
          <label>
            Category
            <select name="category" required defaultValue={d?.category_id}>
              {data?.categories.map((c) => (
                <option key={c.id} value={c.id}>
                  {c.name}
                </option>
              ))}
            </select>
          </label>
          {(["name", "description", "price", "image"] as const).map((k) => (
            <label key={k}>
              {k === "price" ? "Price ₹" : k}
              <input
                name={k}
                required={k === "name" || k === "price"}
                defaultValue={d?.[k]}
                type={k === "price" ? "number" : k === "image" ? "url" : "text"}
                min=".01"
                step=".01"
              />
            </label>
          ))}
          <label>
            <input type="checkbox" name="veg" defaultChecked={d?.veg} />{" "}
            Vegetarian
          </label>
          <label>
            <input
              type="checkbox"
              name="available"
              defaultChecked={d?.available ?? true}
            />{" "}
            Available
          </label>
          <button>Save dish</button>
        </Action>
      </details>
    );
  }
  return (
    <>
      {error}
      <Action
        form
        run={async (v) => {
          await api(url + "/categories", v);
          refresh();
        }}
      >
        <input name="name" required placeholder="New category" />
        <button>Add category</button>
      </Action>
      {!!data?.categories.length && editor()}
      {data?.items.map((d) => (
        <div key={d.id + JSON.stringify(d)} className="tile">
          {d.section} · <b>{d.name}</b> · {money(d.price)} ·{" "}
          {d.available ? "Available" : "Unavailable"}
          {editor(d)}
          <Action
            run={async () => {
              if (confirm("Archive this dish?")) {
                await api(url + "/dishes/" + d.id, undefined, "DELETE");
                refresh();
              }
            }}
          >
            Archive dish
          </Action>
        </div>
      ))}
      <Pages page={page} go={go} more={data?.items.length === 24} />
    </>
  );
}
function Desk({ admin }: { admin: boolean }) {
  const url = (admin ? "admin" : "owner") + "/restaurants";
  const [page, go] = useState(0);
  const { data, error, refresh } = useData<Restaurant[]>(url + "?page=" + page);
  return (
    <>
      <h2>{admin ? "Restaurant approvals" : "Your restaurants"}</h2>
      {!admin && <RestaurantForm done={refresh} />}
      {error ||
        (!data ? "Loading…" : !data.length ? "No restaurants yet." : null)}
      {data?.map((r) => (
        <article key={JSON.stringify(r)} className="tile">
          <small>{r.status.replaceAll("_", " ")}</small>
          <h3>{r.name}</h3>
          {r.street}, {r.city} · {r.cuisine}
          <div>
            {(admin
              ? r.status === "ACTIVE"
                ? ["SUSPENDED"]
                : r.status === "SUSPENDED"
                  ? ["ACTIVE"]
                  : ["ACTIVE", "REJECTED"]
              : ["DRAFT", "REJECTED"].includes(r.status)
                ? ["submit", "archive"]
                : ["archive"]
            ).map((a) => (
              <Action
                key={a}
                run={async () => {
                  if (a === "archive" && !confirm("Archive this restaurant?"))
                    return;
                  await api(url + "/" + r.id + "/" + a, {});
                  refresh();
                }}
              >
                {
                  {
                    ACTIVE: "Approve",
                    SUSPENDED: "Suspend",
                    REJECTED: "Reject",
                    submit: "Submit for approval",
                    archive: "Archive",
                  }[a]
                }
              </Action>
            ))}
          </div>
          {!admin && (
            <>
              <RestaurantForm r={r} done={refresh} />
              <Manage r={r} />
            </>
          )}
        </article>
      ))}
      <Pages page={page} go={go} more={data?.length === 20} />
    </>
  );
}
export function Market({ user }: { user: Profile | null }) {
  const path = useLocation().pathname;
  if (path === "/cart") return <Cart />;
  if (path === "/restaurants") return <Explore />;
  if (path.startsWith("/restaurants/")) return <MenuPage user={user} />;
  return path === "/admin" ? (
    <Operations>
      <Desk admin />
    </Operations>
  ) : (
    <Desk admin={false} />
  );
}
