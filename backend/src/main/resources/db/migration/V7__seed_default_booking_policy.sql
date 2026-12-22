-- Initial system-wide daily quota policy
INSERT INTO booking_quota_policies (
    daily_limit_minutes,
    effective_from,
    created_by
)
VALUES (
    120,
    DATE '2000-01-01',
    NULL
);