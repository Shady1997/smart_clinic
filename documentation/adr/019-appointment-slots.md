# ADR-019: Appointment slots and double-booking prevention

- Doctors have per-clinic weekly blocks (several per day), a fixed slot length, time off and online-booking rules. Free slots are computed in the clinic's IANA time zone and returned as UTC instants.
- A booking must match one of the computed free slots exactly (no off-grid times, nothing outside working hours or in the past; patients additionally respect minimum notice and the booking window).
- **Double booking is prevented by the database, not by a check-then-insert:** each appointment that holds time carries `slotKey = doctorId|startEpochSecond` with a unique sparse index. Cancelling or marking no-show removes the key, freeing the slot. Because the doctor's global user id is used, the same doctor can't be booked twice at the same time in two clinics, and simultaneous requests can't both succeed (verified with 4 concurrent requests in `AppointmentsIT`).
- Availability also subtracts the doctor's commitments in other clinics, so other clinics don't offer slots that would fail.
- Patients book only at clinics they're connected to (active patient–clinic link); staff book with `APPOINTMENT_CREATE`. Starting a visit from an appointment creates a draft visit with the booking reason as chief complaint and completes the appointment.
- Limitation: slots are a fixed grid per doctor per clinic. Variable-length appointment types would need interval-overlap locking (e.g. per-doctor time-bucket keys) instead of a single slot key.
