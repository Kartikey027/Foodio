import { useEffect, useState, type FormEvent } from "react";
import { Link } from "react-router-dom";
import { api } from "./api";
type Address = {
  id: string;
  label: string;
  street: string;
  city: string;
  postalCode: string;
};
const path = "users/me/addresses";
export default function Addresses() {
  const [items, setItems] = useState<Address[]>([]);
  const [draft, setDraft] = useState<Partial<Address> | null>(null);
  const [busy, setBusy] = useState(true);
  const [error, setError] = useState("");
  useEffect(() => {
    api<Address[]>(path)
      .then(setItems)
      .catch((e) => setError(e.message))
      .finally(() => setBusy(false));
  }, []);
  async function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const data = Object.fromEntries(new FormData(event.currentTarget));
    setBusy(true);
    setError("");
    try {
      const saved = await api<Address>(
        draft?.id ? path + "/" + draft.id : path,
        data,
        draft?.id ? "PATCH" : "POST",
      );
      setItems((old) =>
        [...old.filter((a) => a.id !== saved.id), saved].sort((a, b) =>
          a.label.localeCompare(b.label),
        ),
      );
      setDraft(null);
    } catch (e) {
      setError((e as Error).message);
    } finally {
      setBusy(false);
    }
  }
  async function remove(item: Address) {
    if (!window.confirm("Delete " + item.label + "?")) return;
    setBusy(true);
    setError("");
    try {
      await api<void>(path + "/" + item.id, undefined, "DELETE");
      setItems((old) => old.filter((a) => a.id !== item.id));
    } catch (e) {
      setError((e as Error).message);
    } finally {
      setBusy(false);
    }
  }
  return (
    <>
      <Link to="/profile">← Profile</Link>
      <h2 className="my-6">Delivery addresses</h2>
      {draft ? (
        <form onSubmit={save}>
          <fieldset disabled={busy}>
            <label>
              Label
              <input
                required
                name="label"
                maxLength={40}
                defaultValue={draft.label}
                placeholder="Home or work"
              />
            </label>
            <label>
              Street address
              <input
                required
                name="street"
                maxLength={200}
                defaultValue={draft.street}
              />
            </label>
            <label>
              City
              <input
                required
                name="city"
                maxLength={80}
                defaultValue={draft.city}
              />
            </label>
            <label>
              Postal code
              <input
                required
                name="postalCode"
                maxLength={12}
                defaultValue={draft.postalCode}
              />
            </label>
            <button className="cta">Save address</button>{" "}
            <button
              className="ml-3 cursor-pointer"
              type="button"
              onClick={() => {
                setDraft(null);
                setError("");
              }}
            >
              Cancel
            </button>
          </fieldset>
        </form>
      ) : (
        <>
          {!items.length && !busy && !error && <p>No saved addresses yet.</p>}
          {items.map((a) => (
            <article key={a.id} className="rounded-xl bg-white p-5 mb-4">
              <strong>{a.label}</strong>
              <div>
                {a.street}, {a.city} {a.postalCode}
              </div>
              <div className="flex gap-5 mt-3 font-bold text-red-800">
                <button
                  className="cursor-pointer"
                  disabled={busy}
                  onClick={() => setDraft(a)}
                >
                  Edit
                </button>
                <button
                  className="cursor-pointer"
                  disabled={busy}
                  onClick={() => remove(a)}
                >
                  Delete
                </button>
              </div>
            </article>
          ))}
          <button disabled={busy} className="cta" onClick={() => setDraft({})}>
            Add address
          </button>
        </>
      )}
      {busy && <p role="status">Please wait…</p>}
      {error && <p role="alert">{error}</p>}
    </>
  );
}
