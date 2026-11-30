-- V2: drop the unused roles table.
--
-- The Role entity, RoleRepository and DataInitializer's role seeding were
-- removed in Milestone 5: a user's role is the users.role column, parsed
-- through the UserRole enum. V1 never creates roles, so on a new database
-- this does nothing; databases built by ddl-auto=update still have it.

DROP TABLE IF EXISTS roles;
