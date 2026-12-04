#!/usr/bin/env python3
"""Runtime smoke + persisted-document + full HMAC-chain test on CI-only Docker Compose."""
import base64
import hashlib
import hmac
import json
import os
import subprocess
import sys
import time
import uuid

sys.path.insert(0, os.path.dirname(__file__))
from rest_security_wildfly import request, expect, login, register

COMPOSE = ["docker", "compose", "-p", "edusecure-prod-runtime-ci", "-f", "deployment/docker/compose.prod-runtime-ci.yaml"]


def db_rows(query):
    cmd = COMPOSE + ["exec", "-T", "db", "psql", "-X", "-U", "postgres", "-d", "edusecure", "-At", "-v", "ON_ERROR_STOP=1", "-c", query]
    result = subprocess.run(cmd, check=True, capture_output=True, text=True)
    return [json.loads(line) for line in result.stdout.splitlines() if line.strip()]


def snapshot(document_id):
    escaped = str(uuid.UUID(document_id))
    docs = db_rows(f"SELECT row_to_json(x) FROM (SELECT id,owner_id,sha256 FROM edusecure.document WHERE id = '{escaped}'::uuid) x")
    assert len(docs) == 1, 'Persistent document missing'
    events = db_rows("SELECT row_to_json(x) FROM (SELECT sequence,event_time,actor,action,resource_id,outcome,previous_hash,event_hash FROM edusecure.audit_event ORDER BY sequence) x")
    assert events, 'Audit log empty'
    assert any(e['action'] == 'DOCUMENT_ISSUE' and e['resource_id'] == escaped for e in events), 'Document issue audit event missing'
    return docs[0], events


def verify_chain(events):
    key = base64.b64decode(os.environ['EDUSECURE_AUDIT_KEY'], validate=True)
    def mac(value):
        return hmac.new(key, value.encode('utf-8'), hashlib.sha256).hexdigest()
    previous = '0' * 64
    for i, e in enumerate(events, start=1):
        assert e['sequence'] == i, f'Audit sequence gap at {i}'
        assert hmac.compare_digest(e['previous_hash'], previous), f'Audit previous hash mismatch at {i}'
        payload = f"event:v1|{i}|{e['event_time']}|{e['actor']}|{e['action']}|{e['resource_id'] or 'null'}|{e['outcome']}|{e['previous_hash']}"
        digest = mac(payload)
        assert hmac.compare_digest(digest, e['event_hash']), f'Audit HMAC mismatch at {i}'
        previous = e['event_hash']
    print(f'PASS: complete HMAC chain ({len(events)} events)')


def wait_ready():
    for _ in range(90):
        try:
            status, body = request('GET', '/health')
            if status == 200 and body.get('status') == 'UP':
                return
        except Exception:
            pass
        time.sleep(3)
    raise AssertionError('Production API not ready')


def main():
    wait_ready()
    admin = login('admin@rest-ci.invalid', os.environ['EDUSECURE_BOOTSTRAP_ADMIN_PASSWORD'])
    issuer_id, _ = register('prod-issuer')
    status, _ = request('PUT', f'/iam/users/{issuer_id}/roles', {'roles': ['ISSUER']}, token=admin)
    expect('PROD admin grants ISSUER', 200, status)
    status, issuer_user = request('GET', f'/iam/users/{issuer_id}', token=admin)
    expect('PROD admin fetches issuer', 200, status)
    issuer = login(issuer_user['email'], 'RestCi-Only-2026-Strong!')
    content = base64.b64encode(b'EduSecure production-image persistent data test').decode()
    status, created = request('POST', '/documents', {'filename':'prod-runtime-ci.pdf','contentBase64':content}, token=issuer)
    expect('PROD persistent document issue', 201, status)
    document_id = str(uuid.UUID(created['id']))
    old_doc, old_events = snapshot(document_id)
    verify_chain(old_events)
    print('PASS: document and audit committed to PostgreSQL')

    subprocess.run(COMPOSE + ['restart', 'api'], check=True, stdout=subprocess.DEVNULL)
    wait_ready()
    status, verified = request('POST', '/documents/verify', {'documentId':document_id, 'contentBase64':content}, token=issuer)
    expect('PROD verify after API restart', 200, status)
    assert verified.get('valid') is True
    new_doc, new_events = snapshot(document_id)
    assert new_doc == old_doc, 'Document changed on API restart'
    assert new_events[:len(old_events)] == old_events, 'Existing audit prefix changed after API restart'
    verify_chain(new_events)
    print('PROD_RUNTIME_POSTGRES_PERSISTENCE_PASS')


if __name__ == '__main__':
    main()
