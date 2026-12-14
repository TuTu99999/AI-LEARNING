import test from "node:test";
import assert from "node:assert/strict";
import { accountStatus, canManageAccount, hasAdminAccess } from "../src/utils/adminUsers.js";

test("admin UI access uses exact authority rather than role substrings", () => {
  assert.equal(hasAdminAccess({ role: "ADMIN", scope: "ROLE_USER" }), false);
  assert.equal(hasAdminAccess({ scope: "ROLE_ADMINISTRATOR" }), false);
  assert.equal(hasAdminAccess(null), false);
  assert.equal(hasAdminAccess({ scope: "ROLE_USER ROLE_ADMIN" }), true);
});
test("account lock takes precedence over verification without merging the states", () => {
  assert.equal(accountStatus({ locked: true, verified: false }).tone, "locked");
  assert.equal(accountStatus({ locked: false, verified: false }).tone, "pending");
  assert.equal(accountStatus({ locked: false, verified: true }).tone, "active");
});
test("account actions exclude self and all administrator accounts", () => {
  const current = { username: "admin", scope: "ROLE_ADMIN" };
  assert.equal(canManageAccount(current, { username: "learner", roles: ["USER"] }), true);
  assert.equal(canManageAccount(current, { username: "admin", roles: ["USER"] }), false);
  assert.equal(canManageAccount(current, { username: "other", roles: ["USER", "ADMIN"] }), false);
  assert.equal(canManageAccount({ scope: "ROLE_USER" }, { username: "learner", roles: ["USER"] }), false);
});
