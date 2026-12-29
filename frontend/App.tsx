import { Orders } from "./Orders";
import { Market } from "./Market";
import Addresses from "./Addresses";
import { useEffect, useState, type FormEvent } from "react";
import { Link, Navigate, useLocation, useNavigate } from "react-router-dom";
import { ArrowRight, UtensilsCrossed } from "lucide-react";
import { api, type Session, type Profile } from "./api";

export default function App() {
  const { pathname: path } = useLocation();
  const navigate = useNavigate();
  const [user, setUser] = useState<Profile | null>(null);
  const [busy, setBusy] = useState(!!sessionStorage.getItem("access"));
  const [error, setError] = useState("");
  useEffect(() => {
    if (sessionStorage.getItem("access"))
      api<Profile>("users/me")
        .then(setUser)
        .catch((e) => setError(e.message))
        .finally(() => setBusy(false));
  }, []);
  useEffect(() => setError(""), [path]);
  useEffect(() => {
    function expire() {
      setUser(null);
      navigate("/login?expired=1");
    }
    window.addEventListener("expired", expire);
    return () => window.removeEventListener("expired", expire);
  }, [navigate]);
  const signup = path === "/register";
  const title = signup ? "Create account" : "Sign in";
  async function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    setBusy(true);
    setError("");
    try {
      const session = await api<Session>(
        "auth" + path,
        Object.fromEntries(new FormData(e.currentTarget)),
      );
      sessionStorage.setItem("access", session.token);
      setUser(session.user);
      navigate("/profile");
    } catch (e) {
      setError((e as Error).message);
    } finally {
      setBusy(false);
    }
  }
  async function logout() {
    setBusy(true);
    try {
      await api("auth/logout", {});
    } catch {
      setError("Signed out locally. Server logout could not be confirmed.");
    }
    sessionStorage.removeItem("access");
    setUser(null);
    setBusy(false);
    navigate("/");
  }
  const destinations: Record<string, [string, string]> = {
    CUSTOMER: ["/addresses", "Delivery addresses"],
    RESTAURANT_OWNER: ["/owner", "Restaurant account"],
    DELIVERY_PARTNER: ["/delivery", "Delivery partner account"],
    ADMIN: ["/admin", "Administrator account"],
  };
  const destination = user && destinations[user.role];
  const market =
    (!!user && (path === "/orders" || path.startsWith("/orders/"))) ||
    (user?.role === "CUSTOMER" && path === "/cart") ||
    path === "/restaurants" ||
    path.startsWith("/restaurants/") ||
    (destination?.[0] === path && ["/owner", "/admin"].includes(path));
  function panel() {
    if (busy) return <p role="status">One moment…</p>;
    if (user && (path === "/orders" || path.startsWith("/orders/")))
      return <Orders user={user} />;
    if (path === "/delivery" && user?.role === "DELIVERY_PARTNER")
      return <Navigate to="/orders" replace />;
    if (!user && (path === "/cart" || path.startsWith("/orders")))
      return <Navigate to="/login" replace />;
    if (market) return <Market user={user} />;
    if (path === "/")
      return (
        <>
          <h1>
            Good food.
            <br />
            <em>Closer to you.</em>
          </h1>
          <p>
            {user
              ? "Welcome back, " + user.name + "."
              : "Create your account or sign in to Foodio."}
          </p>
          <Link className="cta" to={user ? "/profile" : "/register"}>
            {user ? "My profile" : "Get started"}
            <ArrowRight />
          </Link>
        </>
      );
    if (Object.values(destinations).some(([url]) => url === path)) {
      if (!user) return <Navigate to="/login" replace />;
      if (destination?.[0] !== path)
        return (
          <>
            <h2>Access restricted</h2>
            <Link to="/profile">Back to profile</Link>
          </>
        );
      if (path === "/addresses") return <Addresses />;
      return (
        <>
          <small>{user.role}</small>
          <h2>{destination[1]}</h2>
          <p>
            {user.name} · {user.email}
          </p>
          <Link to="/profile">Back to profile</Link>
        </>
      );
    }
    if (path === "/profile")
      return user ? (
        <>
          <small>{user.role}</small>
          <h1>{user.name}</h1>
          <p>{user.email}</p>
          <details className="mb-5">
            <summary className="cursor-pointer">Edit display name</summary>
            <form
              onSubmit={async (e) => {
                e.preventDefault();
                try {
                  const session = await api<Session>(
                    "users/me",
                    Object.fromEntries(new FormData(e.currentTarget)),
                    "PATCH",
                  );
                  sessionStorage.setItem("access", session.token);
                  setUser(session.user);
                  setError("");
                } catch (err) {
                  setError((err as Error).message);
                }
              }}
            >
              <label>
                Name
                <input
                  required
                  name="name"
                  defaultValue={user.name}
                  maxLength={100}
                />
              </label>
              <button className="cta">Save name</button>
            </form>
          </details>
          {destination && (
            <div className="mb-6">
              <Link to={destination[0]}>{destination[1]} →</Link>
            </div>
          )}
          <button className="cta" onClick={logout}>
            Sign out
          </button>
        </>
      ) : (
        <Navigate to="/login" replace />
      );
    if (signup || path === "/login")
      return user ? (
        <Navigate to="/profile" replace />
      ) : (
        <form key={path} onSubmit={submit}>
          {location.search === "?expired=1" && (
            <p>Session expired. Sign in to continue.</p>
          )}
          <h2>{signup ? "Join Foodio" : "Welcome back"}</h2>
          {signup && (
            <label>
              Full name
              <input name="name" autoComplete="name" maxLength={100} required />
            </label>
          )}
          <label>
            Email
            <input type="email" name="email" autoComplete="email" required />
          </label>
          <label>
            Password
            <input
              name="password"
              type="password"
              autoComplete={signup ? "new-password" : "current-password"}
              minLength={8}
              placeholder="At least 8 characters"
              required
            />
          </label>
          <button className="cta">
            {title}
            <ArrowRight />
          </button>
          <p>
            {signup ? "Already a member?" : "New here?"}{" "}
            <Link to={signup ? "/login" : "/register"}>
              {signup ? "Sign in" : "Create account"}
            </Link>
          </p>
        </form>
      );
    return (
      <>
        <h2>
          {/^\/(owner|admin|delivery)(\/|$)/.test(path)
            ? "Access restricted"
            : "Page not found"}
        </h2>
        <Link to="/">Back home</Link>
      </>
    );
  }
  return (
    <>
      <header className="flex items-center justify-between">
        <Link className="logo" to="/">
          <UtensilsCrossed size={30} />
          Foodio
        </Link>
        <Link to="/restaurants">Explore</Link>
        {destination && user?.role !== "CUSTOMER" && (
          <Link to={destination[0]}>{destination[1]}</Link>
        )}
        {user && <Link to="/orders">Orders</Link>}
        {user?.role === "CUSTOMER" && <Link to="/cart">Cart</Link>}
        <Link
          to={user ? "/profile" : path === "/login" ? "/register" : "/login"}
        >
          {user ? "Profile" : path === "/login" ? "Create account" : "Sign in"}
        </Link>
      </header>
      <main className={market ? "market" : "grid md:grid-cols-2"}>
        <section>
          {panel()}
          {error && <p role="alert">{error}</p>}
        </section>
        {!market && (
          <aside>
            <img src="/pizza.jpg" alt="Fresh margherita pizza with basil" />
          </aside>
        )}
      </main>
      <footer>Foodio · Food delivery</footer>
    </>
  );
}
