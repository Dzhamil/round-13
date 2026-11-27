#!/bin/sh
set -eu

if [ "$#" -ne 1 ] || [ "$1" != "--apply" ]; then
    printf '%s\n' 'Usage: ops/database/consolidate.sh --apply' 'Stop the application first. Explicit database credentials and ROUND13_BASELINE_SCHEMA are required.' >&2
    exit 64
fi

: "${SPRING_DATASOURCE_URL:?Set the exact database JDBC URL}"
: "${SPRING_DATASOURCE_USERNAME:?Set the database username}"
: "${SPRING_DATASOURCE_PASSWORD:?Set the database password}"
: "${ROUND13_BASELINE_SCHEMA:?Set the schema, normally public}"

cd "$(dirname "$0")/../.."
./mvnw -q -DskipTests compile dependency:build-classpath -Dmdep.outputFile=target/database-classpath.txt
exec java -cp "target/classes:$(cat target/database-classpath.txt)" \
    com.round13.backend.database.BaselineTransitionCli --apply
