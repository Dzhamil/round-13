#!/usr/bin/env bash
set -Eeuo pipefail
umask 077
work="${1:?private staging directory required}"
db="round13_diag_check_$(date +%s)"
pid=""
nginx_started=false
cleanup() {
    set +e
    if [[ "$nginx_started" == true ]]; then nginx -p "$work/" -c "$work/nginx-check.conf" -s quit; fi
    if [[ -n "$pid" ]]; then kill "$pid"; wait "$pid"; fi
    sudo -u postgres dropdb --if-exists "$db"
}
trap cleanup EXIT
eval "$(python3 - <<'PY'
from pathlib import Path
import shlex
allowed={'SPRING_DATASOURCE_USERNAME','SPRING_DATASOURCE_PASSWORD','APP_JWT_SECRET'}
for line in Path('/etc/round13/app.env').read_text().splitlines():
    if '=' not in line or line.lstrip().startswith('#'): continue
    key,value=line.split('=',1)
    if key.strip() not in allowed: continue
    parts=shlex.split(value,comments=False)
    print('export '+key.strip()+'='+shlex.quote(parts[0] if parts else ''))
PY
)"
sudo -u postgres createdb -O "$SPRING_DATASOURCE_USERNAME" "$db"
{
    printf 'SET ROLE "%s";\n' "$SPRING_DATASOURCE_USERNAME"
    sudo -u postgres pg_dump --schema-only --no-owner --no-acl round13
    sudo -u postgres pg_dump --data-only --no-owner --no-acl -t flyway_schema_history round13
} | sudo -u postgres psql -X -v ON_ERROR_STOP=1 -q -d "$db" > "$work/schema-check.log" 2>&1
export SPRING_DATASOURCE_URL="jdbc:postgresql://127.0.0.1:5432/$db"
export SERVER_ADDRESS=127.0.0.1 SERVER_PORT=19092
export ROUND13_LOG_FILE="$work/backend-check.log" ROUND13_RELEASE=diagnostics-isolated-check
unset GOOGLE_SHEETS_SERVICE_ACCOUNT_JSON
java -Xmx512m -jar "$work/app.jar" > "$work/bootstrap-check.log" 2>&1 &
pid=$!
healthy=false
for i in $(seq 1 90); do
    if curl --noproxy '*' --max-time 1 -fsS http://127.0.0.1:19092/actuator/health 2>/dev/null | grep -q '"status":"UP"'; then healthy=true; break; fi
    if ! kill -0 "$pid" 2>/dev/null; then tail -n 25 "$work/bootstrap-check.log"; exit 1; fi
    sleep 1
done
[[ "$healthy" == true ]]
python3 - "$work" <<'PY'
from pathlib import Path
import sys
w=Path(sys.argv[1])
w.joinpath('nginx-check.conf').write_text('''pid '''+str(w / 'nginx-check.pid')+''';
error_log '''+str(w / 'nginx-check-error.log')+''';
events { worker_connections 64; }
http {
 include '''+str(w / 'ops/diagnostics/nginx-http.conf')+''';
 server {
  listen 127.0.0.1:19091;
  access_log '''+str(w / 'nginx-check-access.log')+''' round13_diagnostics;
  add_header X-Request-Id $round13_request_id always;
  proxy_hide_header X-Request-Id;
  location / {
   proxy_set_header X-Request-Id $round13_request_id;
   proxy_pass http://127.0.0.1:19092;
  }
 }
}
''')
PY
nginx -p "$work/" -c "$work/nginx-check.conf" -t
nginx -p "$work/" -c "$work/nginx-check.conf"
nginx_started=true
sudo -u postgres psql -X -v ON_ERROR_STOP=1 -q -d "$db" -c 'ALTER TABLE users OWNER TO postgres; REVOKE ALL ON users FROM PUBLIC;'
python3 - "$work" "$db" <<'PY'
import json,sys,uuid,urllib.request,urllib.error,subprocess
from pathlib import Path
w=Path(sys.argv[1]); db=sys.argv[2]; rid=str(uuid.uuid4())
def call(path, body, request_id):
    req=urllib.request.Request('http://127.0.0.1:19091'+path,data=json.dumps(body).encode(),headers={'Content-Type':'application/json','X-Request-Id':request_id})
    try:
        with urllib.request.urlopen(req,timeout=20) as r: return r.status,r.headers, r.read().decode()
    except urllib.error.HTTPError as r: return r.code,r.headers,r.read().decode()
status,headers,body=call('/api/auth/entry',{'phone':'+79991234567'},rid)
assert status==500,(status,body)
assert headers['X-Request-Id']==rid
assert json.loads(body)['code']=='INTERNAL_ERROR'
event={'eventId':str(uuid.uuid4()),'requestId':rid,'errorCode':'API_SERVER_ERROR','stage':'phone_entry',
       'path':'/api/auth/entry','method':'POST','httpStatus':500,'durationMs':20,'appVersion':'isolated-check',
       'message':'Intentional isolated PostgreSQL permission failure','stackTrace':'Error: isolated diagnostic check'}
for _ in range(2): assert call('/api/diagnostics/client-events',event,str(uuid.uuid4()))[0]==204
sql=f"SELECT source,request_id,diagnostic_stage,http_status,error_code,(stack_trace IS NOT NULL) FROM critical_error_events WHERE request_id='{rid}' ORDER BY source;"
rows=subprocess.check_output(['sudo','-u','postgres','psql','-X','-qAt','-d',db,'-c',sql],text=True)
assert rows.count(rid)==2,rows
assert 'phone_account_lookup|500|INTERNAL_ERROR|t' in rows,rows
assert 'FRONTEND|' in rows,rows
backend=w.joinpath('backend-check.log').read_text()
access=w.joinpath('nginx-check-access.log').read_text()
assert rid in backend and rid in access
assert 'permission denied for table users' in backend
assert '"status":500' in access
w.joinpath('postgres-check-result.json').write_text(json.dumps({'requestId':rid,'httpStatus':500,'journalRows':2,'duplicateDeliveryRows':0,'database':db,'result':'passed','rows':rows},indent=2))
print(w.joinpath('postgres-check-result.json').read_text())
PY
