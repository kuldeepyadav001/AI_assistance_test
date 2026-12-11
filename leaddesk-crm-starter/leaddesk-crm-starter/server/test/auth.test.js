import assert from "node:assert/strict";
import test from "node:test";
import bcrypt from "bcryptjs";
import jwt from "jsonwebtoken";
import { login } from "../src/controllers/authController.js";
import { requireAuth } from "../src/middleware/authMiddleware.js";
import User from "../src/models/User.js";

const testSecret = "unit-test-only-secret-with-at-least-32-characters";
const userId = "507f1f77bcf86cd799439011";

const createResponse = () => ({
  statusCode: 200,
  body: undefined,
  status(code) {
    this.statusCode = code;
    return this;
  },
  json(body) {
    this.body = body;
    return this;
  }
});

const invokeLogin = async body => {
  const response = createResponse();
  let forwardedError;
  await login({ body }, response, error => { forwardedError = error; });
  if (forwardedError) throw forwardedError;
  return response;
};

test("login normalizes email, verifies a bcrypt hash, and returns a signed bearer token", async () => {
  const originalSecret = process.env.JWT_SECRET;
  const originalFindOne = User.findOne;
  const password = "a-unique-local-password";
  const passwordHash = await bcrypt.hash(password, 4);
  const user = { _id: { toString: () => userId }, email: "manager@example.com", passwordHash };
  let query;
  let selectProjection;
  process.env.JWT_SECRET = testSecret;
  User.findOne = filter => {
    query = filter;
    return { select: async projection => { selectProjection = projection; return user; } };
  };

  try {
    const response = await invokeLogin({ email: "  MANAGER@Example.com ", password });
    assert.equal(response.statusCode, 200);
    assert.deepEqual(query, { email: "manager@example.com" });
    assert.equal(selectProjection, "+passwordHash");
    assert.equal(response.body.tokenType, "Bearer");
    assert.equal(response.body.expiresIn, 3600);
    assert.deepEqual(response.body.user, { id: userId, email: user.email });
    assert.equal(Object.hasOwn(response.body.user, "passwordHash"), false);
    const payload = jwt.verify(response.body.token, testSecret, { algorithms: ["HS256"] });
    assert.equal(payload.sub, userId);
    assert.equal(payload.email, user.email);
  } finally {
    User.findOne = originalFindOne;
    if (originalSecret === undefined) delete process.env.JWT_SECRET;
    else process.env.JWT_SECRET = originalSecret;
  }
});

test("login rejects missing users or bad passwords with the same 401 response", async () => {
  const originalSecret = process.env.JWT_SECRET;
  const originalFindOne = User.findOne;
  process.env.JWT_SECRET = testSecret;
  User.findOne = () => ({ select: async () => null });

  try {
    const response = await invokeLogin({ email: "manager@example.com", password: "wrong-password" });
    assert.equal(response.statusCode, 401);
    assert.equal(response.body.code, "INVALID_CREDENTIALS");
    assert.equal(response.body.message, "Email or password is incorrect.");
  } finally {
    User.findOne = originalFindOne;
    if (originalSecret === undefined) delete process.env.JWT_SECRET;
    else process.env.JWT_SECRET = originalSecret;
  }
});

test("login rejects malformed credentials before database access", async () => {
  const originalFindOne = User.findOne;
  let databaseCalled = false;
  User.findOne = () => { databaseCalled = true; throw new Error("Database should not be queried"); };

  try {
    const response = await invokeLogin({ email: "not-an-email", password: "" });
    assert.equal(response.statusCode, 400);
    assert.equal(response.body.code, "VALIDATION_ERROR");
    assert.deepEqual(response.body.details.map(detail => detail.field), ["email", "password"]);
    assert.equal(databaseCalled, false);
  } finally {
    User.findOne = originalFindOne;
  }
});

test("mutation auth rejects missing and invalid bearer tokens with HTTP 401", () => {
  const originalSecret = process.env.JWT_SECRET;
  process.env.JWT_SECRET = testSecret;

  try {
    for (const authorization of [undefined, "Basic abc", "Bearer invalid-token"]) {
      const response = createResponse();
      const req = { headers: authorization ? { authorization } : {} };
      let nextCalled = false;
      requireAuth(req, response, () => { nextCalled = true; });
      assert.equal(response.statusCode, 401);
      assert.equal(nextCalled, false);
      assert.ok(["UNAUTHORIZED", "INVALID_TOKEN"].includes(response.body.code));
    }
  } finally {
    if (originalSecret === undefined) delete process.env.JWT_SECRET;
    else process.env.JWT_SECRET = originalSecret;
  }
});

test("mutation auth verifies a bearer token and attaches the user identity", () => {
  const originalSecret = process.env.JWT_SECRET;
  process.env.JWT_SECRET = testSecret;
  const token = jwt.sign({ sub: userId, email: "manager@example.com" }, testSecret, {
    algorithm: "HS256",
    expiresIn: "1h"
  });
  const req = { headers: { authorization: `Bearer ${token}` } };
  const response = createResponse();
  let nextCalled = false;

  try {
    requireAuth(req, response, () => { nextCalled = true; });
    assert.equal(nextCalled, true);
    assert.deepEqual(req.user, { id: userId, email: "manager@example.com" });
  } finally {
    if (originalSecret === undefined) delete process.env.JWT_SECRET;
    else process.env.JWT_SECRET = originalSecret;
  }
});
