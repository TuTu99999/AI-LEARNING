import test from "node:test";
import assert from "node:assert/strict";
import { loginValidation, loginErrorText, loginNotice } from "../src/utils/loginForm.js";

test("login validates empty input without imposing registration password rules", () => {
  assert.equal(Object.keys(loginValidation("  ", "")).length, 2);
  assert.deepEqual(loginValidation("user", "short"), {});
  assert.deepEqual(loginValidation("user@example.com", " a password "), {});
});
test("login errors explain incorrect credentials, network and verification failures", () => {
  assert.match(loginErrorText("Invalid username or password"), /chưa đúng/);
  assert.match(loginErrorText("Network Error"), /kết nối/);
  assert.match(loginErrorText("Request failed with status code 503"), /đang bận/);
  assert.match(loginErrorText("Account not verified. Please check your email to verify your account."), /chưa được xác minh/);
  assert.equal(loginErrorText("Tài khoản đã bị khóa."), "Tài khoản đã bị khóa.");
  assert.equal(loginErrorText(null), "");
});
test("required-login redirects and old bookmarked links use a neutral Vietnamese notice", () => {
  const expected = { text: "Đăng nhập để tiếp tục học và xem dữ liệu của bạn.", tone: "info" };
  assert.deepEqual(loginNotice("?reason=required"), expected);
  assert.deepEqual(loginNotice("?" + new URLSearchParams({ alert: "Please create your free account or sign in to proceed.", variant: "danger " })), expected);
  assert.equal(loginNotice(""), null);
  assert.equal(loginNotice("?alert=arbitrary-text"), null);
});
test("password reset links retain a translated success message", () => {
  assert.equal(loginNotice("?" + new URLSearchParams({ alert: "Password Reset Successful, Please Login Now" })).tone, "success");
});
