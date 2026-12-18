"""Run against an expendable local demo. Leaves one paid ticket and one driver."""

import os
import secrets
import uuid
import httpx

base = os.getenv("SMARTPARK_URL", "http://localhost:3000") + "/api"
client = httpx.Client(base_url=base, timeout=20, trust_env=False)


def call(path, body=None, status=200):
    r = client.request("GET" if body is None else "POST", path, json=body)
    assert r.status_code == status, (path, r.status_code, r.text[:120])
    return r.json() if r.content else None


def key():
    return str(uuid.uuid4())


def main():
    client.headers["X-CSRF-TOKEN"] = call("/auth/csrf")["token"]
    login = {"email": key() + "@example.com", "password": secrets.token_hex(16)}
    call("/auth/register", dict(login, name="Test driver"), 201)
    call("/auth/login", login)
    call("/admin/dashboard?locationId=1", status=403)
    call("/vehicles", {"plate": "bad", "category": "CAR"}, 400)
    plate = (
        "UK07"
        + "".join(secrets.choice("ABCDEFGHJKLMNP") for _ in range(3))
        + str(1000 + secrets.randbelow(9000))
    )
    car = call("/vehicles", {"plate": plate, "category": "CAR"}, 201)
    entry = {"vehicleId": car["id"], "locationId": 1, "requestKey": key()}
    ticket = call("/parking/entry", entry, 201)
    assert call("/parking/entry", entry, 201)["ticket_code"] == ticket["ticket_code"]
    call("/parking/entry", dict(entry, requestKey=key()), 409)
    pay = {"ticketCode": ticket["ticket_code"], "requestKey": key()}
    assert call("/parking/exit", dict(pay, simulateFailure=True))["status"] == "FAILED"
    assert len(call("/parking/history?active=true")) == 1
    pay["requestKey"] = key()
    result = call("/parking/exit", pay)
    assert result["status"] == "SUCCESS" and result["amount"] == 30
    assert result == call("/parking/exit", pay)
    assert not call("/parking/history?active=true")
    call("/auth/logout", {}, 204)
    print(
        "PASS: validation, roles, duplicate requests, declined and successful payment, history"
    )


if __name__ == "__main__":
    main()
