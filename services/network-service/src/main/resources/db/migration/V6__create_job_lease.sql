-- Leases for scheduled jobs, so only one replica scans at a time (ADR 0019, libs/job-lease).
-- Correctness does not depend on it: the jobs claim rows with FOR UPDATE SKIP LOCKED.
CREATE TABLE job_lease (
    name         VARCHAR(100) PRIMARY KEY,
    locked_until TIMESTAMPTZ  NOT NULL,
    locked_by    VARCHAR(100) NOT NULL
);
