import mongoose from "mongoose";
import Lead, {
  LEAD_SOURCES,
  LEAD_STATUSES,
  SALES_REPRESENTATIVES
} from "../models/Lead.js";

const DEFAULT_PAGE = 1;
const DEFAULT_LIMIT = 10;
const MAX_LIMIT = 100;

const asyncHandler = (fn) => (req, res, next) => Promise.resolve(fn(req, res, next)).catch(next);

const parsePositiveInteger = (value, fallback) => {
  if (value === undefined) return fallback;
  if (typeof value !== "string" || !/^\d+$/.test(value)) return null;

  const parsed = Number(value);
  return Number.isSafeInteger(parsed) && parsed > 0 ? parsed : null;
};

const escapeRegex = (value) => value.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");

const readOptionalEnum = (value, allowedValues, label) => {
  if (value === undefined) return { value: undefined };
  if (typeof value !== "string") return { error: `${label} must be a single value.` };

  const normalized = value.trim();
  if (!normalized) return { value: undefined };
  if (!allowedValues.includes(normalized)) {
    return { error: `${label} must be one of: ${allowedValues.join(", ")}.` };
  }

  return { value: normalized };
};

export const getLeadSummary = asyncHandler(async (_req, res) => {
  const [total, statusRows, sourceRows] = await Promise.all([
    Lead.countDocuments(),
    Lead.aggregate([{ $group: { _id: "$status", count: { $sum: 1 } } }]),
    Lead.aggregate([{ $group: { _id: "$source", count: { $sum: 1 } } }])
  ]);

  const statusCounts = new Map(statusRows.map(({ _id, count }) => [_id, count]));
  const sourceCounts = new Map(sourceRows.map(({ _id, count }) => [_id, count]));
  const byStatus = LEAD_STATUSES.map(status => ({ status, count: statusCounts.get(status) || 0 }));
  const bySource = LEAD_SOURCES.map(source => ({ source, count: sourceCounts.get(source) || 0 }));
  const converted = statusCounts.get("Converted") || 0;
  const conversionRate = total === 0 ? 0 : (converted / total) * 100;

  res.json({
    total,
    converted,
    newLeads: statusCounts.get("New") || 0,
    contacted: statusCounts.get("Contacted") || 0,
    qualified: statusCounts.get("Qualified") || 0,
    lost: statusCounts.get("Lost") || 0,
    byStatus,
    bySource,
    conversionRate
  });
});

export const getLeads = asyncHandler(async (req, res) => {
  const statusResult = readOptionalEnum(req.query.status, LEAD_STATUSES, "Status");
  if (statusResult.error) return res.status(400).json({ message: statusResult.error });

  const sourceResult = readOptionalEnum(req.query.source, LEAD_SOURCES, "Source");
  if (sourceResult.error) return res.status(400).json({ message: sourceResult.error });

  const page = parsePositiveInteger(req.query.page, DEFAULT_PAGE);
  if (page === null) {
    return res.status(400).json({ message: "Page must be a positive integer." });
  }

  const limit = parsePositiveInteger(req.query.limit, DEFAULT_LIMIT);
  if (limit === null || limit > MAX_LIMIT) {
    return res.status(400).json({ message: `Limit must be a positive integer no greater than ${MAX_LIMIT}.` });
  }

  if (req.query.search !== undefined && typeof req.query.search !== "string") {
    return res.status(400).json({ message: "Search must be a single string." });
  }

  const search = String(req.query.search || "").trim();
  const filter = {};
  if (statusResult.value) filter.status = statusResult.value;
  if (sourceResult.value) filter.source = sourceResult.value;
  if (search) {
    const escapedSearch = escapeRegex(search);
    filter.$or = [
      { name: { $regex: escapedSearch, $options: "i" } },
      { email: { $regex: escapedSearch, $options: "i" } },
      { company: { $regex: escapedSearch, $options: "i" } }
    ];
  }

  const skip = (page - 1) * limit;
  if (!Number.isSafeInteger(skip)) {
    return res.status(400).json({ message: "Page is too large." });
  }

  const [total, items] = await Promise.all([
    Lead.countDocuments(filter),
    Lead.find(filter)
      .sort({ createdAt: -1, _id: -1 })
      .skip(skip)
      .limit(limit)
  ]);

  res.json({ items, page, limit, total, totalPages: Math.ceil(total / limit) });
});

export const createLead = asyncHandler(async (req, res) => {
  const { name, email, company, phone, source, status } = req.body || {};
  if (
    typeof name !== "string" || !name.trim() ||
    typeof email !== "string" || !email.trim() ||
    typeof company !== "string" || !company.trim()
  ) {
    return res.status(400).json({ message: "Name, email and company are required." });
  }

  const normalizedEmail = email.trim().toLowerCase();
  const duplicate = await Lead.exists({
    email: { $regex: `^${escapeRegex(normalizedEmail)}$`, $options: "i" }
  });
  if (duplicate) {
    return res.status(409).json({ message: "A lead with this email already exists." });
  }

  const lead = await Lead.create({
    name: name.trim(),
    email: normalizedEmail,
    company: company.trim(),
    phone,
    source,
    status
  });
  res.status(201).json(lead);
});

export const updateLead = asyncHandler(async (req, res) => {
  if (!mongoose.isValidObjectId(req.params.id)) {
    return res.status(400).json({ message: "Invalid lead ID." });
  }
  if (
    Object.prototype.hasOwnProperty.call(req.body, "assignedTo") &&
    !SALES_REPRESENTATIVES.includes(req.body.assignedTo)
  ) {
    return res.status(400).json({
      message: `Assignee must be one of: ${SALES_REPRESENTATIVES.join(", ")}.`
    });
  }
  const allowed = ["name", "email", "company", "phone", "source", "status", "assignedTo"];
  const updates = Object.fromEntries(Object.entries(req.body).filter(([key]) => allowed.includes(key)));
  const lead = await Lead.findByIdAndUpdate(req.params.id, updates, { new: true, runValidators: true });
  if (!lead) return res.status(404).json({ message: "Lead not found." });
  res.json(lead);
});

export const addLeadNote = asyncHandler(async (req, res) => {
  if (!mongoose.isValidObjectId(req.params.id)) {
    return res.status(400).json({ message: "Invalid lead ID." });
  }

  const text = typeof req.body?.text === "string" ? req.body.text.trim() : "";
  if (!text) return res.status(400).json({ message: "Note text is required." });

  const lead = await Lead.findByIdAndUpdate(
    req.params.id,
    { $push: { notes: { text, createdAt: new Date() } } },
    { new: true, runValidators: true }
  );
  if (!lead) return res.status(404).json({ message: "Lead not found." });
  res.status(201).json(lead);
});

export const deleteLead = asyncHandler(async (req, res) => {
  if (!mongoose.isValidObjectId(req.params.id)) {
    return res.status(400).json({ message: "Invalid lead ID." });
  }
  const lead = await Lead.findByIdAndDelete(req.params.id);
  if (!lead) return res.status(404).json({ message: "Lead not found." });
  res.json({ message: "Lead deleted successfully." });
});
