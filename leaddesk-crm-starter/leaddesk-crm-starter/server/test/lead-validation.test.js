import assert from "node:assert/strict";
import test from "node:test";
import { createLead, updateLead } from "../src/controllers/leadController.js";
import Lead from "../src/models/Lead.js";

const leadId = "507f1f77bcf86cd799439011";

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

const invoke = async (handler, req) => {
  const response = createResponse();
  let forwardedError;
  await handler(req, response, error => { forwardedError = error; });
  if (forwardedError) throw forwardedError;
  return response;
};

test("POST lead rejects invalid name, email, company, status, and source consistently", async () => {
  const originalExists = Lead.exists;
  const originalCreate = Lead.create;
  let databaseCalled = false;
  Lead.exists = () => { databaseCalled = true; throw new Error("Database should not be queried"); };
  Lead.create = () => { databaseCalled = true; throw new Error("Database should not be queried"); };

  try {
    const response = await invoke(createLead, {
      body: { name: "  ", email: "not-an-email", company: 42, status: "Pending", source: "Cold call" }
    });

    assert.equal(response.statusCode, 400);
    assert.equal(response.body.code, "VALIDATION_ERROR");
    assert.equal(response.body.message, "Please correct the highlighted fields.");
    assert.deepEqual(response.body.details.map(detail => detail.field), ["name", "email", "company", "status", "source"]);
    assert.equal(databaseCalled, false);
  } finally {
    Lead.exists = originalExists;
    Lead.create = originalCreate;
  }
});

test("PATCH lead validates supplied enum and field values before database access", async () => {
  const originalExists = Lead.exists;
  const originalFindByIdAndUpdate = Lead.findByIdAndUpdate;
  let databaseCalled = false;
  Lead.exists = () => { databaseCalled = true; throw new Error("Database should not be queried"); };
  Lead.findByIdAndUpdate = () => { databaseCalled = true; throw new Error("Database should not be queried"); };

  try {
    const response = await invoke(updateLead, {
      params: { id: leadId },
      body: { email: "bad-email", status: "Pending", source: "Cold call" }
    });
    assert.equal(response.statusCode, 400);
    assert.equal(response.body.code, "VALIDATION_ERROR");
    assert.deepEqual(response.body.details.map(detail => detail.field), ["email", "status", "source"]);
    assert.equal(databaseCalled, false);
  } finally {
    Lead.exists = originalExists;
    Lead.findByIdAndUpdate = originalFindByIdAndUpdate;
  }
});

test("PATCH lead rejects an email already used by another lead", async () => {
  const originalExists = Lead.exists;
  const originalFindByIdAndUpdate = Lead.findByIdAndUpdate;
  let duplicateFilter;
  let updateCalled = false;
  Lead.exists = async filter => { duplicateFilter = filter; return { _id: "other-lead" }; };
  Lead.findByIdAndUpdate = () => { updateCalled = true; throw new Error("Duplicate email must not be saved"); };

  try {
    const response = await invoke(updateLead, {
      params: { id: leadId },
      body: { email: "  PERSON@EXAMPLE.COM  " }
    });
    assert.equal(response.statusCode, 409);
    assert.equal(response.body.code, "DUPLICATE_LEAD_EMAIL");
    assert.match(response.body.message, /email already exists/i);
    assert.deepEqual(duplicateFilter, {
      _id: { $ne: leadId },
      email: { $regex: "^person@example\\.com$", $options: "i" }
    });
    assert.equal(updateCalled, false);
  } finally {
    Lead.exists = originalExists;
    Lead.findByIdAndUpdate = originalFindByIdAndUpdate;
  }
});

test("PATCH lead requires at least one supported field", async () => {
  const response = await invoke(updateLead, { params: { id: leadId }, body: {} });
  assert.equal(response.statusCode, 400);
  assert.equal(response.body.code, "VALIDATION_ERROR");
  assert.match(response.body.message, /At least one supported field/);
});

test("Mongoose schema rejects invalid email, status, and source values", async () => {
  const lead = new Lead({
    name: "Taylor Example",
    email: "not-an-email",
    company: "Example Co",
    status: "Pending",
    source: "Cold call"
  });

  await assert.rejects(lead.validate(), error => {
    assert.ok(error.errors.email);
    assert.ok(error.errors.status);
    assert.ok(error.errors.source);
    return true;
  });
});
