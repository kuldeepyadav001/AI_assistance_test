import mongoose from "mongoose";
import Lead, {
  LEAD_SOURCES,
  LEAD_STATUSES,
  SALES_REPRESENTATIVES
} from "../models/Lead.js";
import { sendApiError } from "../middleware/errorMiddleware.js";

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

const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
const hasOwn = (value, key) => Object.prototype.hasOwnProperty.call(value, key);
const leadInputFields = new Set(["name", "email", "company", "phone", "source", "status", "assignedTo"]);

const validateLeadPayload = (body, { partial = false } = {}) => {
  const values = {};
  const errors = [];
  if (!body || typeof body !== "object" || Array.isArray(body)) {
    return { values, errors: [{ field: "body", message: "Expected a JSON object." }] };
  }

  for (const field of Object.keys(body)) {
    if (!leadInputFields.has(field)) errors.push({ field, message: "This field is not allowed." });
  }

  for (const [field, label, maxLength] of [["name", "Name", 120], ["email", "Email", 254], ["company", "Company", 120]]) {
    const present = hasOwn(body, field);
    if (!present) {
      if (!partial) errors.push({ field, message: `${label} is required.` });
      continue;
    }

    if (typeof body[field] !== "string") {
      errors.push({ field, message: `${label} must be a string.` });
      continue;
    }
    const normalized = body[field].trim();
    if (!normalized) {
      errors.push({ field, message: `${label} is required.` });
      continue;
    }
    if (normalized.length > maxLength) {
      errors.push({ field, message: `${label} must be ${maxLength} characters or fewer.` });
      continue;
    }
    if (field === "email" && !EMAIL_PATTERN.test(normalized)) {
      errors.push({ field, message: "Email must be a valid email address." });
      continue;
    }
    values[field] = field === "email" ? normalized.toLowerCase() : normalized;
  }

  for (const [field, allowedValues, label] of [
    ["status", LEAD_STATUSES, "Status"],
    ["source", LEAD_SOURCES, "Source"]
  ]) {
    if (!hasOwn(body, field)) continue;
    const value = typeof body[field] === "string" ? body[field].trim() : "";
    if (!allowedValues.includes(value)) {
      errors.push({ field, message: `${label} must be one of: ${allowedValues.join(", ")}.` });
    } else {
      values[field] = value;
    }
  }

  if (hasOwn(body, "phone")) {
    if (typeof body.phone !== "string") errors.push({ field: "phone", message: "Phone must be a string." });
    else if (body.phone.trim().length > 50) errors.push({ field: "phone", message: "Phone must be 50 characters or fewer." });
    else values.phone = body.phone.trim();
  }

  if (hasOwn(body, "assignedTo")) {
    const value = typeof body.assignedTo === "string" ? body.assignedTo.trim() : "";
    if (!SALES_REPRESENTATIVES.includes(value)) {
      errors.push({ field: "assignedTo", message: `Assignee must be one of: ${SALES_REPRESENTATIVES.join(", ")}.` });
    } else {
      values.assignedTo = value;
    }
  }

  if (partial && Object.keys(values).length === 0 && errors.length === 0) {
    errors.push({ field: "body", message: "At least one supported field is required." });
  }

  return { values, errors };
};

const validationErrorResponse = (res, errors) => {
  const message = errors.length === 1 ? errors[0].message : "Please correct the highlighted fields.";
  return sendApiError(res, 400, "VALIDATION_ERROR", message, errors);
};

const duplicateEmailFilter = (email, excludedId) => ({
  ...(excludedId ? { _id: { $ne: excludedId } } : {}),
  email: { $regex: `^${escapeRegex(email)}$`, $options: "i" }
});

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
  if (statusResult.error) return sendApiError(res, 400, "INVALID_QUERY", statusResult.error);

  const sourceResult = readOptionalEnum(req.query.source, LEAD_SOURCES, "Source");
  if (sourceResult.error) return sendApiError(res, 400, "INVALID_QUERY", sourceResult.error);

  const page = parsePositiveInteger(req.query.page, DEFAULT_PAGE);
  if (page === null) {
    return sendApiError(res, 400, "INVALID_QUERY", "Page must be a positive integer.");
  }

  const limit = parsePositiveInteger(req.query.limit, DEFAULT_LIMIT);
  if (limit === null || limit > MAX_LIMIT) {
    return sendApiError(res, 400, "INVALID_QUERY", `Limit must be a positive integer no greater than ${MAX_LIMIT}.`);
  }

  if (req.query.search !== undefined && typeof req.query.search !== "string") {
    return sendApiError(res, 400, "INVALID_QUERY", "Search must be a single string.");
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
    return sendApiError(res, 400, "INVALID_QUERY", "Page is too large.");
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
  const { values, errors } = validateLeadPayload(req.body);
  if (errors.length > 0) return validationErrorResponse(res, errors);

  const duplicate = await Lead.exists(duplicateEmailFilter(values.email));
  if (duplicate) {
    return sendApiError(res, 409, "DUPLICATE_LEAD_EMAIL", "A lead with this email already exists.");
  }

  const lead = await Lead.create(values);
  res.status(201).json(lead);
});

export const updateLead = asyncHandler(async (req, res) => {
  if (!mongoose.isValidObjectId(req.params.id)) {
    return sendApiError(res, 400, "INVALID_LEAD_ID", "Invalid lead ID.");
  }

  const { values, errors } = validateLeadPayload(req.body, { partial: true });
  if (errors.length > 0) return validationErrorResponse(res, errors);

  if (values.email) {
    const duplicate = await Lead.exists(duplicateEmailFilter(values.email, req.params.id));
    if (duplicate) {
      return sendApiError(res, 409, "DUPLICATE_LEAD_EMAIL", "A lead with this email already exists.");
    }
  }

  const lead = await Lead.findByIdAndUpdate(req.params.id, values, { new: true, runValidators: true });
  if (!lead) return sendApiError(res, 404, "NOT_FOUND", "Lead not found.");
  res.json(lead);
});

export const addLeadNote = asyncHandler(async (req, res) => {
  if (!mongoose.isValidObjectId(req.params.id)) {
    return sendApiError(res, 400, "INVALID_LEAD_ID", "Invalid lead ID.");
  }

  const text = typeof req.body?.text === "string" ? req.body.text.trim() : "";
  if (!text) {
    return sendApiError(res, 400, "VALIDATION_ERROR", "Note text is required.", [
      { field: "text", message: "Note text is required." }
    ]);
  }

  const lead = await Lead.findByIdAndUpdate(
    req.params.id,
    { $push: { notes: { text, createdAt: new Date() } } },
    { new: true, runValidators: true }
  );
  if (!lead) return sendApiError(res, 404, "NOT_FOUND", "Lead not found.");
  res.status(201).json(lead);
});

export const deleteLead = asyncHandler(async (req, res) => {
  if (!mongoose.isValidObjectId(req.params.id)) {
    return sendApiError(res, 400, "INVALID_LEAD_ID", "Invalid lead ID.");
  }
  const lead = await Lead.findByIdAndDelete(req.params.id);
  if (!lead) return sendApiError(res, 404, "NOT_FOUND", "Lead not found.");
  res.json({ message: "Lead deleted successfully." });
});
