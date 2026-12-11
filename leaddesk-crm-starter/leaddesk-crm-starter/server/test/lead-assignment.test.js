import assert from "node:assert/strict";
import test from "node:test";
import { updateLead } from "../src/controllers/leadController.js";
import Lead, { SALES_REPRESENTATIVES } from "../src/models/Lead.js";

const baseLead = {
  name: "Taylor Example",
  email: "taylor@example.com",
  company: "Example Co"
};

test("existing leads remain valid without an assignee", async () => {
  const lead = new Lead(baseLead);

  await lead.validate();
  assert.equal(lead.assignedTo, undefined);
});

test("each configured sales representative is a valid assignee", async () => {
  for (const assignedTo of SALES_REPRESENTATIVES) {
    const lead = new Lead({ ...baseLead, assignedTo });
    await assert.doesNotReject(lead.validate(), `${assignedTo} should be accepted`);
  }
});

test("the schema rejects an unknown assignee", async () => {
  const lead = new Lead({ ...baseLead, assignedTo: "Alex Unknown" });

  await assert.rejects(lead.validate(), (error) => {
    assert.ok(error.errors.assignedTo);
    assert.equal(error.errors.assignedTo.kind, "enum");
    return true;
  });
});

test("PATCH sends a valid assignee through the existing update endpoint", async () => {
  const originalFindByIdAndUpdate = Lead.findByIdAndUpdate;
  const updatedLead = { _id: "507f1f77bcf86cd799439011", assignedTo: "Asha Sharma" };
  let updateArguments;
  let responseBody;
  Lead.findByIdAndUpdate = async (...args) => {
    updateArguments = args;
    return updatedLead;
  };

  try {
    await updateLead(
      {
        params: { id: "507f1f77bcf86cd799439011" },
        body: { assignedTo: "Asha Sharma" }
      },
      { json(body) { responseBody = body; return this; } },
      (error) => { throw error; }
    );
  } finally {
    Lead.findByIdAndUpdate = originalFindByIdAndUpdate;
  }

  assert.deepEqual(updateArguments[1], { assignedTo: "Asha Sharma" });
  assert.deepEqual(updateArguments[2], { new: true, runValidators: true });
  assert.equal(responseBody, updatedLead);
});

test("PATCH rejects an invalid assignee before database access", async () => {
  let statusCode;
  let responseBody;
  let forwardedError;
  const response = {
    status(code) {
      statusCode = code;
      return this;
    },
    json(body) {
      responseBody = body;
      return this;
    }
  };

  await updateLead(
    {
      params: { id: "507f1f77bcf86cd799439011" },
      body: { assignedTo: "Alex Unknown" }
    },
    response,
    (error) => {
      forwardedError = error;
    }
  );

  assert.equal(forwardedError, undefined);
  assert.equal(statusCode, 400);
  assert.match(responseBody.message, /Assignee must be one of/);
});
