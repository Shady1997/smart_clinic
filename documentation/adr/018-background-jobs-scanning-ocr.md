# ADR-018: Background jobs, virus scanning and OCR

## Background jobs
- **Decision:** a durable job queue in MongoDB (`background_jobs`) instead of RabbitMQ for now. Jobs are inserted in the **same transaction** as the business change (transactional outbox), so a document can never exist without its extraction job or vice versa.
- Workers claim jobs with an atomic `findAndModify`, so any number of instances can poll safely; crashed jobs are re-claimed when their lock expires. Retries use exponential back-off (10 s, 20 s, 40 s…), then the job becomes `DEAD` and the handler's `onDead` records the failure. Payloads hold ids only.
- **Why not RabbitMQ yet:** one fewer service to operate while everything runs in one deployable; no dual-write problem. When workers are split into a separate process or throughput demands it, add a RabbitMQ transport behind `JobQueue` — handlers don't change. `JOBS_WORKER_ENABLED=false` already lets API-only replicas skip polling.

## Virus scanning
- ClamAV via clamd `INSTREAM` over TCP. The upload is scanned **before** storage; infected files are rejected with 422 and never written. Scanner errors, timeouts and `ERROR` replies are treated as **unavailable** and the upload is refused (503) — fail closed. Rejections are audited with the signature name.
- The dev default (`SCANNER_TYPE=none`) records `NOT_SCANNED`, never `CLEAN`, and the UI warns. clamd's stream limit is raised to 60 MB (above the 50 MB upload limit).

## Text extraction
- After upload, a `DOCUMENT_TEXT_EXTRACTION` job runs. PDFs with a real text layer are read with PDFBox; otherwise pages (max 20) are rendered at 300 DPI and OCR'd with the Tesseract CLI (`ara+eng`). Images are OCR'd directly.
- Outcomes: `COMPLETED`; `UNAVAILABLE` (Tesseract not installed — not retried; install and press Retry); `FAILED` (file unreadable — not retried); transient errors are retried by the queue.
- Text is stored separately in `document_extractions`, capped at 200,000 characters, readable only with `DOCUMENT_DOWNLOAD`, and always shown as machine-extracted. It is the input for future search and patient-context RAG (Epic 09), never a replacement for the original file.
