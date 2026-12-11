import mongoose from "mongoose";
import Lead, { SALES_REPRESENTATIVES } from "../models/Lead.js";

const asyncHandler = (fn) => (req, res, next) => Promise.resolve(fn(req, res, next)).catch(next);

export const getLeadSummary = asyncHandler(async (_req, res) => {
  const [total, converted, newLeads, contacted, qualified, lost] = await Promise.all([
    Lead.countDocuments(),
    Lead.countDocuments({ status: "Converted" }),
    Lead.countDocuments({ status: "New" }),
    Lead.countDocuments({ status: "Contacted" }),
    Lead.countDocuments({ status: "Qualified" }),
    Lead.countDocuments({ status: "Lost" })
  ]);
  res.json({ total, converted, newLeads, contacted, qualified, lost });
});

export const getLeads = asyncHandler(async (req, res) => {
  const search = String(req.query.search || "").trim();
  const filter = search ? {
    $or: [
      { name: { $regex: search, $options: "i" } },
      { email: { $regex: search, $options: "i" } },
      { company: { $regex: search, $options: "i" } }
    ]
  } : {};
  const leads = await Lead.find(filter).sort({ createdAt: -1 }).limit(200);
  res.json(leads);
});

export const createLead = asyncHandler(async (req, res) => {
  const { name, email, company, phone, source, status } = req.body;
  if (!name?.trim() || !email?.trim() || !company?.trim()) {
    return res.status(400).json({ message: "Name, email and company are required." });
  }
  const lead = await Lead.create({ name, email, company, phone, source, status });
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

export const deleteLead = asyncHandler(async (req, res) => {
  if (!mongoose.isValidObjectId(req.params.id)) {
    return res.status(400).json({ message: "Invalid lead ID." });
  }
  const lead = await Lead.findByIdAndDelete(req.params.id);
  if (!lead) return res.status(404).json({ message: "Lead not found." });
  res.json({ message: "Lead deleted successfully." });
});
