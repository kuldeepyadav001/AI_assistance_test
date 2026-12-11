import dotenv from "dotenv";
dotenv.config();
import express from "express";
import cors from "cors";
import mongoose from "mongoose";
import leadRoutes from "./routes/leadRoutes.js";
import authRoutes from "./routes/authRoutes.js";
import { errorHandler, notFound } from "./middleware/errorMiddleware.js";

if (!process.env.JWT_SECRET || Buffer.byteLength(process.env.JWT_SECRET) < 32) {
  console.error("Set JWT_SECRET in server/.env to a random value of at least 32 characters.");
  process.exit(1);
}

const app = express();
app.use(cors({ origin: process.env.CLIENT_ORIGIN || "http://localhost:5173" }));
app.use(express.json());

app.get("/api/health", (_req, res) => res.json({ status: "ok", service: "LeadDesk CRM API" }));
app.use("/api/auth", authRoutes);
app.use("/api/leads", leadRoutes);
app.use(notFound);
app.use(errorHandler);

const port = process.env.PORT || 5000;
try {
  await mongoose.connect(process.env.MONGODB_URI || "mongodb://127.0.0.1:27017/leaddesk_crm");
  console.log("MongoDB connected");
  app.listen(port, () => console.log(`API listening on http://localhost:${port}`));
} catch (error) {
  console.error("Unable to connect to MongoDB:", error.message);
  process.exit(1);
}
