import jwt from "jsonwebtoken";
import { sendApiError } from "./errorMiddleware.js";

export function requireAuth(req, res, next) {
  const secret = process.env.JWT_SECRET;
  if (!secret || Buffer.byteLength(secret) < 32) {
    return sendApiError(res, 500, "AUTH_NOT_CONFIGURED", "Authentication is not configured on the server.");
  }

  const authorization = typeof req.get === "function"
    ? req.get("authorization")
    : req.headers?.authorization;
  const match = typeof authorization === "string" ? authorization.match(/^Bearer\s+(\S+)$/i) : null;
  if (!match) {
    return sendApiError(res, 401, "UNAUTHORIZED", "Sign in to perform this action.");
  }

  let payload;
  try {
    payload = jwt.verify(match[1], secret, { algorithms: ["HS256"] });
  } catch {
    return sendApiError(res, 401, "INVALID_TOKEN", "Your session is invalid or expired. Please sign in again.");
  }
  if (!payload || typeof payload.sub !== "string" || !payload.sub) {
    return sendApiError(res, 401, "UNAUTHORIZED", "Sign in to perform this action.");
  }

  req.user = { id: payload.sub, email: payload.email };
  return next();
}
