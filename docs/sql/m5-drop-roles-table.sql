-- Milestone 5: drop the unused `roles` table (MySQL 8).
-- The Role entity, RoleRepository and the role seeding in DataInitializer
-- were removed; a user's role is the `users.role` column, parsed through
-- the UserRole enum. ddl-auto=update never drops tables, so existing
-- databases still have `roles`. When Flyway is added, ship this as the
-- migration after the baseline (the baseline itself must not create it).

DROP TABLE IF EXISTS roles;
