import { useState } from "react";
import { useLocation, Link } from "react-router-dom";
import { money, Action, useData } from "./Market";
import { api, type Profile } from "./api";
type Order = {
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
  const { data, error, refresh } = useData<Order[]>("work", 7000);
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
  const list = data?.filter((o) =>
    id ? o.id === id : group === "All" || groups[group].includes(o.status),
  );
  const day = (date: Date) =>
    date.toLocaleDateString("en-IN", { timeZone: "Asia/Kolkata" });
  const today =
    data?.filter((o) => day(new Date(o.created)) === day(new Date())) ?? [];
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
        return o.status === "PLACED" && button("CANCEL", "Cancel order");
      case "ADMIN":
        if (o.payment === "REFUND_PENDING")
          return button("REFUND", "Simulate refund");
        if (o.status === "READY_FOR_PICKUP")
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
              <button>Assign partner</button>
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
          Today (IST) · {today.length} orders ·{" "}
          {money(
            today
              .filter((o) => o.status === "DELIVERED")
              .reduce((sum, o) => sum + o.subtotal - o.discount, 0),
          )}{" "}
          delivered food revenue
        </p>
      )}
      {!id && (
        <div className="filters">
          <label>
            Show{" "}
            <select value={group} onChange={(e) => setGroup(e.target.value)}>
              {["All", ...Object.keys(groups)].map((g) => (
                <option key={g}>{g}</option>
              ))}
            </select>
          </label>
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
    </>
  );
}
