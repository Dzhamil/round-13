#!/usr/bin/env bash
set -Eeuo pipefail
umask 077
release="${1:?release id required}"
[[ "$release" =~ ^[0-9]{8}-[a-f0-9]{8}$ ]]
stage="/var/lib/round13/releases/$release"
backup="/var/lib/round13/deployment-backups/$release"
cd "$stage"
sha256sum --check --status SHA256SUMS
python3 - <<'PY'
import hashlib,json,zipfile
from pathlib import Path
receipt=json.loads(Path('release.json').read_text())
old=json.loads(Path('/opt/round13/release.json').read_text())
assert old['release']==receipt['previousRelease'], 'Production release changed'
assert hashlib.sha256(Path('/opt/round13/app.jar').read_bytes()).hexdigest()==receipt['previousBackendSha256']
assert hashlib.sha256(Path('/etc/nginx/snippets/round13-locations.conf').read_bytes()).hexdigest()==receipt['previousLocationsSha256']
with zipfile.ZipFile('/opt/round13/app.jar') as before, zipfile.ZipFile('app.jar') as after:
    prefix='BOOT-INF/classes/db/migration/'
    names={n for n in before.namelist() if n.startswith(prefix) and n.endswith('.sql')}
    assert all(before.read(n)==after.read(n) for n in names)
    added={n for n in after.namelist() if n.startswith(prefix) and n.endswith('.sql')}-names
    assert added=={prefix+'V62__request_diagnostics.sql'}, added
print('Previous binaries, config and additive migration verified')
PY
[[ ! -e "$backup" ]]
mkdir -p "$backup/config"
cp -a /opt/round13/app.jar /opt/round13/release.json "$backup/"
cp -a /var/www/round13 "$backup/frontend"
configs=(/etc/nginx/conf.d/00-round13-diagnostics.conf /etc/nginx/snippets/round13-diagnostics.conf
 /etc/nginx/snippets/round13-locations.conf /etc/systemd/system/round13-backend.service.d/diagnostics.conf
 /etc/logrotate.d/round13-diagnostics)
for file in "${configs[@]}"; do
    if [[ -e "$file" ]]; then cp --parents -a "$file" "$backup/config"; fi
done
identity_sql="SELECT jsonb_build_object('count',count(*),'hash',md5(jsonb_agg(jsonb_build_array(id,phone,password_hash,role_id,trainer,credential_epoch) ORDER BY id)::text)) FROM users;"
sudo -u postgres psql -X -qAt -d round13 -c "$identity_sql" > "$backup/identity-before.json"
sudo -u postgres pg_dump --schema-only --no-owner --no-acl round13 > "$backup/schema-before.sql"
rollback() {
    trap - ERR
    set +e
    systemctl stop round13-backend
    cp -a "$backup/app.jar" /opt/round13/app.jar
    cp -a "$backup/release.json" /opt/round13/release.json
    if [[ -d /var/www/round13 ]]; then mv /var/www/round13 "/var/www/round13.failed-$release"; fi
    cp -a "$backup/frontend" /var/www/round13
    for file in "${configs[@]}"; do
        if [[ -e "$backup/config$file" ]]; then cp -a "$backup/config$file" "$file"; else rm -f "$file"; fi
    done
    systemctl daemon-reload
    nginx -t && systemctl reload nginx
    systemctl start round13-backend
    printf 'Deployment failed; previous binaries and config restored. Additive diagnostic columns retained. %s\n' "$backup" >&2
    exit 1
}
trap rollback ERR
install -d -m 0750 -o round13-app -g round13-app /var/log/round13
install -m 0644 ops/diagnostics/nginx-http.conf /etc/nginx/conf.d/00-round13-diagnostics.conf
install -m 0644 ops/diagnostics/nginx-server.conf /etc/nginx/snippets/round13-diagnostics.conf
install -m 0644 ops/diagnostics/nginx-locations.conf /etc/nginx/snippets/round13-locations.conf
install -m 0644 ops/diagnostics/logrotate.conf /etc/logrotate.d/round13-diagnostics
mkdir -p /etc/systemd/system/round13-backend.service.d
install -m 0644 ops/diagnostics/systemd.conf /etc/systemd/system/round13-backend.service.d/diagnostics.conf
printf '\nEnvironment=ROUND13_RELEASE=%s\n' "$release" >> /etc/systemd/system/round13-backend.service.d/diagnostics.conf
nginx -t
logrotate --debug /etc/logrotate.d/round13-diagnostics > "$backup/logrotate-check.log" 2>&1
systemctl stop round13-backend
install -m 0644 app.jar /opt/round13/app.jar.next
mv /opt/round13/app.jar.next /opt/round13/app.jar
cp -a frontend "/var/www/round13.next-$release"
chmod -R a+rX "/var/www/round13.next-$release"
mv /var/www/round13 "/var/www/round13.previous-$release"
mv "/var/www/round13.next-$release" /var/www/round13
systemctl daemon-reload
systemctl start round13-backend
healthy=false
for i in $(seq 1 90); do
    if curl --noproxy '*' --max-time 2 -fsS http://127.0.0.1:18080/actuator/health | grep -q '"status":"UP"'; then
        healthy=true; break
    fi
    sleep 1
done
[[ "$healthy" == true ]]
systemctl reload nginx
sudo -u postgres psql -X -qAt -d round13 -c "$identity_sql" > "$backup/identity-after.json"
cmp "$backup/identity-before.json" "$backup/identity-after.json"
cp release.json /opt/round13/release.json
trap - ERR
printf 'Release %s installed; identities unchanged; rollback artifacts: %s\n' "$release" "$backup"
