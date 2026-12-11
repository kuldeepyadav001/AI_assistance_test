import assert from "node:assert/strict";
import test from "node:test";
import { createLead } from "../src/controllers/leadController.js";
import Lead from "../src/models/Lead.js";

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

const invokeCreateLead = async (body) => {
  const response = createResponse();
  let forwardedError;
  await createLead({ body }, response, error => { forwardedError = error; });
  if (forwardedError) throw forwardedError;
  return response;
};

test("duplicate email check normalizes case and returns HTTP 409", async () => {
  const originalExists = Lead.exists;
  const originalCreate = Lead.create;
  let query;
  let createCalled = false;
  Lead.exists = async filter => { query = filter; return { _id: "existing-lead" }; };
  Lead.create = async () => { createCalled = true; throw new Error("Duplicate must not be inserted"); };

  try {
    const response = await invokeCreateLead({
      name: "Taylor Example",
      email: "  TAYLOR@example.com  ",
      company: "Example Co"
    });

    assert.equal(response.statusCode, 409);
    assert.match(response.body.message, /email already exists/i);
    assert.deepEqual(query, { email: { $regex: "^taylor@example\\.com$", $options: "i" } });
    assert.equal(createCalled, false);
  } finally {
    Lead.exists = originalExists;
    Lead.create = originalCreate;
  }
});

test("new lead emails are trimmed and lowercased before storage", async () => {
  const originalExists = Lead.exists;
  const originalCreate = Lead.create;
  const createdLead = { _id: "new-lead", email: "taylor@example.com" };
  let createPayload;
  Lead.exists = async () => null;
  Lead.create = async payload => { createPayload = payload; return createdLead; };

  try {
    const response = await invokeCreateLead({
      name: "  Taylor Example  ",
      email: "  TAYLOR@EXAMPLE.COM  ",
      company: "  Example Co  "
    });

    assert.equal(response.statusCode, 201);
    assert.deepEqual(createPayload, {
      name: "Taylor Example",
      email: "taylor@example.com",
      company: "Example Co",
      phone: undefined,
      source: undefined,
      status: undefined
    });
    assert.equal(response.body, createdLead);
  } finally {
    Lead.exists = originalExists;
    Lead.create = originalCreate;
  }
});
