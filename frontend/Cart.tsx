import { useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import { Action, money, useData } from "./Market";
import { api } from "./api";
type Line = {
  id: string;
  name: string;
  restaurant_name: string;
  price: number;
  qty: number;
  available: boolean;
};
type Quote = {
  items: Line[];
  city: string;
  fee: number;
  discount: number;
  total: number;
  subtotal: number;
  coupon?: string;
};
export function Add({ id }: { id: string }) {
  const navigate = useNavigate();
  return (
    <Action
      run={async () => {
        const current = await api<Quote>("cart");
        const quantity = (current.items.find((i) => i.id === id)?.qty || 0) + 1;
        try {
          await api("cart", { dish: id, quantity }, "PUT");
        } catch (e) {
          if (!(e as Error).message.includes("Switch restaurants")) throw e;
          if (!confirm((e as Error).message)) return;
          await api("cart", { dish: id, quantity, replace: true }, "PUT");
        }
        navigate("/cart");
      }}
    >
      Add to cart
    </Action>
  );
}
export function Cart() {
  const { data, error, refresh } = useData<Quote>("cart");
  const addresses =
    useData<{ id: string; label: string; street: string; city: string }[]>(
      "users/me/addresses",
    );
  const [review, setReview] = useState<{
    quote: Quote;
    address: string;
    key: string;
  }>();
  const navigate = useNavigate();
  if (!data) return <p>{error || "Loading cart…"}</p>;
  if (!data.items.length)
    return (
      <>
        <h2>Your cart is empty</h2>
        <Link to="/restaurants">Find a restaurant</Link>
      </>
    );
  const bill = review?.quote || data;
  async function update(id: string, qty: number) {
    setReview(undefined);
    if (qty) await api("cart", { dish: id, quantity: qty }, "PUT");
    else await api("cart/" + id, undefined, "DELETE");
    refresh();
  }
  return (
    <>
      <h2>{data.items[0].restaurant_name}</h2>
      <p>Delivery within {bill.city}</p>
      {bill.items.map((i) => (
        <div className="tile" key={i.id}>
          <b>{i.name}</b> · {money(i.price)} {!i.available && "Unavailable"}
          <div>
            <Action run={() => update(i.id, i.qty - 1)}>−</Action>
            {i.qty} <Action run={() => update(i.id, i.qty + 1)}>+</Action>
            <Action run={() => update(i.id, 0)}>Remove</Action>
          </div>
        </div>
      ))}
      <Action
        run={async () => {
          await api("cart", undefined, "DELETE");
          setReview(undefined);
          refresh();
        }}
      >
        Clear cart
      </Action>
      <Link to="/addresses">Manage addresses</Link>
      {addresses.error && <p role="alert">{addresses.error}</p>}
      {review ? (
        <p>
          Deliver to{" "}
          {addresses.data?.find((a) => a.id === review.address)?.street}{" "}
          <button onClick={() => setReview(undefined)}>Change</button>
        </p>
      ) : (
        <Action
          form
          run={async (v) => {
            const quote = await api<Quote>("checkout", v);
            setReview({ quote, address: v.address, key: crypto.randomUUID() });
          }}
        >
          <label>
            Delivery address
            <select name="address" required>
              <option value="">Choose an address</option>
              {addresses.data?.map((a) => (
                <option key={a.id} value={a.id}>
                  {a.label} · {a.street}, {a.city}
                </option>
              ))}
            </select>
          </label>
          <input
            name="coupon"
            placeholder="Optional coupon · WELCOME"
            aria-label="Coupon"
          />
          <button>Review order</button>
        </Action>
      )}
      <div className="tile">
        Subtotal {money(bill.subtotal)} · Delivery {money(bill.fee)} · Discount{" "}
        {bill.coupon} −{money(bill.discount)}
        <h3>Total {money(bill.total)}</h3>
      </div>
      {review && (
        <Action
          run={async () => {
            const order = await api<{ id: string }>(
              "orders",
              {
                address: review.address,
                coupon: bill.coupon,
                expected: bill.total,
              },
              "POST",
              review.key,
            );
            navigate("/orders/" + order.id);
          }}
        >
          Place order
        </Action>
      )}
    </>
  );
}
