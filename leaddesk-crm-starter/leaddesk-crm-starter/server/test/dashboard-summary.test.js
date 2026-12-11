import assert from "node:assert/strict";
import test from "node:test";
import { getLeadSummary } from "../src/controllers/leadController.js";
import Lead, { LEAD_SOURCES, LEAD_STATUSES } from "../src/models/Lead.js";

const invokeSummary = async () => {
  const response = {
    body: undefined,
    json(body) {
      this.body = body;
      return this;
    }
  };
  let forwardedError;
  await getLeadSummary({}, response, error => { forwardedError = error; });
  if (forwardedError) throw forwardedError;
  return response.body;
};

test("summary groups leads by status and source and calculates conversion rate", async () => {
  const originalCountDocuments = Lead.countDocuments;
  const originalAggregate = Lead.aggregate;
  const pipelines = [];
  Lead.countDocuments = async () => 3;
  Lead.aggregate = async pipeline => {
    pipelines.push(pipeline);
    if (pipeline[0].$group._id === "$status") {
      return [{ _id: "New", count: 2 }, { _id: "Converted", count: 1 }];
    }
    return [{ _id: "Website", count: 2 }, { _id: "Referral", count: 1 }];
  };

  try {
    const summary = await invokeSummary();
    assert.deepEqual(pipelines, [
      [{ $group: { _id: "$status", count: { $sum: 1 } } }],
      [{ $group: { _id: "$source", count: { $sum: 1 } } }]
    ]);
    assert.equal(summary.total, 3);
    assert.equal(summary.newLeads, 2);
    assert.equal(summary.converted, 1);
    assert.equal(summary.conversionRate, (1 / 3) * 100);
    assert.deepEqual(summary.byStatus, LEAD_STATUSES.map(status => ({
      status,
      count: status === "New" ? 2 : status === "Converted" ? 1 : 0
    })));
    assert.deepEqual(summary.bySource, LEAD_SOURCES.map(source => ({
      source,
      count: source === "Website" ? 2 : source === "Referral" ? 1 : 0
    })));
  } finally {
    Lead.countDocuments = originalCountDocuments;
    Lead.aggregate = originalAggregate;
  }
});

test("empty datasets return zero conversion and zero-filled groups", async () => {
  const originalCountDocuments = Lead.countDocuments;
  const originalAggregate = Lead.aggregate;
  Lead.countDocuments = async () => 0;
  Lead.aggregate = async () => [];

  try {
    const summary = await invokeSummary();
    assert.equal(summary.total, 0);
    assert.equal(summary.converted, 0);
    assert.equal(summary.conversionRate, 0);
    assert.ok(summary.byStatus.every(group => group.count === 0));
    assert.ok(summary.bySource.every(group => group.count === 0));
  } finally {
    Lead.countDocuments = originalCountDocuments;
    Lead.aggregate = originalAggregate;
  }
});
