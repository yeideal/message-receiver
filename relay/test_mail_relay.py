# SPDX-FileCopyrightText: 2026 yeideal
# SPDX-License-Identifier: Apache-2.0

from concurrent.futures import ThreadPoolExecutor
from http.client import HTTPSConnection
from pathlib import Path
import json
import ssl
import subprocess
import tempfile
import threading
import unittest
from unittest.mock import patch

from mail_relay import PATH, MAX_PER_WINDOW, Relay, Store, TLSServer, gmail_transport, handler_for

TOKEN = "local-test-token-for-mock-only-123456"
MAILBOX = "local-test@example.invalid"
NOTICE = {"type": "notice", "template": "ordinary-notice", "eventId": "a" * 64}


class RelayTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        tmp = tempfile.TemporaryDirectory()
        cls.addClassCleanup(tmp.cleanup)
        cls.cert = str(Path(tmp.name) / "cert.pem")
        cls.key = str(Path(tmp.name) / "key.pem")
        subprocess.run(
            ["openssl", "req", "-x509", "-newkey", "rsa:2048", "-nodes",
             "-days", "1", "-subj", "/CN=localhost",
             "-addext", "subjectAltName=DNS:localhost",
             "-keyout", cls.key, "-out", cls.cert],
            check=True, capture_output=True,
        )

    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.db = str(Path(tmp.name) / "idempotency.sqlite")
        self.mail = []
        self.clock = 1700000000
        self.relay = Relay(TOKEN, MAILBOX, Store(self.db), self.mail.append, lambda: self.clock)
        tls = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
        tls.load_cert_chain(self.cert, self.key)
        server = TLSServer(("127.0.0.1", 0), handler_for(self.relay), tls)
        self.port = server.server_port
        thread = threading.Thread(target=server.serve_forever, daemon=True, kwargs={"poll_interval": 0.01})
        thread.start()
        self.addCleanup(server.server_close)
        self.addCleanup(server.shutdown)

    def request(self, notice=None, *, token=TOKEN, path=PATH, method="POST",
                mime="application/json", configured_ca=True):
        if notice is None:
            notice = NOTICE
        body = notice if isinstance(notice, bytes) else json.dumps(notice).encode()
        headers = {"Content-Type": mime}
        if token is not None:
            headers["Authorization"] = "Bearer " + token
        context = ssl.create_default_context(cafile=self.cert if configured_ca else None)
        connection = HTTPSConnection("localhost", self.port, timeout=3, context=context)
        try:
            connection.request(method, path, body, headers)
            response = connection.getresponse()
            self.assertEqual(b"", response.read())
            return response.status
        finally:
            connection.close()

    def test_tls_and_sid_distinction(self):
        for slot, label in [(0, "SIM 1"), (1, "SIM 2"), (None, "未知 SIM")]:
            with self.subTest(slot=slot):
                notice = {**NOTICE, "eventId": f"{len(self.mail):064x}", "slotIndex": slot}
                self.assertEqual(204, self.request(notice))
                message = self.mail[-1]
                self.assertEqual(MAILBOX, message["To"])
                self.assertIn(label, message.get_content())
                self.assertNotIn(notice["eventId"], message.get_content())

    def test_duplicate_delivery_persists_and_no_second_send(self):
        self.assertEqual(204, self.request())
        self.relay.store = Store(self.db)
        self.assertEqual(204, self.request())
        self.assertEqual(1, len(self.mail))

    def test_concurrent_same_event_only_sends_once(self):
        with ThreadPoolExecutor(4) as pool:
            self.assertEqual([204] * 4, list(pool.map(lambda _: self.request(), range(4))))
        self.assertEqual(1, len(self.mail))

    def test_no_unverified_cert(self):
        with self.assertRaises(ssl.SSLCertVerificationError):
            self.request(configured_ca=False)
        self.assertEqual([], self.mail)

    def test_auth_required_and_secret_not_in_url(self):
        self.assertEqual(401, self.request(token=None))
        self.assertEqual(401, self.request(token="wrong"))
        self.assertEqual(404, self.request(path=PATH + "?token=mock"))
        self.assertEqual(405, self.request(method="GET"))
        self.assertEqual([], self.mail)

    def test_reject_raw_sms_or_recipient_overrides(self):
        for field, value in [
            ("sms", "synthetic SMS"), ("body", "synthetic OTP"),
            ("sender", "synthetic sender"), ("to", "other@example.invalid"),
            ("template", "custom"), ("slotIndex", True),
            ("slotIndex", "-1"), ("slotIndex", -1), ("slotIndex", 8),
            ("eventId", "abc"), ("type", "sms"),
        ]:
            with self.subTest(field=field):
                self.assertEqual(400, self.request({**NOTICE, field: value}))
        self.assertEqual([], self.mail)

    def test_payload_limits_and_duplicate_keys(self):
        self.assertEqual(400, self.request(b"{"))
        self.assertEqual(400, self.request(b'{"type":"sms","type":"notice"}'))
        self.assertEqual(413, self.request(b" " * 513))
        self.assertEqual(415, self.request(mime="text/plain"))
        self.assertEqual([], self.mail)

    def test_uncertain_smtp_failure_does_not_repeat(self):
        attempts = []
        def fail(message):
            attempts.append(message)
            raise OSError("synthetic error")
        self.relay.transport = fail
        self.assertEqual(502, self.request())
        self.assertEqual(409, self.request())
        self.assertEqual(1, len(attempts))

    def test_rate_limit(self):
        for idx in range(MAX_PER_WINDOW):
            self.assertEqual(204, self.request({**NOTICE, "eventId": f"{idx:064x}"}))
        self.assertEqual(429, self.request())
        self.clock += 3601
        self.assertEqual(204, self.request())
        self.assertEqual(MAX_PER_WINDOW + 1, len(self.mail))

    def test_gmail_envelope_bound_to_configured_mailbox(self):
        with patch("mail_relay.smtplib.SMTP_SSL") as factory:
            smtp = factory.return_value.__enter__.return_value
            self.relay.transport = gmail_transport(MAILBOX, "mock-test-secret")
            self.assertEqual(204, self.request())
            smtp.login.assert_called_once_with(MAILBOX, "mock-test-secret")
            self.assertEqual(("smtp.gmail.com", 465), factory.call_args.args)
            self.assertEqual({
                "from_addr": MAILBOX, "to_addrs": [MAILBOX]
            }, smtp.send_message.call_args.kwargs)
            self.assertEqual(ssl.CERT_REQUIRED, factory.call_args.kwargs["context"].verify_mode)


if __name__ == "__main__":
    unittest.main()
