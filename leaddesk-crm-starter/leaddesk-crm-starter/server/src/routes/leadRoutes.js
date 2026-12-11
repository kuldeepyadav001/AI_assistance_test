import { Router } from "express";
import {
  getLeadSummary, getLeads, createLead, updateLead, deleteLead
} from "../controllers/leadController.js";

const router = Router();
router.get("/summary", getLeadSummary);
router.get("/", getLeads);
router.post("/", createLead);
router.patch("/:id", updateLead);
router.delete("/:id", deleteLead);
export default router;
