import bcrypt from "bcryptjs";
import jwt from "jsonwebtoken";
import User from "../models/User.js";
import { sendApiError } from "../middleware/errorMiddleware.js";

const TOKEN_TTL_SECONDS = 60 * 60;
const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
const asyncHandler = (fn) => (req, res, next) => Promise.resolve(fn(req, res, next)).catch(next);

export const login = asyncHandler(async (req, res) => {
  const email = typeof req.body?.email === "string" ? req.body.email.trim().toLowerCase() : "";
  const password = typeof req.body?.password === "string" ? req.body.password : "";
  const details = [];

  if (!email) details.push({ field: "email", message: "Email is required." });
  else if (!EMAIL_PATTERN.test(email)) details.push({ field: "email", message: "Email must be a valid email address." });
  if (!password) details.push({ field: "password", message: "Password is required." });
  else if (Buffer.byteLength(password) > 72) details.push({ field: "password", message: "Password must be 72 bytes or fewer." });
  if (details.length > 0) {
    return sendApiError(res, 400, "VALIDATION_ERROR", "Enter a valid email and password.", details);
  }

  const secret = process.env.JWT_SECRET;
  if (!secret || Buffer.byteLength(secret) < 32) {
    return sendApiError(res, 500, "AUTH_NOT_CONFIGURED", "Authentication is not configured on the server.");
  }

  const user = await User.findOne({ email }).select("+passwordHash");
  const passwordMatches = user ? await bcrypt.compare(password, user.passwordHash) : false;
  if (!user || !passwordMatches) {
    return sendApiError(res, 401, "INVALID_CREDENTIALS", "Email or password is incorrect.");
  }

  const token = jwt.sign(
    { sub: user._id.toString(), email: user.email },
    secret,
    { algorithm: "HS256", expiresIn: TOKEN_TTL_SECONDS }
  );

  res.json({
    token,
    tokenType: "Bearer",
    expiresIn: TOKEN_TTL_SECONDS,
    user: { id: user._id.toString(), email: user.email }
  });
});
