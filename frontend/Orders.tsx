import { useLocation, Link } from "react-router-dom";
import { money, Action, useData } from "./Market";
import { api, type Profile } from "./api";
type Order = {
  id: string;
  restaurant_name: string;
  status: string;
  created: string;
  destination: string;
  payment: string;
  total: number;
  subtotal: number;
  discount: number;
  fee: number;
  items: { name: string; qty: number; price: number }[];
  history: { occurred: string; state: string; reason: string }[];
};
export function Orders({ user }: { user: Profile }) {
  const { data, error, refresh } = useData<Order[]>("work", 7000);
  const id = useLocation().pathname.split("/")[2];
  const list = data?.filter((o) => !id || o.id === id);
  return (
    <>
      {id && <Link to="/orders">← All orders</Link>}
      <h2>{id ? "Order details" : "Orders"}</h2>
      {error ||
        (!list
          ? "Loading orders…"
          : !list.length
            ? "No orders here yet."
            : null)}
      {list?.map((o) => (
        <article className="tile" key={o.id}>
          <small>
            {new Date(o.created).toLocaleString()} · {o.id.slice(0, 8)}
          </small>
          <h3>
            <Link to={"/orders/" + o.id}>{o.restaurant_name}</Link> ·{" "}
            {money(o.total)}
          </h3>
          <b>{o.status.replaceAll("_", " ")}</b> · Payment {o.payment}
          <details open={!!id}>
            <summary>Items & timeline</summary>
            {o.items.map((i, n) => (
              <div key={n}>
                {i.qty} × {i.name} · {money(i.price)} each
              </div>
            ))}
            <p>
              Food {money(o.subtotal)} · Delivery {money(o.fee)} · Savings{" "}
              {money(o.discount)}
            </p>
            <p>{o.destination}</p>
            <ol>
              {o.history.map((h, n) => (
                <li key={n}>
                  {new Date(h.occurred).toLocaleTimeString()} ·{" "}
                  {h.state.replaceAll("_", " ")} {h.reason}
                </li>
              ))}
            </ol>
          </details>
          {user.role === "CUSTOMER" && o.payment === "PENDING" && (
            <>
              <p>Simulated payment · No money will be charged.</p>
              {["SUCCEEDED", "FAILED"].map((result) => (
                <Action
                  key={result}
                  run={async () => {
                    await api("work/" + o.id + "/demo/" + result, {});
                    refresh();
                  }}
                >
                  {result === "SUCCEEDED"
                    ? "Simulate success"
                    : "Simulate failure"}
                </Action>
              ))}
            </>
          )}
        </article>
      ))}
    </>
  );
}
