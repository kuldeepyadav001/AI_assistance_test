export function sendApiError(res, status, code, message, details = []) {
  const body = { code, message };
  if (details.length > 0) body.details = details;
  return res.status(status).json(body);
}

export function notFound(req, res, _next) {
  return sendApiError(res, 404, "NOT_FOUND", `Route not found: ${req.method} ${req.originalUrl}`);
}

export function errorHandler(error, _req, res, _next) {
  if (res.headersSent) return;

  if (error.name === "ValidationError") {
    const details = Object.values(error.errors).map(({ path, message }) => ({ field: path, message }));
    return sendApiError(res, 400, "VALIDATION_ERROR", "The request data is invalid.", details);
  }

  if (error.name === "CastError") {
    return sendApiError(res, 400, "INVALID_VALUE", `${error.path || "Value"} is invalid.`);
  }

  if (error.code === 11000) {
    const field = Object.keys(error.keyPattern || {})[0] || "value";
    return sendApiError(res, 409, "DUPLICATE_VALUE", `A record with this ${field} already exists.`);
  }

  if (error.type === "entity.parse.failed") {
    return sendApiError(res, 400, "INVALID_JSON", "Request body must contain valid JSON.");
  }

  console.error("Unhandled API error:", error.message);
  return sendApiError(res, 500, "INTERNAL_ERROR", "Something went wrong on the server.");
}
