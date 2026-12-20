-- Notifications through an Assistant (spec #167, ticket #175): the Assistant a pending Batch came
-- through («Claude», «ChatGPT»), NULL when every change came from the Member's own devices. A change
-- through an Assistant sets it, the last one winning; a change from a device keeps it.
ALTER TABLE pending_batch ADD COLUMN via TEXT;
