import assert from "node:assert/strict";
import test from "node:test";
import { errorHandler, notFound } from "../src/middleware/errorMiddleware.js";

const createResponse = () => ({
  statusCode: 200,
  body: undefined,
  headersSent: false,
  status(code) {
    this.statusCode = code;
    return this;
  },
  json(body) {
    this.body = body;
    return this;
  }
});

test("unknown routes use the standard API error shape", () => {
  const response = createResponse();
  notFound({ method: "GET", originalUrl: "/missing" }, response, () => {});
  assert.equal(response.statusCode, 404);
  assert.deepEqual(response.body, { code: "NOT_FOUND", message: "Route not found: GET /missing" });
});

test("Mongoose validation errors include safe field details", () => {
  const response = createResponse();
  errorHandler({
    name: "ValidationError",
    errors: { email: { path: "email", message: "Email must be valid." } }
  }, {}, response, () => {});
  assert.equal(response.statusCode, 400);
  assert.deepEqual(response.body, {
    code: "VALIDATION_ERROR",
    message: "The request data is invalid.",
    details: [{ field: "email", message: "Email must be valid." }]
  });
});

test("duplicate key and malformed JSON errors use consistent codes", () => {
  const duplicateResponse = createResponse();
  errorHandler({ code: 11000, keyPattern: { email: 1 } }, {}, duplicateResponse, () => {});
  assert.equal(duplicateResponse.statusCode, 409);
  assert.deepEqual(duplicateResponse.body, {
    code: "DUPLICATE_VALUE",
    message: "A record with this email already exists."
  });

  const jsonResponse = createResponse();
  errorHandler({ type: "entity.parse.failed" }, {}, jsonResponse, () => {});
  assert.equal(jsonResponse.statusCode, 400);
  assert.deepEqual(jsonResponse.body, {
    code: "INVALID_JSON",
    message: "Request body must contain valid JSON."
  });
});
