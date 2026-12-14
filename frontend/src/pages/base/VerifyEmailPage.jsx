import { useState } from "react";
import { Link, useSearchParams } from "react-router-dom";
import { Alert, Button, Card, Container, Form } from "react-bootstrap";
import axios from "../../utils/http";
import { DJANGO_BASE_URL } from "../../utils/config";

export default function VerifyEmailPage() {
  const [params] = useSearchParams();
  const [email, setEmail] = useState(params.get("email") || "");
  const [otp, setOtp] = useState("");
  const [busy, setBusy] = useState(false);
  const [notice, setNotice] = useState(null);
  const [verified, setVerified] = useState(false);

  async function send(path, body, success) {
    setBusy(true);
    setNotice(null);
    try {
      await axios.post(`${DJANGO_BASE_URL}/users/${path}`, body);
      setNotice({ variant: "success", text: success });
      if (path === "verify-register") setVerified(true);
    } catch (error) {
      setNotice({ variant: "danger", text: error.response?.data?.message || "Could not complete verification. Try again." });
    } finally { setBusy(false); }
  }

  return <Container className="py-5" style={{ maxWidth: 560 }}>
    <Card body>
      <h2>Verify your email</h2>
      <p>Enter the verification code sent to your email. It expires in 30 minutes.</p>
      {notice && <Alert variant={notice.variant}>{notice.text}</Alert>}
      {verified ? <Button as={Link} to="/login">Go to sign in</Button> : <>
        <Form onSubmit={(event) => { event.preventDefault(); send("verify-register", { otp }, "Account verified. You can sign in now."); }}>
          <Form.Label>Email</Form.Label>
          <Form.Control type="email" value={email} onChange={(event) => setEmail(event.target.value)} required />
          <Form.Label className="mt-3">Verification code</Form.Label>
          <Form.Control value={otp} onChange={(event) => setOtp(event.target.value.replace(/\D/g, "").slice(0, 8))}
            inputMode="numeric" autoComplete="one-time-code" pattern="[0-9]{8}" required />
          <Button type="submit" className="mt-3" disabled={busy || otp.length !== 8}>Verify account</Button>
        </Form>
        <Button variant="link" disabled={busy || !email.trim()} onClick={() => send("resend-verification", { email }, "A new code has been sent.")}>Resend code</Button>
        <Link to="/login">Back to sign in</Link>
      </>}
    </Card>
  </Container>;
}
