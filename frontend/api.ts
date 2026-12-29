export type Profile = { name: string; email: string; role: string; id: string };
export type Session = { user: Profile; token: string };
export async function api<T>(
  path: string,
  body?: object,
  method = body ? "POST" : "GET",
  key?: string,
): Promise<T> {
  const token = sessionStorage.getItem("access");
  const res = await fetch("/api/v1/" + path, {
    method,
    headers: {
      "Content-Type": "application/json",
      ...(key ? { "Idempotency-Key": key } : {}),
      ...(token && path !== "auth/login" && path !== "auth/register"
        ? { Authorization: "Bearer " + token }
        : {}),
    },
    body: JSON.stringify(body),
  });
  if (!res.ok) {
    if (
      res.status === 401 &&
      token &&
      sessionStorage.getItem("access") === token
    ) {
      sessionStorage.removeItem("access");
      window.dispatchEvent(new Event("expired"));
    }
    throw new Error(
      (await res.json().catch(() => null))?.detail ||
        "Could not complete your request. Please sign in again.",
    );
  }
  return res.status === 204 ||
    res.headers.get("content-length") === "0" ||
    !res.headers.has("content-type")
    ? (undefined as T)
    : res.json();
}
