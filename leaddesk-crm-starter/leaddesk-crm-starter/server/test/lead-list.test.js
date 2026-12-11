import assert from "node:assert/strict";
import test from "node:test";
import { getLeads } from "../src/controllers/leadController.js";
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

const invokeGetLeads = async (query) => {
  const response = createResponse();
  let forwardedError;
  await getLeads({ query }, response, error => { forwardedError = error; });
  if (forwardedError) throw forwardedError;
  return response;
};

test("GET leads combines filters with literal search and returns pagination metadata", async () => {
  const originalFind = Lead.find;
  const originalCountDocuments = Lead.countDocuments;
  const items = [{ _id: "lead-6" }, { _id: "lead-7" }];
  let findFilter;
  let countFilter;
  let sortOptions;
  let skipped;
  let limited;
  const query = {
    sort(options) { sortOptions = options; return this; },
    skip(value) { skipped = value; return this; },
    limit(value) { limited = value; return items; }
  };

  Lead.find = filter => { findFilter = filter; return query; };
  Lead.countDocuments = async filter => { countFilter = filter; return 12; };

  try {
    const response = await invokeGetLeads({
      status: "Qualified",
      source: "Referral",
      search: "Acme (West)",
      page: "2",
      limit: "5"
    });

    const expectedFilter = {
      status: "Qualified",
      source: "Referral",
      $or: [
        { name: { $regex: "Acme \\(West\\)", $options: "i" } },
        { email: { $regex: "Acme \\(West\\)", $options: "i" } },
        { company: { $regex: "Acme \\(West\\)", $options: "i" } }
      ]
    };
    assert.equal(response.statusCode, 200);
    assert.deepEqual(response.body, { items, page: 2, limit: 5, total: 12, totalPages: 3 });
    assert.deepEqual(findFilter, expectedFilter);
    assert.deepEqual(countFilter, expectedFilter);
    assert.deepEqual(sortOptions, { createdAt: -1, _id: -1 });
    assert.equal(skipped, 5);
    assert.equal(limited, 5);
  } finally {
    Lead.find = originalFind;
    Lead.countDocuments = originalCountDocuments;
  }
});

test("GET leads defaults to page one and ten results", async () => {
  const originalFind = Lead.find;
  const originalCountDocuments = Lead.countDocuments;
  const query = {
    sort() { return this; },
    skip() { return this; },
    limit() { return []; }
  };
  let findFilter;
  Lead.find = filter => { findFilter = filter; return query; };
  Lead.countDocuments = async () => 0;

  try {
    const response = await invokeGetLeads({});
    assert.equal(response.statusCode, 200);
    assert.deepEqual(findFilter, {});
    assert.deepEqual(response.body, { items: [], page: 1, limit: 10, total: 0, totalPages: 0 });
  } finally {
    Lead.find = originalFind;
    Lead.countDocuments = originalCountDocuments;
  }
});

test("GET leads rejects invalid filters and pagination before querying MongoDB", async () => {
  const originalFind = Lead.find;
  const originalCountDocuments = Lead.countDocuments;
  let databaseCalled = false;
  Lead.find = () => { databaseCalled = true; throw new Error("Database should not be queried"); };
  Lead.countDocuments = () => { databaseCalled = true; throw new Error("Database should not be queried"); };

  try {
    const invalidQueries = [
      { query: { status: "Archived" }, message: /Status must be one of/ },
      { query: { source: "Cold call" }, message: /Source must be one of/ },
      { query: { page: "0" }, message: /Page must be a positive integer/ },
      { query: { limit: "101" }, message: /Limit must be a positive integer/ },
      { query: { search: ["one", "two"] }, message: /Search must be a single string/ }
    ];

    for (const { query, message } of invalidQueries) {
      const response = await invokeGetLeads(query);
      assert.equal(response.statusCode, 400);
      assert.match(response.body.message, message);
    }
    assert.equal(databaseCalled, false);
  } finally {
    Lead.find = originalFind;
    Lead.countDocuments = originalCountDocuments;
  }
});
