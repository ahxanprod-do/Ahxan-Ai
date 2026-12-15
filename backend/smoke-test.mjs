// Automated API endpoint smoke test for AhxanAI Lab backend.
// Usage:
//   BACKEND_URL=https://your-deployed-backend.example.com node backend/smoke-test.mjs

const baseUrl = (process.env.BACKEND_URL || "http://127.0.0.1:10000").replace(/\/+$/, "");

async function check(name, path, options, expectedStatuses) {
  const res = await fetch(`${baseUrl}${path}`, options);
  const body = await res.text();
  const ok = expectedStatuses.includes(res.status);
  console.log(`${ok ? "PASS" : "FAIL"} [${name}] ${options?.method || "GET"} ${path} -> HTTP ${res.status} | ${body}`);
  if (!ok) {
    throw new Error(`Expected ${expectedStatuses.join("/")} for ${path}, got ${res.status}`);
  }
}

await check("Health", "/health", { method: "GET" }, [200]);
await check(
  "Developer Chat Auth Guard",
  "/api/v1/chat/completions",
  {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ model: "gemini-4-hydrogen", messages: [{ role: "user", content: "ping" }] }),
  },
  [401]
);
await check(
  "PayZapi Create Auth Guard",
  "/api/payments/create",
  {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ planId: "pro", provider: "fampay" }),
  },
  [401]
);
await check("PayZapi Check Auth Guard", "/api/payments/check?order_id=test", { method: "GET" }, [401]);
await check("Admin Reset Auth Guard", "/api/admin/monthly-reset", { method: "POST" }, [401]);
await check(
  "In-App AI Generate Auth Guard",
  "/api/app/generate",
  {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ model: "gemini-4-hydrogen", prompt: "ping" }),
  },
  [401]
);
await check(
  "In-App AI Image Auth Guard",
  "/api/app/image",
  {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ prompt: "ping" }),
  },
  [401]
);

console.log(`All backend smoke checks passed against ${baseUrl}`);
