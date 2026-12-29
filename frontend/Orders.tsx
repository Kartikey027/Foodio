import { useState } from "react";
import { useLocation, Link } from "react-router-dom";
import { money, Action, useData } from "./Market";
import { api, type Profile } from "./api";
type Order = {
  stars?: number;
  id: string;
  restaurant_name: string;
  status: string;
  created: string;
  destination?: string;
  pickup: string;
  city: string;
  payment: string;
  total: number;
  subtotal: number;
  discount: number;
  fee: number;
  items: { name: string; qty: number; price: number }[];
  history: { occurred: string; state: string; reason: string }[];
};
export function Orders({ user }: { user: Profile }) {
  const id = useLocation().pathname.split("/")[2];
  const drivers = useData<{ id: string; name: string }[]>(
    user.role === "ADMIN" ? "work/drivers" : "",
    7000,
  );
  const [group, setGroup] = useState("All");
  const groups: Record<string, string[]> = {
    Incoming: ["PLACED"],
    Kitchen: ["RESTAURANT_ACCEPTED", "PREPARING"],
    Delivery: ["READY_FOR_PICKUP", "ASSIGNED", "DRIVER_ACCEPTED", "PICKED_UP"],
    History: ["CANCELLED", "DELIVERED", "PAYMENT_FAILED"],
  };
  const [page, go] = useState(0),
    [query, search] = useState("");
  const url = id
    ? "work?search=" + encodeURIComponent(id)
    : "work?page=" +
      page +
      "&group=" +
      group +
      "&search=" +
      encodeURIComponent(query);
  const { data, error, refresh } = useData<Order[]>(url, 7000);
  const list = id ? data?.filter((o) => o.id === id) : data;
  const today = useData<{ orders: number; revenue: number }>(
    user.role === "RESTAURANT_OWNER" ? "work/daily" : "",
    7000,
  );
  function controls(o: Order) {
    const send = async (action: string, body: object = {}) => {
      await api("work/" + o.id + "/" + action, body);
      refresh();
      drivers.refresh();
    };
    const button = (action: string, label: string) => (
      <Action key={action} run={() => send(action)}>
        {label}
      </Action>
    );
    const reject = (action: string, label: string) => (
      <Action form run={(v) => send(action, v)}>
        <label>
          {label} reason
          <input name="reason" required maxLength={180} />
        </label>
        <button>{label}</button>
      </Action>
    );
    switch (user.role) {
      case "CUSTOMER":
        if (o.status === "DELIVERED")
          return o.stars ? (
            <p>Reviewed · {o.stars} ★</p>
          ) : (
            <details>
              <summary>Review this restaurant</summary>
              <Action
                form
                run={async (v) => {
                  await api("reviews/" + o.id, {
                    stars: Number(v.stars),
                    comment: v.comment,
                  });
                  refresh();
                }}
              >
                <label>
                  Rating
                  <select name="stars">
                    {[5, 4, 3, 2, 1].map((n) => (
                      <option value={n} key={n}>
                        {n} ★
                      </option>
                    ))}
                  </select>
                </label>
                <label>
                  Your review
                  <input name="comment" maxLength={500} required />
                </label>
                <button>Submit review</button>
              </Action>
            </details>
          );
        return o.status === "PLACED" && button("CANCEL", "Cancel order");
      case "ADMIN":
        if (o.payment === "REFUND_PENDING")
          return button("REFUND", "Simulate refund");
        if (
          ["READY_FOR_PICKUP", "ASSIGNED", "DRIVER_ACCEPTED"].includes(o.status)
        )
          return drivers.data?.length ? (
            <Action form run={(v) => send("ASSIGN", v)}>
              <label>
                Available partner
                <select name="driver" required>
                  {drivers.data.map((d) => (
                    <option key={d.id} value={d.id}>
                      {d.name} · {d.id.slice(0, 6)}
                    </option>
                  ))}
                </select>
              </label>
              <button>
                {o.status === "READY_FOR_PICKUP"
                  ? "Assign partner"
                  : "Reassign partner"}
              </button>
            </Action>
          ) : (
            <p>{drivers.error || "No available delivery partners"}</p>
          );
        break;
      case "RESTAURANT_OWNER":
        if (o.status === "PLACED")
          return (
            <>
              {button("ACCEPT", "Accept order")}
              {reject("REJECT", "Reject order")}
            </>
          );
        if (o.status === "RESTAURANT_ACCEPTED")
          return button("PREPARE", "Start preparing");
        if (o.status === "PREPARING")
          return button("READY", "Ready for pickup");
        break;
      case "DELIVERY_PARTNER":
        if (o.status === "ASSIGNED")
          return (
            <>
              {button("TAKE", "Accept delivery")}
              {reject("DECLINE", "Decline delivery")}
            </>
          );
        if (o.status === "DRIVER_ACCEPTED")
          return button("PICKUP", "Confirm pickup");
        if (o.status === "PICKED_UP")
          return button("DELIVER", "Mark delivered");
    }
  }
  return (
    <>
      {id && <Link to="/orders">← All orders</Link>}
      <h2>{id ? "Order details" : "Orders"}</h2>
      {user.role === "RESTAURANT_OWNER" && !id && (
        <p>
          Today (IST) · {today.data?.orders ?? 0} orders ·{" "}
          {money(today.data?.revenue ?? 0)} delivered food revenue
        </p>
      )}
      {!id && (
        <div className="filters">
          <label>
            Show{" "}
            <select
              value={group}
              onChange={(e) => {
                setGroup(e.target.value);
                go(0);
              }}
            >
              {["All", ...Object.keys(groups)].map((g) => (
                <option key={g}>{g}</option>
              ))}
            </select>
          </label>
          <input
            placeholder="Order ID or restaurant"
            aria-label="Find order"
            value={query}
            onChange={(e) => {
              search(e.target.value);
              go(0);
            }}
          />
          <small>Updates every 7 seconds</small>
        </div>
      )}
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
            <p>
              Pickup · {o.pickup}, {o.city}
            </p>
            {o.destination && <p>Deliver to · {o.destination}</p>}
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
          <div key={o.status}>{controls(o)}</div>
        </article>
      ))}
      {!id && page > 0 && (
        <button onClick={() => go(page - 1)}>Previous</button>
      )}
      {!id && data?.length === 20 && (
        <button onClick={() => go(page + 1)}>Next</button>
      )}
    </>
  );
}
