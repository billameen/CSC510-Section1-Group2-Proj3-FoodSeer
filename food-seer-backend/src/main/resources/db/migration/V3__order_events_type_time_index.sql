-- V3: index for the Command Center stats (Milestone 8).
--
-- /api/ops/summary starts every query by picking the orders placed in a
-- time window: WHERE type = 'PLACED' AND occurred_at >= ? AND occurred_at < ?.
-- Without this index that is a full scan of order_events, which grows by
-- about four rows per order. With it, MySQL reads only the PLACED rows in the
-- window. See docs/command-center.md for the EXPLAIN output.
--
-- Mirrored in the @Index list on OrderEvent, so ddl-auto=validate passes.

CREATE INDEX idx_order_events_type_time ON order_events (type, occurred_at);
