import assert from "node:assert/strict";
import test from "node:test";
import express from "express";
import leadRoutes from "../src/routes/leadRoutes.js";

const testSecret = "route-test-only-secret-with-at-least-32-characters";

const close = server => new Promise((resolve, reject) => {
  server.close(error => error ? reject(error) : resolve());
});

test("all lead mutation routes return 401 without a bearer token", async () => {
  const originalSecret = process.env.JWT_SECRET;
  process.env.JWT_SECRET = testSecret;
  const app = express();
  app.use(express.json());
  app.use("/api/leads", leadRoutes);
  const server = app.listen(0, "127.0.0.1");

  try {
    const address = await new Promise(resolve => server.once("listening", () => resolve(server.address())));
    const mutations = [
      { method: "POST", path: "/api/leads", body: {} },
      { method: "POST", path: "/api/leads/507f1f77bcf86cd799439011/notes", body: { text: "A note" } },
      { method: "PATCH", path: "/api/leads/507f1f77bcf86cd799439011", body: { status: "Qualified" } },
      { method: "DELETE", path: "/api/leads/507f1f77bcf86cd799439011" }
    ];

    for (const { method, path, body } of mutations) {
      const response = await fetch(`http://127.0.0.1:${address.port}${path}`, {
        method,
        headers: { "Content-Type": "application/json" },
        ...(body ? { body: JSON.stringify(body) } : {})
      });
      const result = await response.json();
      assert.equal(response.status, 401, `${method} ${path} should require authentication`);
      assert.equal(result.code, "UNAUTHORIZED");
    }
  } finally {
    await close(server);
    if (originalSecret === undefined) delete process.env.JWT_SECRET;
    else process.env.JWT_SECRET = originalSecret;
  }
});
