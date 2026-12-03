# ADR-017: Document upload validation and delivery

**Decision.**
- Uploads go through the API (multipart, streamed) rather than browser-direct presigned URLs. This lets the server validate the content before storing, keeps storage on a private network, and works behind a single exposed frontend port. Revisit presigned uploads if very large imaging files (multi-GB DICOM studies) become common.
- The file type is detected from leading bytes (`FileTypeDetector`): JPEG, PNG, WebP, GIF, HEIC, PDF, DICOM Part 10, MP4/MOV, WebM. Client content type and extension are ignored. Everything else is rejected with 415.
- Storage keys are server-generated (`org/clinic/patient/docId.ext`) — never derived from user input. `DocumentStorage` has a local-disk adapter (dev) and an S3 adapter (MinIO/AWS). On AWS, buckets must enforce SSE-KMS and block public access.
- A SHA-256 checksum is stored for integrity. A `MalwareScanner` port runs after storage; the default no-op scanner records `NOT_SCANNED` (never `CLEAN`), and `INFECTED` files are deleted and can never be served.
- Content is served only by `GET /documents/{id}/content` with the bearer token, the detected content type, `X-Content-Type-Options: nosniff`, `Cache-Control: no-store` and a sandbox CSP. The frontend fetches it as a blob and shows it from an object URL, so tokens never appear in URLs and no public links exist.
- Permissions are split: `DOCUMENT_UPLOAD`, `DOCUMENT_VIEW` (metadata) and `DOCUMENT_DOWNLOAD` (opening the file). Every view and download is audited.
- Users can't delete documents; `ENTERED_IN_ERROR` hides them while the file is retained per the country retention profile.

**Consequences.** OCR/extraction (SC-068) and the ClamAV adapter need the background-processing infrastructure (outbox + RabbitMQ worker) so large files are processed outside the request.
