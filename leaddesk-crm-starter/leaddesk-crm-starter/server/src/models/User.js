import mongoose from "mongoose";

const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

const userSchema = new mongoose.Schema({
  email: {
    type: String,
    required: true,
    trim: true,
    lowercase: true,
    unique: true,
    maxlength: 254,
    match: [EMAIL_PATTERN, "Email must be a valid email address."]
  },
  passwordHash: { type: String, required: true, select: false }
}, { timestamps: true });

export default mongoose.model("User", userSchema);
