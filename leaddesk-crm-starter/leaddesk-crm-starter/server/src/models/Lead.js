import mongoose from "mongoose";

export const SALES_REPRESENTATIVES = [
  "Asha Sharma",
  "Rohan Mehta",
  "Priya Verma"
];

export const LEAD_SOURCES = ["Website", "Referral", "LinkedIn", "Event", "Other"];
export const LEAD_STATUSES = ["New", "Contacted", "Qualified", "Converted", "Lost"];

const leadNoteSchema = new mongoose.Schema({
  text: { type: String, required: true, trim: true },
  createdAt: { type: Date, default: Date.now }
});

const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

const leadSchema = new mongoose.Schema({
  name: { type: String, required: true, trim: true, minlength: 1, maxlength: 120 },
  email: { type: String, required: true, trim: true, lowercase: true, maxlength: 254, match: [EMAIL_PATTERN, "Email must be a valid email address."] },
  company: { type: String, required: true, trim: true, minlength: 1, maxlength: 120 },
  phone: { type: String, default: "" },
  source: { type: String, enum: LEAD_SOURCES, default: "Website" },
  status: { type: String, enum: LEAD_STATUSES, default: "New" },
  assignedTo: { type: String, enum: SALES_REPRESENTATIVES, trim: true },
  notes: { type: [leadNoteSchema], default: [] },
  createdAt: { type: Date, default: Date.now }
}, { timestamps: true });

export default mongoose.model("Lead", leadSchema);
