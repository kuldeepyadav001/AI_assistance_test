import mongoose from "mongoose";

const leadSchema = new mongoose.Schema({
  name: { type: String, required: true, trim: true },
  email: { type: String, required: true, trim: true, lowercase: true },
  company: { type: String, required: true, trim: true },
  phone: { type: String, default: "" },
  source: { type: String, enum: ["Website", "Referral", "LinkedIn", "Event", "Other"], default: "Website" },
  status: { type: String, enum: ["New", "Contacted", "Qualified", "Converted", "Lost"], default: "New" },
  createdAt: { type: Date, default: Date.now }
}, { timestamps: true });

export default mongoose.model("Lead", leadSchema);
