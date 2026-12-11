import mongoose from "mongoose";

export const SALES_REPRESENTATIVES = [
  "Asha Sharma",
  "Rohan Mehta",
  "Priya Verma"
];

const leadSchema = new mongoose.Schema({
  name: { type: String, required: true, trim: true },
  email: { type: String, required: true, trim: true, lowercase: true },
  company: { type: String, required: true, trim: true },
  phone: { type: String, default: "" },
  source: { type: String, enum: ["Website", "Referral", "LinkedIn", "Event", "Other"], default: "Website" },
  status: { type: String, enum: ["New", "Contacted", "Qualified", "Converted", "Lost"], default: "New" },
  assignedTo: { type: String, enum: SALES_REPRESENTATIVES, trim: true },
  createdAt: { type: Date, default: Date.now }
}, { timestamps: true });

export default mongoose.model("Lead", leadSchema);
