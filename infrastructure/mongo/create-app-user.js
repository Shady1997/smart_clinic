// Least-privilege MongoDB user for the API (run once as an administrator):
//   mongosh "mongodb://admin:...@host/admin" --file infrastructure/mongo/create-app-user.js
// Set APP_DB_PASSWORD in the environment first. The app can read/write its collections, but on
// audit_logs and patient_consents it can only INSERT and READ — records can't be altered or deleted,
// even by a compromised application. Add new collections to the list when the schema grows.
const dbName = process.env.APP_DB_NAME || "smartclinic";
const password = process.env.APP_DB_PASSWORD;
if (!password) throw new Error("Set APP_DB_PASSWORD");

const appendOnly = ["audit_logs", "patient_consents"];
const readWrite = [
  "ai_suggestions", "ai_usage", "appointments", "background_jobs", "chat_attachments", "chat_blocks", "chat_messages",
  "chat_sessions", "chat_settings", "clinic_memberships", "clinics", "data_requests", "doctor_schedules", "document_extractions",
  "exam_orders", "followup_escalations", "followup_messages", "followup_plans", "history_entries", "invitations", "invoices",
  "medical_documents", "medical_visits", "medication_catalog", "medication_datasets", "medication_interactions",
  "notification_preferences", "notifications", "one_time_tokens", "organization_memberships", "organizations",
  "patient_clinic_links", "patient_share_codes", "patients", "payment_transactions", "payment_webhooks", "platform_users",
  "prescriptions", "refresh_tokens", "roles", "sequences", "specialty_templates", "subscriptions", "visit_amendments"];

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
