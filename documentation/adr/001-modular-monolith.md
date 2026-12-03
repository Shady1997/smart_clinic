# ADR-001: Modular monolith first

**Context.** Full platform scope, team of ~8, healthcare data that must be isolated and audited consistently.

**Decision.** One Spring Boot application (`com.smartclinic.<module>`) plus separate worker processes later. Modules talk through services, never through each other's repositories. Cross-cutting concerns (tenant context, audit, errors) live in shared packages.

**Extraction triggers.** Extract a module into a service only when it needs independent scaling (e.g. AI inference, document OCR), a different runtime, or separate data residency. Not before.
