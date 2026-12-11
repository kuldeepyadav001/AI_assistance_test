import dotenv from "dotenv";
dotenv.config();
import mongoose from "mongoose";
import Lead from "./models/Lead.js";

const samples = [
  ["Aarav Singh", "aarav@example.com", "Northstar Labs", "Website", "New"],
  ["Meera Kapoor", "meera@example.com", "BrightPath", "LinkedIn", "Contacted"],
  ["Kabir Malhotra", "kabir@example.com", "Orbit Systems", "Referral", "Qualified"],
  ["Ananya Rao", "ananya@example.com", "CloudSpring", "Event", "Converted"],
  ["Vivaan Shah", "vivaan@example.com", "PixelWorks", "Website", "Lost"],
  ["Ishita Gupta", "ishita@example.com", "FinEdge", "LinkedIn", "New"],
  ["Reyansh Jain", "reyansh@example.com", "Aster Digital", "Referral", "Contacted"],
  ["Saanvi Iyer", "saanvi@example.com", "GreenGrid", "Event", "Qualified"],
  ["Advik Das", "advik@example.com", "Nova Retail", "Website", "New"],
  ["Diya Nair", "diya@example.com", "BluePeak", "LinkedIn", "Converted"]
].map(([name, email, company, source, status]) => ({ name, email, company, source, status }));

try {
  await mongoose.connect(process.env.MONGODB_URI || "mongodb://127.0.0.1:27017/leaddesk_crm");
  await Lead.deleteMany({});
  await Lead.insertMany(samples);
  console.log(`Seeded ${samples.length} leads`);
} catch (error) {
  console.error(error);
  process.exitCode = 1;
} finally {
  await mongoose.disconnect();
}
