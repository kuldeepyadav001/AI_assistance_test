import dotenv from "dotenv";
dotenv.config();
import bcrypt from "bcryptjs";
import mongoose from "mongoose";
import User from "./models/User.js";

const email = (process.env.SEED_USER_EMAIL || "").trim().toLowerCase();
const password = process.env.SEED_USER_PASSWORD || "";
const emailPattern = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

if (!email || !emailPattern.test(email)) {
  console.error("Set a valid SEED_USER_EMAIL in server/.env before running npm run seed:user.");
  process.exit(1);
}
if (Buffer.byteLength(password) < 12 || Buffer.byteLength(password) > 72) {
  console.error("Set SEED_USER_PASSWORD to a unique password between 12 and 72 bytes.");
  process.exit(1);
}

let connected = false;
try {
  await mongoose.connect(process.env.MONGODB_URI || "mongodb://127.0.0.1:27017/leaddesk_crm");
  connected = true;
  const passwordHash = await bcrypt.hash(password, 12);
  await User.findOneAndUpdate(
    { email },
    { $set: { email, passwordHash } },
    { upsert: true, new: true, runValidators: true, setDefaultsOnInsert: true }
  );
  console.log("Seeded login user. The password is stored as a bcrypt hash.");
} catch (error) {
  console.error("Unable to seed login user:", error.message);
  process.exitCode = 1;
} finally {
  if (connected) await mongoose.disconnect();
}
