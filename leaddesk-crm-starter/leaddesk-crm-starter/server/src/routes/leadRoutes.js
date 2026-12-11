import { Router } from "express";
import {
  addLeadNote, getLeadSummary, getLeads, createLead, updateLead, deleteLead
} from "../controllers/leadController.js";
import { requireAuth } from "../middleware/authMiddleware.js";

const router = Router();
router.get("/summary", getLeadSummary);
router.get("/", getLeads);
router.post("/", requireAuth, createLead);
router.post("/:id/notes", requireAuth, addLeadNote);
router.patch("/:id", requireAuth, updateLead);
router.delete("/:id", requireAuth, deleteLead);
export default router;
