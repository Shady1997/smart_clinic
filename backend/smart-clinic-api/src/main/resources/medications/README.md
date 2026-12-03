# Demo drug data — NOT FOR CLINICAL USE

These files exist only so the prescription and safety-check features can be tried in development.
They are a small, hand-picked illustrative set, not a validated or complete drug database.

Before any real patient use, import a licensed, maintained source for each launch country
(e.g. the national drug authority's registered products list plus a licensed interaction
database) through `POST /api/v1/admin/medications/import` and `/admin/interactions/import`.

## medications CSV columns
`externalCode,brandName,brandNameAr,ingredients,form,strength,route,atc,prescriptionOnly,controlled`
- `ingredients`: `name:strength:class1|class2;name2:strength2:classes` (generic names in English, lower case)

## interactions CSV columns
`a,b,severity,effect,recommendation,source` — `a`/`b` are ingredient names or `class:<class>`;
severity is CONTRAINDICATED, MAJOR, MODERATE or MINOR.
