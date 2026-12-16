// Least-privilege MongoDB user for the API (run once as an administrator):
//   mongosh "mongodb://admin:...@host/admin" --file infrastructure/mongo/create-app-user.js
// Set APP_DB_PASSWORD in the environment first. The app can read/write its collections, but on
// audit_logs and patient_consents it can only INSERT and READ — records can't be altered or deleted,
// even by a compromised application. Add new collections to the list when the schema grows.
const dbName = process.env.APP_DB_NAME || "smartclinic";
const password = process.env.APP_DB_PASSWORD;
if (!password) throw new Error("Set APP_DB_PASSWORD");

// audit_chain: the tamper-evident hash chain over the audit log (insert-only, like the log itself).
const appendOnly = ["audit_logs", "patient_consents", "audit_chain"];
const readWrite = [
  "ai_scribe_records", "ai_suggestions", "ai_usage", "api_keys", "appointments", "automation_rules", "automation_runs",
  "background_jobs", "billing_settings", "body_marks", "break_glass_grants", "cash_day_closes", "cash_entries",
  "chat_attachments", "chat_blocks", "chat_messages", "chat_sessions", "chat_settings", "clinic_displays",
  "clinic_memberships", "clinic_profiles", "clinic_services", "clinic_websites", "clinics", "data_requests",
  "dental_charts", "doctor_profiles", "doctor_schedules", "document_extractions", "exam_orders", "feature_flags",
  "followup_escalations", "followup_messages", "followup_plans", "growth_measurements", "guardian_links",
  "history_entries", "insurance_claims", "insurance_companies", "insurance_coverages", "intake_requests",
  "intake_templates", "invitations", "invoices", "knowledge_articles", "lab_critical_limits", "loyalty_programs",
  "loyalty_transactions", "medical_documents", "medical_visits", "medication_catalog", "medication_datasets",
  "medication_interactions", "notification_preferences", "notifications", "one_time_tokens", "ops_checks",
  "organization_memberships", "organizations", "patient_clinic_links", "patient_invoices", "patient_share_codes",
  "patients", "payment_transactions", "payment_webhooks", "platform_users", "prescription_sets", "prescriptions",
  "profile_images", "purchase_orders", "referral_letters", "refresh_tokens", "roles", "scheduler_locks", "sequences",
  "specialty_templates", "sso_configs", "sso_states", "staff_tasks", "stock_items", "stock_movements",
  "stock_transfers", "subscriptions", "suppliers", "support_tickets", "survey_responses", "vaccinations",
  "vaccine_schedules", "visit_amendments", "webhook_deliveries", "webhook_endpoints"];

const crud = ["find", "insert", "update", "remove", "createIndex", "listIndexes", "collStats"];
const privileges = [
  ...readWrite.map(c => ({ resource: { db: dbName, collection: c }, actions: crud })),
  ...appendOnly.map(c => ({ resource: { db: dbName, collection: c }, actions: ["find", "insert", "createIndex", "listIndexes"] })),
  { resource: { db: dbName, collection: "" }, actions: ["listCollections", "createCollection"] },
];

const app = db.getSiblingDB(dbName);
if (app.getRole("smartclinicApp")) app.updateRole("smartclinicApp", { privileges, roles: [] });
else app.createRole({ role: "smartclinicApp", privileges, roles: [] });

if (app.getUser("smartclinic")) app.updateUser("smartclinic", { pwd: password, roles: ["smartclinicApp"] });
else app.createUser({ user: "smartclinic", pwd: password, roles: ["smartclinicApp"] });
print("smartclinic user ready (append-only: " + appendOnly.join(", ") + ")");
