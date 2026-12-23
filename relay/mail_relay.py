# SPDX-FileCopyrightText: 2026 yeideal
# SPDX-License-Identifier: Apache-2.0

"""Single-device, fixed-mailbox notice relay; does not accept SMS content."""
from contextlib import closing
from email.message import EmailMessage
from http.server import BaseHTTPRequestHandler, HTTPServer
import hmac
import json
import os
import re
import smtplib
import sqlite3
import ssl
import time

PATH = "/v1/mail-notice"
TOKEN = re.compile(r"[A-Za-z0-9_-]{32,128}")
EVENT_ID = re.compile(r"[a-f0-9]{64}")
MAILBOX = re.compile(r"[A-Za-z0-9_+.-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}")
MAX_BODY = 512
RATE_WINDOW = 3600
MAX_PER_WINDOW = 12
RETENTION = 7 * 86400


def unique_object(pairs):
    result = {}
    for k, v in pairs:
        if k in result:
            raise ValueError("duplicate key")
        result[k] = v
    return result


def parse_notice(payload):
    notice = json.loads(payload, object_pairs_hook=unique_object)
    if not isinstance(notice, dict) or set(notice) - {
        "type", "template", "slotIndex", "eventId"
    }:
        raise ValueError("invalid notice")
    event = notice.get("eventId")
    if (notice.get("type") != "notice" or notice.get("template") != "ordinary-notice"
            or not isinstance(event, str) or EVENT_ID.fullmatch(event) is None):
        raise ValueError("invalid notice")
    slot = notice.get("slotIndex")
    if slot is not None and (type(slot) is not int or not 0 <= slot <= 7):
        raise ValueError("invalid slot")
    return event, slot


class Store:
    def __init__(self, path):
        self.path = path
        with closing(sqlite3.connect(path)) as db, db:
            db.execute("""CREATE TABLE IF NOT EXISTS attempts (
                id TEXT PRIMARY KEY, received_at INTEGER NOT NULL, delivered INTEGER NOT NULL
            )""")

    def reserve(self, event, now):
        with closing(sqlite3.connect(self.path)) as db, db:
            db.execute("BEGIN IMMEDIATE")
            db.execute("DELETE FROM attempts WHERE received_at < ?", (now - RETENTION,))
            prior = db.execute("SELECT delivered FROM attempts WHERE id = ?", (event,)).fetchone()
            if prior is not None:
                return 204 if prior[0] else 409
            count = db.execute(
                "SELECT COUNT(*) FROM attempts WHERE received_at >= ?", (now - RATE_WINDOW,)
            ).fetchone()[0]
            if count >= MAX_PER_WINDOW:
                return 429
            db.execute("INSERT INTO attempts VALUES (?, ?, 0)", (event, now))
        return None

    def mark_delivered(self, event):
        with closing(sqlite3.connect(self.path)) as db, db:
            db.execute("UPDATE attempts SET delivered = 1 WHERE id = ?", (event,))


def make_message(mailbox, slot):
    message = EmailMessage()
    message["From"] = mailbox
    message["To"] = mailbox
    message["Subject"] = "短信转发器：普通通知"
    label = "未知 SIM" if slot is None else f"SIM {slot + 1}"
    message.set_content(f"手机收到一条符合已设置规则的普通通知（{label}）。请在手机上查看。")
    return message


class Relay:
    def __init__(self, token, mailbox, store, transport, clock=time.time):
        if not TOKEN.fullmatch(token) or not MAILBOX.fullmatch(mailbox):
            raise ValueError("invalid relay configuration")
        self.auth = ("Bearer " + token).encode("ascii")
        self.mailbox = mailbox
        self.store = store
        self.transport = transport
        self.clock = clock

    def authorized(self, value):
        return value is not None and hmac.compare_digest(value.encode("latin1"), self.auth)

    def submit(self, payload):
        try:
            event, slot = parse_notice(payload)
        except (ValueError, RecursionError):
            return 400
        try:
            status = self.store.reserve(event, int(self.clock()))
            if status is not None:
                return status
        except sqlite3.Error:
            return 503
        try:
            self.transport(make_message(self.mailbox, slot))
            self.store.mark_delivered(event)
        except (OSError, sqlite3.Error):
            # After an SMTP failure the message may already have been accepted.
            # Leave the reservation in place instead of possibly emailing twice.
            return 502
        return 204


def handler_for(relay):
    class Handler(BaseHTTPRequestHandler):
        def setup(self):
            self.request.settimeout(5)
            super().setup()

        def log_message(self, *_args):
            # Paths, headers and payloads are deliberately not logged.
            pass

        def reply(self, status):
            self.send_response(status)
            self.send_header("Cache-Control", "no-store")
            self.send_header("Content-Length", "0")
            self.end_headers()

        def do_GET(self):
            self.reply(405)

        def do_POST(self):
            if self.path != PATH:
                return self.reply(404)
            auth = self.headers.get_all("Authorization", [])
            if len(auth) != 1 or not relay.authorized(auth[0]):
                return self.reply(401)
            if self.headers.get_content_type() != "application/json":
                return self.reply(415)
            sizes = self.headers.get_all("Content-Length", [])
            if (self.headers.get("Transfer-Encoding") is not None or len(sizes) != 1
                    or re.fullmatch(r"[0-9]{1,4}", sizes[0]) is None):
                return self.reply(400)
            size = int(sizes[0])
            if not 0 < size <= MAX_BODY:
                return self.reply(413)
            try:
                payload = self.rfile.read(size)
            except OSError:
                return self.reply(408)
            if len(payload) != size:
                return self.reply(400)
            return self.reply(relay.submit(payload))

    return Handler


def gmail_transport(mailbox, app_password):
    def send(message):
        with smtplib.SMTP_SSL(
            "smtp.gmail.com", 465, timeout=10, context=ssl.create_default_context()
        ) as smtp:
            smtp.login(mailbox, app_password)
            smtp.send_message(message, from_addr=mailbox, to_addrs=[mailbox])
    return send


class TLSServer(HTTPServer):
    def __init__(self, address, handler, context):
        self.context = context
        super().__init__(address, handler)

    def get_request(self):
        connection, address = super().get_request()
        connection.settimeout(5)
        try:
            return self.context.wrap_socket(connection, server_side=True), address
        except OSError:
            connection.close()
            raise

    def handle_error(self, request, client_address):
        # Do not log request exceptions or SMTP response contents.
        pass


def main():
    if os.environ.get("MAIL_RELAY_ENABLED") != "1":
        raise SystemExit("Mail relay is disabled.")
    os.umask(0o077)
    try:
        mailbox = os.environ["MAIL_RELAY_GMAIL"]
        token = os.environ["MAIL_RELAY_TOKEN"]
        app_password = os.environ["MAIL_RELAY_GMAIL_APP_PASSWORD"].replace(" ", "")
        if not re.fullmatch(r"[A-Za-z0-9]{16}", app_password):
            raise ValueError("invalid Gmail app password")
        context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
        context.minimum_version = ssl.TLSVersion.TLSv1_2
        context.load_cert_chain(os.environ["MAIL_RELAY_CERT"], os.environ["MAIL_RELAY_KEY"])
        relay = Relay(token, mailbox, Store(os.environ["MAIL_RELAY_DB"]),
                      gmail_transport(mailbox, app_password))
        address = (os.environ.get("MAIL_RELAY_BIND", "127.0.0.1"),
                   int(os.environ.get("MAIL_RELAY_PORT", "8443")))
        with TLSServer(address, handler_for(relay), context) as server:
            server.serve_forever()
    except (KeyError, OSError, ValueError, OverflowError, sqlite3.Error):
        raise SystemExit("Mail relay configuration/startup failed. Check local settings.") from None


if __name__ == "__main__":
    main()
