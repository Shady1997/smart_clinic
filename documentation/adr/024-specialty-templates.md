# ADR-024: Versioned specialty templates

- A template is a list of sections and typed fields (text, long text, number, scale, one choice, several choices, yes/no, date) with English and Arabic labels, units, ranges and required flags. Owners: the platform (`PLATFORM`) or an organization.
- **Versioning:** a PUBLISHED version is never edited. Changes start a new DRAFT version (copied from the latest), which is then published. Built-in templates ship as JSON in `resources/specialty-templates`; a higher version in the file is added next to the old one at startup, never overwriting it.
- **Visits are pinned:** each visit stores `templateOwner`, `templateCode` and `templateVersion`. Values (`content.specialtyValues`) are validated against that exact version on every save and amendment; required fields are enforced when finalizing. Values are part of the visit content, so amendments record before/after like any other field. Retiring a template only stops offering it for new visits; old visits still display.
- **Choosing a template:** at visit start (default = the clinic's main specialty), switchable on a draft until values have been entered. Organization templates with the same code take precedence over the platform's.
- **Values never execute anything:** templates are data only (no formulas or scripts). Stored option values (not labels) are what's recorded, so translations can change without touching records.
- `aiGuidance` holds reviewed, specialty-specific focus text for Epic 09 AI features (SC-075); it is not shown to patients.
- The built-in field sets were drafted from the blueprint (section 6.6) and must be reviewed by specialists before clinical use.
