import test from "node:test";
import assert from "node:assert/strict";
import { profileDraft, profilePayload, validateProfile, validatePassword, accountError } from "../src/utils/accountForms.js";

const valid = { fullName: "Nguyễn Văn An", dob: "2000-01-01", gender: "OTHER", bandsTarget: "7.5" };
test("profile loads existing API names and dates without losing zero bands", () => {
  assert.deepEqual(profileDraft({ name: "An", dob: "2000/01/01", gender: "MALE", bandsTarget: 0 }), { fullName: "An", dob: "2000-01-01", gender: "MALE", bandsTarget: "0" });
  assert.equal(profileDraft({ fullName: "An" }).fullName, "An");
});
test("profile payload keeps contact fields read-only and uses backend DOB format", () => {
  assert.deepEqual(profilePayload({ ...valid, fullName: "  Nguyễn Văn An  ", email: "different@example.invalid" }), { fullName: "Nguyễn Văn An", dob: "2000/01/01", gender: "OTHER", bandsTarget: 7.5 });
});
test("profile validation covers exact age boundary, invalid dates and future dates", () => {
  assert.deepEqual(validateProfile(valid, "2026-11-28"), {});
  assert.deepEqual(validateProfile({ ...valid, dob: "2008-11-28" }, "2026-11-28"), {});
  for (const dob of ["2008-11-29", "2027-01-01", "2000-02-30", "", "invalid"]) assert.ok(validateProfile({ ...valid, dob }, "2026-11-28").dob);
});
test("profile rejects blank name, invalid gender and invalid target band", () => {
  assert.ok(validateProfile({ ...valid, fullName: "  " }).fullName);
  assert.ok(validateProfile({ ...valid, gender: "" }).gender);
  for (const bandsTarget of ["", "abc", "9.5", "-1", "6.3"]) assert.ok(validateProfile({ ...valid, bandsTarget }).bandsTarget);
});
test("password validation requires current, complex new password and matching confirmation", () => {
  const value = { oldPassword: "OldPass@123", newPassword: "NewPass@123", confirmPassword: "NewPass@123" };
  assert.deepEqual(validatePassword(value), {});
  assert.ok(validatePassword({ ...value, oldPassword: "" }).oldPassword);
  assert.ok(validatePassword({ ...value, confirmPassword: "" }).confirmPassword);
  assert.ok(validatePassword({ ...value, confirmPassword: "Wrong@123" }).confirmPassword);
  for (const newPassword of ["short", "lowercase123!", "UPPERCASE123!", "NoNumbers!", "NoSymbols123", "OldPass@123"]) assert.ok(validatePassword({ ...value, newPassword }).newPassword);
});
test("server errors are readable without exposing transport objects", () => {
  assert.equal(accountError({ response: { data: { message: "Old password not match" } } }), "Mật khẩu hiện tại chưa đúng.");
  assert.equal(accountError({}), "Chưa kết nối được. Vui lòng thử lại.");
});
