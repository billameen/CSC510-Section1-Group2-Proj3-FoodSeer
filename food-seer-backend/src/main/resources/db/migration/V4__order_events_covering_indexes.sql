-- V4: covering indexes for the Command Center stats (Milestone 8).
--
-- EXPLAIN ANALYZE on the perf seed (10,000 orders, ~40,000 events) showed
-- that MySQL did not use V3's (type, occurred_at) index: the query grouped
-- by order_id, so the planner walked all of idx_order_events_order instead
-- and read every row, about 130 ms per query. The stats query now
--   1. finds the smallest order id placed in the window from
--      (type, occurred_at, order_id), a covering range scan, and
--   2. groups order_events by order_id from that id on, reading only
--      (order_id, type, occurred_at), a covering range scan that streams into
--      the aggregate with no temporary table,
-- about 50 ms per query. See docs/command-center.md for both plans.
--
-- Same index names, wider columns. idx_order_events_order still serves every
-- lookup by order_id (the timeline, the backfill). Mirrored in OrderEvent's
-- @Index list. V3 is left as it was: a merged migration is never edited.

DROP INDEX idx_order_events_type_time ON order_events;
CREATE INDEX idx_order_events_type_time ON order_events (type, occurred_at, order_id);

DROP INDEX idx_order_events_order ON order_events;
CREATE INDEX idx_order_events_order ON order_events (order_id, type, occurred_at);
