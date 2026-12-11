import assert from "node:assert/strict";
import test from "node:test";
import { addLeadNote } from "../src/controllers/leadController.js";
import Lead from "../src/models/Lead.js";

const leadId = "507f1f77bcf86cd799439011";
const baseLead = {
  name: "Taylor Example",
  email: "taylor@example.com",
  company: "Example Co"
};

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

const invokeAddLeadNote = async (id, body) => {
  const response = createResponse();
  let forwardedError;
  await addLeadNote({ params: { id }, body }, response, error => { forwardedError = error; });
  if (forwardedError) throw forwardedError;
  return response;
};

test("lead notes default to an empty list and include trimmed text and createdAt", async () => {
  const lead = new Lead(baseLead);
  await lead.validate();
  assert.equal(lead.notes.length, 0);

  const leadWithNote = new Lead({ ...baseLead, notes: [{ text: "  Called after the demo.  " }] });
  await leadWithNote.validate();
  assert.equal(leadWithNote.notes[0].text, "Called after the demo.");
  assert.ok(leadWithNote.notes[0].createdAt instanceof Date);
});

test("POST note appends with $push and preserves the lead's other fields", async () => {
  const originalFindByIdAndUpdate = Lead.findByIdAndUpdate;
  const previousNote = { text: "Initial discussion", createdAt: new Date("2026-01-01T10:00:00.000Z") };
  const existingLead = {
    _id: leadId,
    name: "Taylor Example",
    status: "Qualified",
    company: "Example Co",
    notes: [previousNote]
  };
  let updateArguments;
  Lead.findByIdAndUpdate = async (...args) => {
    updateArguments = args;
    return { ...existingLead, notes: [...existingLead.notes, args[1].$push.notes] };
  };

  try {
    const response = await invokeAddLeadNote(leadId, { text: "  Sent pricing details.  " });
    const [query, update, options] = updateArguments;

    assert.equal(response.statusCode, 201);
    assert.equal(query, leadId);
    assert.deepEqual(Object.keys(update), ["$push"]);
    assert.equal(update.$push.notes.text, "Sent pricing details.");
    assert.ok(update.$push.notes.createdAt instanceof Date);
    assert.deepEqual(options, { new: true, runValidators: true });
    assert.equal(response.body.name, existingLead.name);
    assert.equal(response.body.status, existingLead.status);
    assert.deepEqual(response.body.notes.map(note => note.text), ["Initial discussion", "Sent pricing details."]);
  } finally {
    Lead.findByIdAndUpdate = originalFindByIdAndUpdate;
  }
});

test("POST note rejects missing, blank, and non-string text before database access", async () => {
  const originalFindByIdAndUpdate = Lead.findByIdAndUpdate;
  let databaseCalled = false;
  Lead.findByIdAndUpdate = () => {
    databaseCalled = true;
    throw new Error("Database should not be queried");
  };

  try {
    for (const body of [{}, { text: "" }, { text: "   \n\t" }, { text: 17 }]) {
      const response = await invokeAddLeadNote(leadId, body);
      assert.equal(response.statusCode, 400);
      assert.match(response.body.message, /Note text is required/);
    }
    assert.equal(databaseCalled, false);
  } finally {
    Lead.findByIdAndUpdate = originalFindByIdAndUpdate;
  }
});

test("POST note rejects an invalid lead ID and returns 404 when the lead is missing", async () => {
  const originalFindByIdAndUpdate = Lead.findByIdAndUpdate;
  let databaseCalled = false;
  Lead.findByIdAndUpdate = async () => {
    databaseCalled = true;
    return null;
  };

  try {
    const invalidIdResponse = await invokeAddLeadNote("not-an-id", { text: "Valid note" });
    assert.equal(invalidIdResponse.statusCode, 400);
    assert.match(invalidIdResponse.body.message, /Invalid lead ID/);
    assert.equal(databaseCalled, false);

    const missingLeadResponse = await invokeAddLeadNote(leadId, { text: "Valid note" });
    assert.equal(missingLeadResponse.statusCode, 404);
    assert.match(missingLeadResponse.body.message, /Lead not found/);
    assert.equal(databaseCalled, true);
  } finally {
    Lead.findByIdAndUpdate = originalFindByIdAndUpdate;
  }
});
