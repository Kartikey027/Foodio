import { useState } from "react";
import { Action, useData } from "./Market";
import { api } from "./api";
import { Link } from "react-router-dom";

type Row = {
  id: string;
  name: string;
  email: string;
  role: string;
  enabled: boolean;
  visible: boolean;
  code: string;
  percent_off: number;
  ends: string;
  order_id: string;
  stars: number;
  comment_text: string;
  category_id: string;
  category: string;
  cuisine: string;
  occurred: string;
  action: string;
  reason: string;
  target: string;
  actor: string;
  n: number;
  status: string;
};
const tabs = [
  "Restaurants",
  "Users",
  "Categories",
  "Coupons",
  "Reviews",
  "Audit",
  "Summary",
];
export function Operations({ children }: { children: React.ReactNode }) {
  const [tab, select] = useState(tabs[0]),
    [page, go] = useState(0),
    [q, search] = useState("");
  const metrics = useData<{
    requests: number;
    meanMs: number;
    errors: number;
    placed: number;
    stepSeconds: number;
  }>(tab === "Summary" ? "admin/diagnostics" : "");
  const endpoint = "admin/" + tab.toLowerCase();
  const { data, error, refresh } = useData<Row[]>(
    tab === tabs[0]
      ? ""
      : endpoint + "?page=" + page + "&q=" + encodeURIComponent(q),
  );
  function decision(id: string, current: boolean, on: string, off: string) {
    return (
      <details>
        <summary>{current ? off : on}</summary>
        <Action
          form
          run={async (v) => {
            await api(endpoint + "/" + id, {
              reason: v.reason,
              enabled: !current,
            });
            refresh();
          }}
        >
          <input
            name="reason"
            aria-label="Reason"
            placeholder="Reason for the audit log"
            required
            maxLength={200}
          />
          <button>Confirm {current ? off : on}</button>
        </Action>
      </details>
    );
  }
  function rename(r: Row, category = false) {
    return (
      <details>
        <summary>
          {category ? "Category" : "Cuisine"} ·{" "}
          {category ? r.category : r.cuisine}
        </summary>
        <Action
          form
          run={async (v) => {
            await api(
              endpoint +
                "/" +
                r.id +
                (category ? "?category=" + r.category_id : ""),
              v,
              "PUT",
            );
            refresh();
          }}
        >
          <input name="name" aria-label="New label" required maxLength={60} />
          <button>Rename</button>
        </Action>
      </details>
    );
  }
  function content(r: Row) {
    switch (tab) {
      case "Users":
        return (
          <>
            <small>
              {r.role} · {r.enabled ? "Active" : "Disabled"}
            </small>
            <h3>{r.name}</h3>
            {r.email}
            {decision(r.id, r.enabled, "Enable", "Disable")}
          </>
        );
      case "Coupons":
        return (
          <>
            <b>{r.code}</b> · {r.percent_off}% through {r.ends}
            {decision(r.code, r.enabled, "Activate", "Deactivate")}
          </>
        );
      case "Categories":
        return (
          <>
            <b>{r.name}</b>
            {rename(r)}
            {r.category_id && rename(r, true)}
          </>
        );
      case "Reviews":
        return (
          <>
            <Link to={"/orders/" + r.order_id}>{r.name}</Link> · {r.stars} ★
            <p>{r.comment_text}</p>
            {decision(r.order_id, r.visible, "Restore", "Hide")}
          </>
        );
      case "Audit":
        return (
          <>
            <small>{new Date(r.occurred).toLocaleString()}</small>
            <h3>{r.action}</h3>
            {r.reason}
            <div>
              {r.name} · {r.actor}
            </div>
            {r.target && <div>Target · {r.target}</div>}
          </>
        );
      case "Summary":
        return (
          <>
            <small>{r.status.replaceAll("_", " ")}</small>
            <h2>{r.n}</h2>
          </>
        );
    }
  }
  return (
    <>
      <h2>Operations</h2>
      <nav className="tabs">
        {tabs.map((t) => (
          <button
            key={t}
            aria-pressed={tab === t}
            onClick={() => {
              select(t);
              go(0);
              search("");
            }}
          >
            {t}
          </button>
        ))}
        <Link to="/orders">Find an order →</Link>
      </nav>
      {tab === "Summary" && metrics.data && (
        <>
          <h3>Service health</h3>
          <p>
            Since restart · {metrics.data.requests} requests ·{" "}
            {metrics.data.meanMs} ms average · {metrics.data.errors} client or
            server errors
          </p>
          <h3>Order activity</h3>
          <p>
            {metrics.data.placed} paid ·{" "}
            {Math.round(
              (100 * (data?.find((r) => r.status === "CANCELLED")?.n || 0)) /
                Math.max(1, metrics.data.placed),
            )}
            % cancelled · {metrics.data.stepSeconds}s average between recent
            status changes
          </p>
        </>
      )}
      {tab === tabs[0] ? (
        children
      ) : (
        <div key={tab}>
          {tab === "Users" && (
            <input
              placeholder="Search by name or email"
              aria-label="Find user"
              onChange={(e) => {
                go(0);
                search(e.target.value);
              }}
            />
          )}
          {tab === "Coupons" && (
            <details>
              <summary>Create coupon</summary>
              <Action
                form
                run={async (v) => {
                  await api(endpoint, { ...v, code: v.code.toUpperCase() });
                  go(0);
                  refresh();
                }}
              >
                <label>
                  Code
                  <input name="code" required pattern="[a-zA-Z0-9_\-]{2,32}" />
                </label>
                {Object.entries({
                  percent: "Percent off",
                  minimum: "Minimum spend ₹",
                  cap: "Maximum discount ₹",
                  totalLimit: "Total redemptions",
                  userLimit: "Uses per customer",
                  starts: "Starts",
                  ends: "Ends",
                }).map(([key, title]) => (
                  <label key={key}>
                    {title}
                    <input
                      name={key}
                      required
                      type={
                        ["starts", "ends"].includes(key) ? "date" : "number"
                      }
                      min={key === "minimum" ? 0 : 1}
                      max={key === "percent" ? 100 : undefined}
                    />
                  </label>
                ))}
                <button>Save coupon</button>
              </Action>
            </details>
          )}
          {error ||
            (!data ? "Loading…" : !data.length ? "No records found." : null)}
          <div className={tab === "Audit" ? "" : "cards"}>
            {data?.map((r, i) => (
              <article className="tile" key={JSON.stringify(r) + i}>
                {content(r)}
              </article>
            ))}
          </div>
          {page > 0 && <button onClick={() => go(page - 1)}>Previous</button>}
          {data?.length === 20 && (
            <button onClick={() => go(page + 1)}>Next</button>
          )}
        </div>
      )}
    </>
  );
}
export function Reviews({ id }: { id: string }) {
  const [page, go] = useState(0);
  const { data, error } = useData<Row[]>(
    "restaurants/" + id + "/reviews?page=" + page,
  );
  return (
    <details>
      <summary>Verified customer reviews</summary>
      {error || (!data ? "Loading…" : !data.length ? "No reviews yet." : null)}
      {data?.map((r, i) => (
        <article className="tile" key={i}>
          {"★".repeat(r.stars)} · {r.comment_text}
        </article>
      ))}
      {page > 0 && <button onClick={() => go(page - 1)}>Previous</button>}
      {data?.length === 20 && (
        <button onClick={() => go(page + 1)}>Next</button>
      )}
    </details>
  );
}
