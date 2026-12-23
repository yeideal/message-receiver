# SPDX-FileCopyrightText: 2026 yeideal
# SPDX-License-Identifier: Apache-2.0

"""Offline fixture for a previously installed synthetic Android test APK; explicit ADB serial required."""
import argparse
import base64
import ssl
import subprocess
import tempfile
import threading
from pathlib import Path
from mail_relay import Relay, Store, TLSServer, handler_for

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--adb", default="adb")
    parser.add_argument("--serial", required=True)
    a = parser.parse_args()
    adb = [a.adb, "-s", a.serial]
    with tempfile.TemporaryDirectory() as raw:
        d = Path(raw)
        cert, key = d/"cert.pem", d/"key.pem"
        subprocess.run(["openssl","req","-x509","-newkey","rsa:2048","-nodes","-days","1","-subj","/CN=127.0.0.1",
                        "-addext","subjectAltName=IP:127.0.0.1","-keyout",str(key),"-out",str(cert)],
                       capture_output=True, check=True)
        public_der = ssl.PEM_cert_to_DER_cert(cert.read_text())
        ctx = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER); ctx.load_cert_chain(cert,key)
        recorded = []
        relay = Relay("synthetic-device-token-for-local-fixture-only", "fixture@example.invalid",
                      Store(str(d/"events.db")), recorded.append)
        with TLSServer(("127.0.0.1",0),handler_for(relay),ctx) as server:
            thread = threading.Thread(target=server.serve_forever, daemon=True); thread.start()
            port = None
            try:
                port = int(subprocess.check_output(adb+["reverse","tcp:0","tcp:"+str(server.server_port)],text=True).strip())
                output = subprocess.check_output(adb+["shell","am","instrument","-w","-e","class",
                    "com.mistong.tools.msgreceiver.SyntheticCardTest","-e","fixturePort",str(port),
                    "-e","fixtureCert",base64.b64encode(public_der).decode("ascii"),
                    "com.mistong.tools.msgreceiver.test/androidx.test.runner.AndroidJUnitRunner"], text=True,timeout=60)
                print(output)
                if ("OK (3 tests)" not in output or len(recorded) != 1 or
                    "SIM 2" not in recorded[0].get_content() or
                    "设备检查完成" in recorded[0].get_content() or "1234" in recorded[0].get_content()):
                    raise SystemExit("Fixture failed: expected exactly one generic SIM 2 notification")
                print("PASS: one generic SIM 2 envelope, no SMS text/sender; external emails: zero.")
            finally:
                if port is not None: subprocess.run(adb+["reverse","--remove","tcp:"+str(port)],check=True)
                server.shutdown(); thread.join()

if __name__ == "__main__":
    main()
