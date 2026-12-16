#!/usr/bin/env python3
"""Verify optional consumer-key enforcement through local HTTPS Caddy."""
import argparse
import http.cookiejar
import json
from pathlib import Path
import re
import ssl
import urllib.error
import urllib.parse
import urllib.request


def fetch(opener, url, headers=None, data=None, method=None):
    request = urllib.request.Request(url, data=data, headers=headers or {}, method=method)
    try:
        with opener.open(request, timeout=10) as response:
            return response.status, response.read()
    except urllib.error.HTTPError as error:
        return error.code, error.read()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--base-url', default='https://localhost:18443')
    parser.add_argument('--ca-cert', required=True)
    parser.add_argument('--admin-password-file', required=True)
    args = parser.parse_args()
    base = args.base_url.rstrip('/')
    context = ssl.create_default_context(cafile=args.ca_cert)
    opener = urllib.request.build_opener(urllib.request.HTTPSHandler(context=context),
                                         urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))
    before = fetch(opener, base + '/app/hello')[0]
    assert before == 401, f'missing key returned {before}'
    login = fetch(opener, base + '/login')[1].decode()
    token = re.search(r'name="_csrf" value="([^"]+)"', login)
    assert token
    form = urllib.parse.urlencode({'username':'admin',
                                   'password':Path(args.admin_password_file).read_text().strip(),
                                   '_csrf':token.group(1)}).encode()
    assert fetch(opener, base + '/login', {'Content-Type':'application/x-www-form-urlencoded'}, form)[0] == 200
    csrf = json.loads(fetch(opener, base + '/auth/csrf')[1])['token']
    def create(label):
        status, body = fetch(opener, base + '/admin/consumer-keys',
                             {'Content-Type':'application/json','X-CSRF-TOKEN':csrf},
                             json.dumps({'label':label}).encode())
        assert status == 201
        return json.loads(body)
    a,b=create('smoke-a'),create('smoke-b')
    statuses=[fetch(opener, base + '/app/hello', {'X-API-Key':a['secret'],
              'X-Forwarded-For':f'198.51.100.{i+1}'})[0] for i in range(6)]
    assert statuses == [200]*5+[429], statuses
    independent=fetch(opener, base + '/app/hello', {'X-API-Key':b['secret']})[0]
    assert independent == 200, independent
    revoked=fetch(opener, base + f"/admin/consumer-keys/{a['metadata']['id']}",
                  {'X-CSRF-TOKEN':csrf}, method='DELETE')[0]
    assert revoked == 204
    assert fetch(opener, base + '/app/hello', {'X-API-Key':a['secret']})[0] == 401
    print(json.dumps({'missing_key':401,'first_key_statuses':statuses,
                      'second_key_same_ip':independent,'revoked_key':401}))

if __name__ == '__main__': main()
